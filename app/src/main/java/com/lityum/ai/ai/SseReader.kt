package com.lityum.ai.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

class LlmHttpException(val code: Int, message: String) : IOException(message)

private val errorJson = Json { ignoreUnknownKeys = true }

suspend fun OkHttpClient.streamSse(
    request: Request,
    onEvent: suspend (eventType: String?, data: String) -> Unit
) = withContext(Dispatchers.IO) {
    val call = newCall(request)
    val job = currentCoroutineContext()[kotlinx.coroutines.Job]
    val handle = job?.invokeOnCompletion { cause ->
        if (cause is CancellationException) {
            call.cancel()
        }
    }
    try {
        call.execute().use { response ->
            if (!response.isSuccessful) {
                val rawBody = runCatching { response.body?.string().orEmpty() }.getOrDefault("")
                throw LlmHttpException(response.code, parseErrorMessage(response.code, rawBody))
            }
            val source = response.body?.source()
                ?: throw IOException("Sunucudan bos yanit alindi (HTTP ${response.code}).")
            var eventType: String? = null
            val dataBuffer = StringBuilder()

            while (true) {
                currentCoroutineContext().ensureActive()
                val line = source.readUtf8Line() ?: break
                when {
                    line.isEmpty() -> {
                        if (dataBuffer.isNotEmpty()) {
                            onEvent(eventType, dataBuffer.toString().trimEnd('\n'))
                            dataBuffer.clear()
                        }
                        eventType = null
                    }
                    line.startsWith(":") -> Unit
                    line.startsWith("event:") -> {
                        eventType = line.removePrefix("event:").trim()
                    }
                    line.startsWith("data:") -> {
                        dataBuffer.append(line.removePrefix("data:").trimStart()).append('\n')
                    }
                }
            }
            if (dataBuffer.isNotEmpty()) {
                onEvent(eventType, dataBuffer.toString().trimEnd('\n'))
            }
        }
    } finally {
        handle?.dispose()
    }
}

fun parseErrorMessage(code: Int, rawBody: String): String {
    val parsed = runCatching {
        val root = errorJson.parseToJsonElement(rawBody).jsonObject
        val errObj = root["error"]?.jsonObject
        errObj?.get("message")?.jsonPrimitive?.contentOrNull
            ?: root["message"]?.jsonPrimitive?.contentOrNull
            ?: root["error"]?.jsonPrimitive?.contentOrNull
    }.getOrNull()
    val detail = parsed?.takeIf { it.isNotBlank() }
        ?: rawBody.trim().take(280).ifBlank { "HTTP $code hatasi" }
    return "API Hatasi ($code): $detail"
}
