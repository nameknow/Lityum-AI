package com.lityum.ai.tools.image

import android.util.Base64
import com.lityum.ai.data.AppStorage
import com.lityum.ai.data.ProviderId
import com.lityum.ai.tools.LityumTool
import com.lityum.ai.tools.ToolExecutionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

class ImageGenTool(
    private val storage: AppStorage,
    private val httpClient: OkHttpClient
) : LityumTool {
    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    override val name: String = "generate_image"
    override val oneLineSummary: String =
        "Generate an image via the user's configured Image API and show it inline."

    override val detailedGuide: String = """Tool: generate_image
Generates an image using the user's dedicated Image Generation API configuration.
Parameters (JSON):
- prompt (required, string): Detailed English visual description of the image to generate.
- aspect_ratio (optional, string): e.g. "1:1", "16:9", "9:16", "4:3", "3:4". Default "1:1".
Returns: Confirmation message with local saved file path (the app automatically displays it inline)."""

    private data class GeneratedImageData(val bytes: ByteArray, val mimeType: String)

    override suspend fun execute(argumentsJson: String): ToolExecutionResult = withContext(Dispatchers.IO) {
        val obj = runCatching { json.parseToJsonElement(argumentsJson).jsonObject }.getOrNull()
            ?: return@withContext ToolExecutionResult("", name, "Hata: Gecersiz JSON parametreleri.", isError = true)
        val prompt = obj["prompt"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val aspectRatio = obj["aspect_ratio"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { "1:1" }
        if (prompt.isEmpty()) {
            return@withContext ToolExecutionResult("", name, "Hata: Gorsel istemi (prompt) bos olamaz.", isError = true)
        }

        val cfg = storage.imageConfig.value
        val apiKey = storage.readImageApiKey()
        if (apiKey.isNullOrBlank()) {
            return@withContext ToolExecutionResult(
                invocationId = "",
                toolName = name,
                output = "Hata: Gorsel olusturma API anahtari ayarlanmamis. API sekmesindeki 'Gorsel Olusturma API' bolumunden ekleyin.",
                isError = true
            )
        }
        val modelId = cfg.modelId.trim()
        if (modelId.isEmpty()) {
            return@withContext ToolExecutionResult("", name, "Hata: Gorsel model ID bos.", isError = true)
        }

        val imageResult = runCatching {
            when (cfg.provider) {
                ProviderId.GEMINI -> generateWithGemini(modelId, apiKey, prompt, aspectRatio)
                ProviderId.OPENAI -> generateWithOpenAi(modelId, apiKey, prompt, aspectRatio)
                ProviderId.HUGGINGFACE -> generateWithHuggingFace(modelId, apiKey, prompt)
                ProviderId.OPENROUTER -> generateWithOpenRouter(modelId, apiKey, prompt)
                ProviderId.CLOUDFLARE -> {
                    val (bytes, mime) = CloudflareImageHelper.generate(
                        httpClient = httpClient,
                        accountId = cfg.accountId,
                        modelId = modelId,
                        apiKey = apiKey,
                        prompt = prompt,
                        aspectRatio = aspectRatio
                    )
                    GeneratedImageData(bytes, mime)
                }
                else -> throw IllegalStateException("${cfg.provider.displayName} gorsel uretimi icin desteklenmiyor. Cloudflare, Gemini, OpenAI, Hugging Face veya OpenRouter secin.")
            }
        }

        imageResult.fold(
            onSuccess = { img ->
                val savedFile = storage.saveImageBytes(img.bytes, img.mimeType, prefix = "img_gen")
                ToolExecutionResult(
                    invocationId = "",
                    toolName = name,
                    output = "Gorsel basariyla olusturuldu (${cfg.provider.displayName} / $modelId) ve sohbete eklendi.",
                    generatedImagePath = savedFile.absolutePath,
                    isError = false
                )
            },
            onFailure = { err ->
                ToolExecutionResult(
                    invocationId = "",
                    toolName = name,
                    output = "Gorsel olusturma hatasi (${cfg.provider.displayName} / $modelId): ${err.message}",
                    isError = true
                )
            }
        )
    }

    private fun generateWithGemini(modelId: String, apiKey: String, prompt: String, aspectRatio: String): GeneratedImageData {
        return if (modelId.contains("imagen", ignoreCase = true)) {
            val url = "${ProviderId.GEMINI.baseUrl}/models/$modelId:predict"
            val body = buildJsonObject {
                put("instances", buildJsonArray { add(buildJsonObject { put("prompt", prompt) }) })
                put("parameters", buildJsonObject {
                    put("sampleCount", 1)
                    put("aspectRatio", aspectRatio)
                })
            }.toString()
            val text = executePostJson(url, body, mapOf("x-goog-api-key" to apiKey))
            val pred = json.parseToJsonElement(text).jsonObject["predictions"]?.jsonArray?.firstOrNull()?.jsonObject
                ?: throw IllegalStateException("Imagen yanitinda gorsel verisi bulunamadi.")
            val b64 = pred["bytesBase64Encoded"]?.jsonPrimitive?.contentOrNull
                ?: throw IllegalStateException("bytesBase64Encoded eksik.")
            val mime = pred["mimeType"]?.jsonPrimitive?.contentOrNull ?: "image/png"
            GeneratedImageData(Base64.decode(b64, Base64.DEFAULT), mime)
        } else {
            val url = "${ProviderId.GEMINI.baseUrl}/models/$modelId:generateContent"
            val body = buildJsonObject {
                put("contents", buildJsonArray {
                    add(buildJsonObject {
                        put("parts", buildJsonArray { add(buildJsonObject { put("text", prompt) }) })
                    })
                })
                put("generationConfig", buildJsonObject {
                    put("responseModalities", buildJsonArray {
                        add(kotlinx.serialization.json.JsonPrimitive("IMAGE"))
                        add(kotlinx.serialization.json.JsonPrimitive("TEXT"))
                    })
                })
            }.toString()
            val text = executePostJson(url, body, mapOf("x-goog-api-key" to apiKey))
            val parts = json.parseToJsonElement(text).jsonObject["candidates"]?.jsonArray
                ?.firstOrNull()?.jsonObject?.get("content")?.jsonObject?.get("parts")?.jsonArray
                ?: throw IllegalStateException("Gemini gorsel yaniti bos.")
            val inline = parts.mapNotNull { it.jsonObject["inlineData"]?.jsonObject }.firstOrNull()
                ?: throw IllegalStateException("Yanitta inlineData gorseli bulunamadi.")
            val b64 = inline["data"]?.jsonPrimitive?.contentOrNull
                ?: throw IllegalStateException("Gorsel Base64 verisi bos.")
            val mime = inline["mimeType"]?.jsonPrimitive?.contentOrNull ?: "image/png"
            GeneratedImageData(Base64.decode(b64, Base64.DEFAULT), mime)
        }
    }

    private fun generateWithOpenAi(modelId: String, apiKey: String, prompt: String, aspectRatio: String): GeneratedImageData {
        val size = when (aspectRatio) {
            "16:9", "3:2", "4:3" -> "1536x1024"
            "9:16", "2:3", "3:4" -> "1024x1536"
            else -> "1024x1024"
        }
        val body = buildJsonObject {
            put("model", modelId)
            put("prompt", prompt)
            put("n", 1)
            put("size", size)
        }.toString()
        val text = executePostJson("${ProviderId.OPENAI.baseUrl}/images/generations", body, mapOf("Authorization" to "Bearer $apiKey"))
        val item = json.parseToJsonElement(text).jsonObject["data"]?.jsonArray?.firstOrNull()?.jsonObject
            ?: throw IllegalStateException("OpenAI gorsel yaniti bos.")
        item["b64_json"]?.jsonPrimitive?.contentOrNull?.let { b64 ->
            return GeneratedImageData(Base64.decode(b64, Base64.DEFAULT), "image/png")
        }
        val imgUrl = item["url"]?.jsonPrimitive?.contentOrNull
            ?: throw IllegalStateException("OpenAI yanitinda ne b64_json ne url var.")
        return downloadImage(imgUrl)
    }

    private fun generateWithHuggingFace(modelId: String, apiKey: String, prompt: String): GeneratedImageData {
        val url = "https://router.huggingface.co/hf-inference/models/$modelId"
        val body = buildJsonObject { put("inputs", prompt) }.toString()
        val req = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Accept", "image/png")
            .post(body.toRequestBody(jsonMedia))
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                val err = runCatching { resp.body?.string().orEmpty().take(240) }.getOrDefault("")
                throw IllegalStateException("HTTP ${resp.code}: $err")
            }
            val mime = resp.header("Content-Type")?.substringBefore(";")?.takeIf { it.startsWith("image/") } ?: "image/png"
            val bytes = resp.body?.bytes() ?: throw IllegalStateException("Bos gorsel yaniti.")
            return GeneratedImageData(bytes, mime)
        }
    }

    private fun generateWithOpenRouter(modelId: String, apiKey: String, prompt: String): GeneratedImageData {
        val body = buildJsonObject {
            put("model", modelId)
            put("modalities", buildJsonArray {
                add(kotlinx.serialization.json.JsonPrimitive("image"))
                add(kotlinx.serialization.json.JsonPrimitive("text"))
            })
            put("messages", buildJsonArray {
                add(buildJsonObject {
                    put("role", "user")
                    put("content", prompt)
                })
            })
        }.toString()
        val text = executePostJson(
            "${ProviderId.OPENROUTER.baseUrl}/chat/completions",
            body,
            mapOf(
                "Authorization" to "Bearer $apiKey",
                "HTTP-Referer" to "https://github.com/nameknow/Lityum-AI",
                "X-Title" to "Lityum AI"
            )
        )
        val msg = json.parseToJsonElement(text).jsonObject["choices"]?.jsonArray
            ?.firstOrNull()?.jsonObject?.get("message")?.jsonObject
            ?: throw IllegalStateException("OpenRouter yaniti bos.")
        val urlValue = msg["images"]?.jsonArray?.firstOrNull()?.jsonObject
            ?.get("image_url")?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
            ?: throw IllegalStateException("OpenRouter yanitinda gorsel URL'si bulunamadi.")
        return if (urlValue.startsWith("data:")) {
            val mime = urlValue.substringAfter("data:").substringBefore(";").ifBlank { "image/png" }
            val b64 = urlValue.substringAfter("base64,", "")
            GeneratedImageData(Base64.decode(b64, Base64.DEFAULT), mime)
        } else {
            downloadImage(urlValue)
        }
    }

    private fun executePostJson(url: String, body: String, headers: Map<String, String>): String {
        val builder = Request.Builder().url(url).post(body.toRequestBody(jsonMedia))
        headers.forEach { (k, v) -> builder.addHeader(k, v) }
        httpClient.newCall(builder.build()).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("HTTP ${resp.code}: ${raw.take(260)}")
            }
            return raw
        }
    }

    private fun downloadImage(url: String): GeneratedImageData {
        val req = Request.Builder().url(url).get().build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Gorsel indirilemedi (HTTP ${resp.code}).")
            val mime = resp.header("Content-Type")?.substringBefore(";")?.takeIf { it.startsWith("image/") } ?: "image/png"
            val bytes = resp.body?.bytes() ?: throw IllegalStateException("Bos gorsel dosyasi.")
            return GeneratedImageData(bytes, mime)
        }
    }
}
