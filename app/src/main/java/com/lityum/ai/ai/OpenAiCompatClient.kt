package com.lityum.ai.ai

import com.lityum.ai.data.ProviderId
import com.lityum.ai.data.ThinkingEffort
import com.lityum.ai.tools.ToolInvocation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.serialization.json.Json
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

class OpenAiCompatClient(
    private val httpClient: OkHttpClient
) : LlmProviderClient {
    private val json = Json { ignoreUnknownKeys = true }
    private val mediaType = "application/json; charset=utf-8".toMediaType()

    private class PendingToolCall(
        var id: String = "",
        var name: String = "",
        val args: StringBuilder = StringBuilder()
    )

    override fun stream(request: LlmRequest): Flow<LlmStreamEvent> = flow {
        val url = "${request.provider.baseUrl}/chat/completions"
        val tryReasoning = request.thinkingEffort != ThinkingEffort.OFF &&
            request.provider in setOf(ProviderId.OPENAI, ProviderId.OPENROUTER, ProviderId.GROQ)
        try {
            executeStream(
                url = url,
                request = request,
                includeStreamOptions = true,
                includeReasoningEffort = tryReasoning
            ) { emit(it) }
        } catch (e: LlmHttpException) {
            val msg = e.message.orEmpty()
            val retryNoStreamOpts = e.code == 400 && msg.contains("stream_options", ignoreCase = true)
            val retryNoReasoning = tryReasoning && e.code == 400 &&
                (msg.contains("reasoning", ignoreCase = true) || msg.contains("effort", ignoreCase = true))
            val retryTransient = e.code == 429 || e.code == 503
            if (retryNoStreamOpts || retryNoReasoning || retryTransient) {
                if (retryTransient) delay(1500)
                try {
                    executeStream(
                        url = url,
                        request = request,
                        includeStreamOptions = !retryNoStreamOpts,
                        includeReasoningEffort = tryReasoning && !retryNoReasoning
                    ) { emit(it) }
                } catch (retryErr: CancellationException) {
                    throw retryErr
                } catch (retryErr: Exception) {
                    emit(LlmStreamEvent.Error(retryErr.message ?: "${request.provider.displayName} hatası.", (retryErr as? LlmHttpException)?.code))
                }
            } else {
                emit(LlmStreamEvent.Error(e.message ?: "${request.provider.displayName} HTTP hatası.", e.code))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emit(LlmStreamEvent.Error(e.message ?: "${request.provider.displayName} bağlantı hatası."))
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun executeStream(
        url: String,
        request: LlmRequest,
        includeStreamOptions: Boolean,
        includeReasoningEffort: Boolean,
        emitEvent: suspend (LlmStreamEvent) -> Unit
    ) {
        val reqBuilder = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer ${request.apiKey}")
            .addHeader("Accept", "text/event-stream")
            .post(buildPayload(request, includeStreamOptions, includeReasoningEffort).toRequestBody(mediaType))
        if (request.provider == ProviderId.OPENROUTER) {
            reqBuilder.addHeader("HTTP-Referer", "https://github.com/nameknow/Lityum-AI")
            reqBuilder.addHeader("X-Title", "Lityum AI")
        }

        val pendingTools = sortedMapOf<Int, PendingToolCall>()
        httpClient.streamSse(reqBuilder.build()) { _, data ->
            if (data.isBlank() || data == "[DONE]") return@streamSse
            val root = runCatching { json.parseToJsonElement(data).jsonObject }.getOrNull() ?: return@streamSse
            root["error"]?.jsonObject?.let { err ->
                val msg = err["message"]?.jsonPrimitive?.contentOrNull ?: "Akış hatası"
                emitEvent(LlmStreamEvent.Error(msg, err["code"]?.jsonPrimitive?.intOrNull))
                return@streamSse
            }
            root["usage"]?.jsonObject?.let { usage ->
                val input = usage["prompt_tokens"]?.jsonPrimitive?.intOrNull ?: 0
                val output = usage["completion_tokens"]?.jsonPrimitive?.intOrNull ?: 0
                val cached = usage["prompt_tokens_details"]?.jsonObject?.get("cached_tokens")?.jsonPrimitive?.intOrNull
                    ?: usage["prompt_cache_hit_tokens"]?.jsonPrimitive?.intOrNull
                    ?: 0
                emitEvent(LlmStreamEvent.UsageInfo(input, output, cached))
            }

            val delta = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                ?.get("delta")?.jsonObject ?: return@streamSse

            val reasoning = delta["reasoning_content"]?.jsonPrimitive?.contentOrNull
                ?: delta["reasoning"]?.jsonPrimitive?.contentOrNull
            if (!reasoning.isNullOrEmpty() && request.thinkingEffort != ThinkingEffort.OFF) {
                emitEvent(LlmStreamEvent.ThinkingDelta(reasoning))
            }
            val content = delta["content"]?.jsonPrimitive?.contentOrNull
            if (!content.isNullOrEmpty()) {
                emitEvent(LlmStreamEvent.TextDelta(content))
            }
            delta["tool_calls"]?.jsonArray?.forEach { elem ->
                val obj = elem.jsonObject
                val idx = obj["index"]?.jsonPrimitive?.intOrNull ?: 0
                val slot = pendingTools.getOrPut(idx) { PendingToolCall() }
                obj["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let { slot.id = it }
                obj["function"]?.jsonObject?.let { fn ->
                    fn["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let { slot.name += it }
                    fn["arguments"]?.jsonPrimitive?.contentOrNull?.let { slot.args.append(it) }
                }
            }
        }
        pendingTools.values.forEach { slot ->
            if (slot.name.isNotBlank()) {
                val id = slot.id.ifBlank { "call_${UUID.randomUUID().toString().take(8)}" }
                emitEvent(LlmStreamEvent.ToolCallReady(ToolInvocation(id, slot.name, slot.args.toString().ifBlank { "{}" })))
            }
        }
        emitEvent(LlmStreamEvent.Completed)
    }

    private fun buildPayload(
        request: LlmRequest,
        includeStreamOptions: Boolean,
        includeReasoningEffort: Boolean
    ): String = buildJsonObject {
        put("model", request.modelId)
        put("stream", true)
        put("max_tokens", request.maxTokens)
        if (includeReasoningEffort) {
            val effortStr = when (request.thinkingEffort) {
                ThinkingEffort.LOW -> "low"
                ThinkingEffort.MEDIUM -> "medium"
                ThinkingEffort.HIGH -> "high"
                ThinkingEffort.OFF -> null
            }
            if (effortStr != null) {
                put("reasoning_effort", effortStr)
            }
        }
        if (includeStreamOptions && request.provider != ProviderId.HUGGINGFACE) {
            put("stream_options", buildJsonObject { put("include_usage", true) })
        }
        val lastUserIndex = request.messages.indexOfLast { it.role == LlmRole.USER }
        put("messages", buildJsonArray {
            add(buildJsonObject {
                put("role", "system")
                put("content", request.staticSystemPrefix)
            })
            request.messages.forEachIndexed { idx, msg ->
                when (msg.role) {
                    LlmRole.USER -> {
                        val effectiveText = if (idx == lastUserIndex && request.dynamicContextSuffix.isNotBlank()) {
                            "${msg.text}\n\n${request.dynamicContextSuffix}"
                        } else {
                            msg.text
                        }
                        add(buildJsonObject {
                            put("role", "user")
                            if (msg.images.isEmpty()) {
                                put("content", effectiveText)
                            } else {
                                put("content", buildJsonArray {
                                    if (effectiveText.isNotEmpty()) {
                                        add(buildJsonObject {
                                            put("type", "text")
                                            put("text", effectiveText)
                                        })
                                    }
                                    msg.images.forEach { img ->
                                        add(buildJsonObject {
                                            put("type", "image_url")
                                            put("image_url", buildJsonObject {
                                                put("url", "data:${img.mimeType};base64,${img.base64}")
                                            })
                                        })
                                    }
                                })
                            }
                        })
                    }
                    LlmRole.ASSISTANT -> {
                        add(buildJsonObject {
                            put("role", "assistant")
                            put("content", msg.text.ifEmpty { null })
                            if (!msg.thinkingText.isNullOrBlank() && request.provider == ProviderId.DEEPSEEK) {
                                put("reasoning_content", msg.thinkingText)
                            }
                            if (msg.toolCalls.isNotEmpty()) {
                                put("tool_calls", buildJsonArray {
                                    msg.toolCalls.forEach { call ->
                                        add(buildJsonObject {
                                            put("id", call.id)
                                            put("type", "function")
                                            put("function", buildJsonObject {
                                                put("name", call.name)
                                                put("arguments", call.argumentsJson.ifBlank { "{}" })
                                            })
                                        })
                                    }
                                })
                            }
                        })
                    }
                    LlmRole.TOOL -> {
                        add(buildJsonObject {
                            put("role", "tool")
                            put("tool_call_id", msg.toolCallId ?: "unknown")
                            put("content", msg.text)
                        })
                    }
                }
            }
        })
        if (request.tools.isNotEmpty()) {
            put("tools", buildJsonArray {
                request.tools.forEach { spec ->
                    val params = runCatching { json.parseToJsonElement(spec.parametersSchemaJson) }
                        .getOrDefault(buildJsonObject { put("type", "object") })
                    add(buildJsonObject {
                        put("type", "function")
                        put("function", buildJsonObject {
                            put("name", spec.name)
                            put("description", spec.description)
                            put("parameters", params)
                        })
                    })
                }
            })
        }
    }.toString()
}
