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
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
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
            val root = JsonSafe.parseObjectOrNull(data) ?: return@streamSse
            root.obj("error")?.let { err ->
                val msg = err.str("message") ?: "Gemini akış hatası"
                emitEvent(LlmStreamEvent.Error(msg, err.int("code")))
                return@streamSse
            }

            root.obj("usageMetadata")?.let { usage ->
                val input = usage.int("promptTokenCount") ?: 0
                val output = usage.int("candidatesTokenCount") ?: 0
                val cached = usage.int("cachedContentTokenCount") ?: 0
                emitEvent(LlmStreamEvent.UsageInfo(input, output, cached))
            }

            val parts = root.arr("candidates")?.firstOrNull().asObj()
                ?.obj("content")?.arr("parts") ?: return@streamSse

            for (element in parts) {
                val part = element.asObj() ?: continue
                val isThought = part.bool("thought") == true
                val partSig = part.str("thoughtSignature") ?: part.str("thought_signature")
                if (!partSig.isNullOrBlank()) {
                    carriedThoughtSig = partSig
                }
                val text = part.str("text")
                if (!text.isNullOrEmpty()) {
                    if (isThought) {
                        if (request.thinkingEffort != ThinkingEffort.OFF) {
                            emitEvent(LlmStreamEvent.ThinkingDelta(text))
                        }
                    } else {
                        emitEvent(LlmStreamEvent.TextDelta(text))
                    }
                }
                part.obj("functionCall")?.let { fc ->
                    val name = fc.str("name") ?: return@let
                    val id = fc.str("id") ?: "gem_${UUID.randomUUID().toString().take(8)}"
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
                part.obj("inlineData")?.let { inline ->
                    val b64 = inline.str("data") ?: return@let
                    val mime = inline.str("mimeType") ?: "image/png"
                    val bytes = runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrNull() ?: return@let
                    emitEvent(LlmStreamEvent.InlineImageReceived(bytes, mime))
                }
            }
        }
        emitEvent(LlmStreamEvent.Completed)
    }

    internal fun buildPayload(request: LlmRequest, includeThinkingConfig: Boolean): String = buildJsonObject {
        put("systemInstruction", buildJsonObject {
            put("parts", buildJsonArray {
                add(buildJsonObject { put("text", request.staticSystemPrefix) })
            })
        })
        val lastUserIndex = request.messages.indexOfLast { it.role == LlmRole.USER }
        val hasDynamicSuffix = request.dynamicContextSuffix.isNotBlank()
        put("contents", buildJsonArray {
            val idxRef = intArrayOf(0)
            while (idxRef[0] < request.messages.size) {
                val curIdx = idxRef[0]
                val msg = request.messages[curIdx]
                when (msg.role) {
                    LlmRole.USER -> {
                        val effectiveText = if (curIdx == lastUserIndex && hasDynamicSuffix) {
                            if (msg.text.isNotEmpty()) "${msg.text}\n\n${request.dynamicContextSuffix}"
                            else request.dynamicContextSuffix
                        } else {
                            msg.text
                        }
                        add(buildJsonObject {
                            put("role", "user")
                            put("parts", buildJsonArray {
                                if (effectiveText.isNotEmpty()) {
                                    add(buildJsonObject { put("text", effectiveText) })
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
            if (lastUserIndex < 0 && hasDynamicSuffix) {
                add(buildJsonObject {
                    put("role", "user")
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", request.dynamicContextSuffix) })
                    })
                })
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
