package com.lityum.ai.ai

import android.util.Base64
import com.lityum.ai.data.ProviderId
import com.lityum.ai.data.ThinkingEffort
import com.lityum.ai.tools.ToolInvocation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.UUID

class GeminiClient(
    private val httpClient: OkHttpClient
) : LlmProviderClient {
    private val json = Json { ignoreUnknownKeys = true }
    private val mediaType = "application/json; charset=utf-8".toMediaType()

    override fun stream(request: LlmRequest): Flow<LlmStreamEvent> = flow {
        val url = "${ProviderId.GEMINI.baseUrl}/models/${request.modelId}:streamGenerateContent?alt=sse"
        val shouldTryThinkingConfig = supportsThinkingConfig(request.modelId)
        try {
            executeStream(url, request, includeThinkingConfig = shouldTryThinkingConfig) { emit(it) }
        } catch (e: LlmHttpException) {
            if (shouldTryThinkingConfig && e.code == 400 && isThinkingParamError(e.message)) {
                try {
                    executeStream(url, request, includeThinkingConfig = false) { emit(it) }
                } catch (retryErr: CancellationException) {
                    throw retryErr
                } catch (retryErr: Exception) {
                    emit(
                        LlmStreamEvent.Error(
                            retryErr.message ?: "Gemini isteği başarısız oldu.",
                            (retryErr as? LlmHttpException)?.code
                        )
                    )
                }
            } else {
                emit(LlmStreamEvent.Error(e.message ?: "Gemini HTTP hatası.", e.code))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emit(LlmStreamEvent.Error(e.message ?: "Gemini bağlantı hatası."))
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun executeStream(
        url: String,
        request: LlmRequest,
        includeThinkingConfig: Boolean,
        emitEvent: suspend (LlmStreamEvent) -> Unit
    ) {
        val body = buildPayload(request, includeThinkingConfig)
        val httpReq = Request.Builder()
            .url(url)
            .addHeader("x-goog-api-key", request.apiKey)
            .addHeader("Accept", "text/event-stream")
            .post(body.toRequestBody(mediaType))
            .build()

        var carriedThoughtSig: String? = null

        httpClient.streamSse(httpReq) { _, data ->
            if (data.isBlank() || data == "[DONE]") return@streamSse
            val root = runCatching { json.parseToJsonElement(data).jsonObject }.getOrNull() ?: return@streamSse
            root["error"]?.jsonObject?.let { err ->
                val msg = err["message"]?.jsonPrimitive?.contentOrNull ?: "Gemini akış hatası"
                emitEvent(LlmStreamEvent.Error(msg, err["code"]?.jsonPrimitive?.intOrNull))
                return@streamSse
            }

            root["usageMetadata"]?.jsonObject?.let { usage ->
                val input = usage["promptTokenCount"]?.jsonPrimitive?.intOrNull ?: 0
                val output = usage["candidatesTokenCount"]?.jsonPrimitive?.intOrNull ?: 0
                val cached = usage["cachedContentTokenCount"]?.jsonPrimitive?.intOrNull ?: 0
                emitEvent(LlmStreamEvent.UsageInfo(input, output, cached))
            }

            val parts = root["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
                ?.get("content")?.jsonObject
                ?.get("parts")?.jsonArray ?: return@streamSse

            for (element in parts) {
                val part = element as? JsonObject ?: continue
                val isThought = part["thought"]?.jsonPrimitive?.booleanOrNull == true
                val partSig = part["thoughtSignature"]?.jsonPrimitive?.contentOrNull
                    ?: part["thought_signature"]?.jsonPrimitive?.contentOrNull
                if (!partSig.isNullOrBlank()) {
                    carriedThoughtSig = partSig
                }
                val text = part["text"]?.jsonPrimitive?.contentOrNull
                if (!text.isNullOrEmpty()) {
                    if (isThought) {
                        if (request.thinkingEffort != ThinkingEffort.OFF) {
                            emitEvent(LlmStreamEvent.ThinkingDelta(text))
                        }
                    } else {
                        emitEvent(LlmStreamEvent.TextDelta(text))
                    }
                }
                part["functionCall"]?.jsonObject?.let { fc ->
                    val name = fc["name"]?.jsonPrimitive?.contentOrNull ?: return@let
                    val id = fc["id"]?.jsonPrimitive?.contentOrNull ?: "gem_${UUID.randomUUID().toString().take(8)}"
                    val args = fc["args"]?.toString() ?: "{}"
                    emitEvent(
                        LlmStreamEvent.ToolCallReady(
                            ToolInvocation(
                                id = id,
                                name = name,
                                argumentsJson = args,
                                thoughtSignature = partSig ?: carriedThoughtSig
                            )
                        )
                    )
                }
                part["inlineData"]?.jsonObject?.let { inline ->
                    val b64 = inline["data"]?.jsonPrimitive?.contentOrNull ?: return@let
                    val mime = inline["mimeType"]?.jsonPrimitive?.contentOrNull ?: "image/png"
                    val bytes = runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrNull() ?: return@let
                    emitEvent(LlmStreamEvent.InlineImageReceived(bytes, mime))
                }
            }
        }
        emitEvent(LlmStreamEvent.Completed)
    }

    private fun buildPayload(request: LlmRequest, includeThinkingConfig: Boolean): String = buildJsonObject {
        put("systemInstruction", buildJsonObject {
            put("parts", buildJsonArray {
                add(buildJsonObject { put("text", request.staticSystemPrefix) })
                if (request.dynamicContextSuffix.isNotBlank()) {
                    add(buildJsonObject { put("text", request.dynamicContextSuffix) })
                }
            })
        })
        put("contents", buildJsonArray {
            val idxRef = intArrayOf(0)
            while (idxRef[0] < request.messages.size) {
                val msg = request.messages[idxRef[0]]
                when (msg.role) {
                    LlmRole.USER -> {
                        add(buildJsonObject {
                            put("role", "user")
                            put("parts", buildJsonArray {
                                if (msg.text.isNotEmpty()) {
                                    add(buildJsonObject { put("text", msg.text) })
                                }
                                msg.images.forEach { img ->
                                    add(buildJsonObject {
                                        put("inlineData", buildJsonObject {
                                            put("mimeType", img.mimeType)
                                            put("data", img.base64)
                                        })
                                    })
                                }
                            })
                        })
                        idxRef[0]++
                    }
                    LlmRole.ASSISTANT -> {
                        add(buildJsonObject {
                            put("role", "model")
                            put("parts", buildJsonArray {
                                if (msg.text.isNotEmpty()) {
                                    add(buildJsonObject { put("text", msg.text) })
                                }
                                msg.toolCalls.forEachIndexed { callIdx, call ->
                                    val argsObj = runCatching { json.parseToJsonElement(call.argumentsJson) }
                                        .getOrDefault(buildJsonObject {})
                                    add(buildJsonObject {
                                        put("functionCall", buildJsonObject {
                                            put("name", call.name)
                                            put("args", argsObj)
                                        })
                                        val sig = call.thoughtSignature
                                            ?: if (callIdx == 0) SKIP_THOUGHT_SIGNATURE else null
                                        if (!sig.isNullOrBlank()) {
                                            put("thoughtSignature", sig)
                                        }
                                    })
                                }
                            })
                        })
                        idxRef[0]++
                    }
                    LlmRole.TOOL -> {
                        add(buildJsonObject {
                            put("role", "user")
                            put("parts", buildJsonArray {
                                while (idxRef[0] < request.messages.size && request.messages[idxRef[0]].role == LlmRole.TOOL) {
                                    val toolMsg = request.messages[idxRef[0]]
                                    add(buildJsonObject {
                                        put("functionResponse", buildJsonObject {
                                            put("name", toolMsg.toolName ?: "tool")
                                            put("response", buildJsonObject {
                                                put("result", toolMsg.text)
                                            })
                                        })
                                    })
                                    idxRef[0]++
                                }
                            })
                        })
                    }
                }
            }
        })
        if (request.tools.isNotEmpty()) {
            put("tools", buildJsonArray {
                add(buildJsonObject {
                    put("functionDeclarations", buildJsonArray {
                        request.tools.forEach { spec ->
                            val params = runCatching { json.parseToJsonElement(spec.parametersSchemaJson) }
                                .getOrDefault(buildJsonObject { put("type", "object") })
                            add(buildJsonObject {
                                put("name", spec.name)
                                put("description", spec.description)
                                put("parameters", params)
                            })
                        }
                    })
                })
            })
        }
        put("generationConfig", buildJsonObject {
            put("maxOutputTokens", request.maxTokens)
            if (includeThinkingConfig) {
                put("thinkingConfig", buildThinkingConfig(request.modelId, request.thinkingEffort))
            }
        })
    }.toString()

    internal fun buildThinkingConfig(modelId: String, effort: ThinkingEffort): JsonObject = buildJsonObject {
        val showThoughts = effort != ThinkingEffort.OFF
        put("includeThoughts", showThoughts)
        if (usesThinkingLevel(modelId)) {
            put("thinkingLevel", thinkingLevelFor(effort))
        } else {
            put("thinkingBudget", thinkingBudgetFor(effort))
        }
    }

    private fun isThinkingParamError(message: String?): Boolean {
        val lower = message.orEmpty().lowercase()
        return lower.contains("thinking") || lower.contains("budget") || lower.contains("level")
    }

    private fun usesThinkingLevel(modelId: String): Boolean {
        val lower = modelId.lowercase()
        return lower.contains("gemini-3") ||
            lower.contains("gemini-4") ||
            lower.contains("helium") ||
            lower.contains("neon") ||
            lower.contains("carbon")
    }

    private fun thinkingLevelFor(effort: ThinkingEffort): String = when (effort) {
        ThinkingEffort.OFF -> "MINIMAL"
        ThinkingEffort.LOW -> "LOW"
        ThinkingEffort.MEDIUM -> "MEDIUM"
        ThinkingEffort.HIGH -> "HIGH"
    }

    private fun thinkingBudgetFor(effort: ThinkingEffort): Int = when (effort) {
        ThinkingEffort.OFF -> 0
        ThinkingEffort.LOW -> 1024
        ThinkingEffort.MEDIUM -> 4096
        ThinkingEffort.HIGH -> 12288
    }

    private fun supportsThinkingConfig(modelId: String): Boolean {
        val lower = modelId.lowercase()
        return lower.contains("gemini-2.5") ||
            lower.contains("gemini-3") ||
            lower.contains("gemini-4") ||
            lower.contains("helium") ||
            lower.contains("neon") ||
            lower.contains("carbon") ||
            lower.contains("thinking")
    }

    companion object {
        private const val SKIP_THOUGHT_SIGNATURE = "skip_thought_signature_validator"
    }
}
