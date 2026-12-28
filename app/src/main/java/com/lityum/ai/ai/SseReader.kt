package com.lityum.ai.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

class LlmHttpException(val code: Int, message: String) : IOException(message)

private val errorJson = Json { ignoreUnknownKeys = true }

fun isRetryableHttpCode(code: Int?): Boolean =
    code == 429 || code == 500 || code == 502 || code == 503 || code == 504

fun isRetryableStreamError(httpCode: Int?, message: String?): Boolean {
    if (isRetryableHttpCode(httpCode)) return true
    val lower = message.orEmpty().lowercase()
    return lower.contains("(503)") ||
        lower.contains("(502)") ||
        lower.contains("(504)") ||
        lower.contains("(429)") ||
        lower.contains("high demand") ||
        lower.contains("overloaded") ||
        lower.contains("temporarily unavailable") ||
        lower.contains("try again later")
}

/**
 * Executes an SSE request on the caller's coroutine context (callers MUST apply
 * `.flowOn(Dispatchers.IO)` on the enclosing Flow) so `onEvent` emissions never
 * violate Kotlin Flow's context preservation invariant.
 */
suspend fun OkHttpClient.streamSse(
    request: Request,
    onEvent: suspend (eventType: String?, data: String) -> Unit
) {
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
                ?: throw IOException("Sunucudan boş yanıt alındı (HTTP ${response.code}).")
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
        val baseMsg = errObj?.get("message")?.jsonPrimitive?.contentOrNull
            ?: root["message"]?.jsonPrimitive?.contentOrNull
            ?: root["error"]?.jsonPrimitive?.contentOrNull
        val meta = errObj?.get("metadata")?.jsonObject
        val provider = meta?.get("provider_name")?.jsonPrimitive?.contentOrNull
        val rawDetail = meta?.get("raw")?.jsonPrimitive?.contentOrNull?.take(180)
        when {
            !rawDetail.isNullOrBlank() && !provider.isNullOrBlank() -> "$provider: $rawDetail"
            !rawDetail.isNullOrBlank() -> rawDetail
            !baseMsg.isNullOrBlank() && !provider.isNullOrBlank() -> "$baseMsg ($provider)"
            else -> baseMsg
        }
    }.getOrNull()
    val detail = parsed?.takeIf { it.isNotBlank() }
        ?: rawBody.trim().take(280).ifBlank { "HTTP $code hatası" }
    return "API Hatası ($code): $detail"
}
