package com.lityum.ai.tools.image

import android.util.Base64
import com.lityum.ai.data.ProviderId
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

object CloudflareImageHelper {
    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    fun buildEndpointUrl(accountId: String, modelId: String): String {
        val cleanAccount = accountId.trim()
        val cleanModel = modelId.trim().removePrefix("/")
        return "${ProviderId.CLOUDFLARE.baseUrl}/accounts/$cleanAccount/ai/run/$cleanModel"
    }

    fun usesMultipartForm(modelId: String): Boolean =
        modelId.contains("flux-2", ignoreCase = true)

    fun resolveDimensions(aspectRatio: String): Pair<Int, Int> = when (aspectRatio.trim()) {
        "16:9", "3:2" -> 1024 to 576
        "9:16", "2:3" -> 576 to 1024
        "4:3" -> 1024 to 768
        "3:4" -> 768 to 1024
        else -> 1024 to 1024
    }

    fun extractBase64Image(responseJson: String): String? {
        val root = runCatching { json.parseToJsonElement(responseJson).jsonObject }.getOrNull() ?: return null
        val fromResult = root["result"]?.jsonObject?.get("image")?.jsonPrimitive?.contentOrNull
        if (!fromResult.isNullOrBlank()) return fromResult
        return root["image"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
    }

    fun detectImageMime(bytes: ByteArray, fallback: String = "image/jpeg"): String {
        if (bytes.size >= 4 &&
            bytes[0] == 0x89.toByte() &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() &&
            bytes[3] == 0x47.toByte()
        ) {
            return "image/png"
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()) {
            return "image/jpeg"
        }
        if (bytes.size >= 12 &&
            bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() &&
            bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() &&
            bytes[11] == 'P'.code.toByte()
        ) {
            return "image/webp"
        }
        return fallback
    }

    fun generate(
        httpClient: OkHttpClient,
        accountId: String,
        modelId: String,
        apiKey: String,
        prompt: String,
        aspectRatio: String
    ): Pair<ByteArray, String> {
        val cleanAccount = accountId.trim()
        if (cleanAccount.isEmpty()) {
            throw IllegalStateException("Cloudflare Account ID eksik. API sekmesinden ekleyin.")
        }
        val url = buildEndpointUrl(cleanAccount, modelId)
        val (width, height) = resolveDimensions(aspectRatio)

        val requestBody = if (usesMultipartForm(modelId)) {
            MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("prompt", prompt)
                .addFormDataPart("width", width.toString())
                .addFormDataPart("height", height.toString())
                .build()
        } else {
            val payload = buildJsonObject {
                put("prompt", prompt)
                if (modelId.contains("flux-1-schnell", ignoreCase = true)) {
                    put("steps", 4)
                } else {
                    put("width", width)
                    put("height", height)
                }
            }.toString()
            payload.toRequestBody(jsonMedia)
        }

        val req = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer ${apiKey.trim()}")
            .post(requestBody)
            .build()

        httpClient.newCall(req).execute().use { resp ->
            val contentType = resp.header("Content-Type").orEmpty()
            if (!resp.isSuccessful) {
                val err = runCatching { resp.body?.string().orEmpty().take(280) }.getOrDefault("")
                throw IllegalStateException("Cloudflare HTTP ${resp.code}: $err")
            }
            if (contentType.startsWith("image/", ignoreCase = true)) {
                val bytes = resp.body?.bytes() ?: throw IllegalStateException("Bos Cloudflare gorsel yaniti.")
                val mime = contentType.substringBefore(";").ifBlank { detectImageMime(bytes) }
                return bytes to mime
            }
            val rawText = resp.body?.string().orEmpty()
            val b64 = extractBase64Image(rawText)
                ?: throw IllegalStateException("Cloudflare yanitinda gorsel verisi bulunamadi.")
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            return bytes to detectImageMime(bytes)
        }
    }
}
