package com.lityum.ai.ai

import com.lityum.ai.data.ProviderId
import com.lityum.ai.data.ThinkingEffort
import com.lityum.ai.tools.ToolInvocation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

class AnthropicClient(
    private val httpClient: OkHttpClient
) : LlmProviderClient {
    private val json = Json { ignoreUnknownKeys = true }
    private val mediaType = "application/json; charset=utf-8".toMediaType()

    private class PendingToolBlock(val id: String, val name: String, val args: StringBuilder = StringBuilder())

    override fun stream(request: LlmRequest): Flow<LlmStreamEvent> = flow {
        val url = "${ProviderId.ANTHROPIC.baseUrl}/messages"
        val shouldTryThinking = request.thinkingEffort != ThinkingEffort.OFF
        try {
            executeStream(url, request, includeThinking = shouldTryThinking) { emit(it) }
        } catch (e: LlmHttpException) {
            if (shouldTryThinking && e.code == 400 && e.message.orEmpty().contains("thinking", ignoreCase = true)) {
                try {
                    executeStream(url, request, includeThinking = false) { emit(it) }
                } catch (retryErr: CancellationException) {
                    throw retryErr
                } catch (retryErr: Exception) {
                    emit(LlmStreamEvent.Error(retryErr.message ?: "Anthropic isteği başarısız oldu.", (retryErr as? LlmHttpException)?.code))
                }
            } else {
                emit(LlmStreamEvent.Error(e.message ?: "Anthropic HTTP hatası.", e.code))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emit(LlmStreamEvent.Error(e.message ?: "Anthropic bağlantı hatası.", (e as? LlmHttpException)?.code))
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun executeStream(
        url: String,
        request: LlmRequest,
        includeThinking: Boolean,
        emitEvent: suspend (LlmStreamEvent) -> Unit
    ) {
        val httpReq = Request.Builder()
            .url(url)
            .addHeader("x-api-key", request.apiKey)
            .addHeader("anthropic-version", "2023-06-01")
            .addHeader("content-type", "application/json")
            .addHeader("Accept", "text/event-stream")
            .post(buildPayload(request, includeThinking).toRequestBody(mediaType))
            .build()

        val activeTools = mutableMapOf<Int, PendingToolBlock>()
        var inputTokens = 0
        var outputTokens = 0
        var cachedTokens = 0

        httpClient.streamSse(httpReq) { eventType, data ->
            if (data.isBlank() || data == "[DONE]") return@streamSse
            val root = JsonSafe.parseObjectOrNull(data) ?: return@streamSse
            val resolvedType = eventType ?: root.str("type")
            when (resolvedType) {
                "message_start" -> {
                    val usage = root.obj("message")?.obj("usage")
                    inputTokens = usage?.int("input_tokens") ?: inputTokens
                    cachedTokens = usage?.int("cache_read_input_tokens") ?: cachedTokens
                }
                "content_block_start" -> {
                    val index = root.int("index") ?: return@streamSse
                    val block = root.obj("content_block") ?: return@streamSse
                    if (block.str("type") == "tool_use") {
                        val id = block.str("id") ?: "tool_$index"
                        val name = block.str("name") ?: return@streamSse
                        activeTools[index] = PendingToolBlock(id, name)
                    }
                }
                "content_block_delta" -> {
                    val index = root.int("index") ?: 0
                    val delta = root.obj("delta") ?: return@streamSse
                    when (delta.str("type")) {
                        "text_delta" -> {
                            delta.str("text")?.takeIf { it.isNotEmpty() }?.let {
                                emitEvent(LlmStreamEvent.TextDelta(it))
                            }
                        }
                        "thinking_delta" -> {
                            delta.str("thinking")?.takeIf { it.isNotEmpty() }?.let {
                                emitEvent(LlmStreamEvent.ThinkingDelta(it))
                            }
                        }
                        "input_json_delta" -> {
                            delta.str("partial_json")?.let { part ->
                                activeTools[index]?.args?.append(part)
                            }
                        }
                    }
                }
                "content_block_stop" -> {
                    val index = root.int("index") ?: return@streamSse
                    val pending = activeTools.remove(index) ?: return@streamSse
                    val argsJson = pending.args.toString().ifBlank { "{}" }
                    emitEvent(LlmStreamEvent.ToolCallReady(ToolInvocation(pending.id, pending.name, argsJson)))
                }
                "message_delta" -> {
                    val usage = root.obj("usage")
                    outputTokens = usage?.int("output_tokens") ?: outputTokens
                    emitEvent(LlmStreamEvent.UsageInfo(inputTokens, outputTokens, cachedTokens))
                }
                "error" -> {
                    val msg = root.obj("error")?.str("message") ?: "Anthropic akış hatası"
                    emitEvent(LlmStreamEvent.Error(msg))
                    return@streamSse
                }
            }
        }
        activeTools.values.forEach { pending ->
            emitEvent(LlmStreamEvent.ToolCallReady(ToolInvocation(pending.id, pending.name, pending.args.toString().ifBlank { "{}" })))
        }
        emitEvent(LlmStreamEvent.Completed)
    }

    private fun buildPayload(request: LlmRequest, includeThinking: Boolean): String = buildJsonObject {
        val thinkingBudget = if (includeThinking) thinkingBudgetFor(request.thinkingEffort) else 0
        val effectiveMaxTokens = if (thinkingBudget > 0) {
            maxOf(request.maxTokens, thinkingBudget + 4096)
        } else {
            request.maxTokens
        }
        put("model", request.modelId)
        put("max_tokens", effectiveMaxTokens)
        put("stream", true)
        if (thinkingBudget > 0) {
            put("thinking", buildJsonObject {
                put("type", "enabled")
                put("budget_tokens", thinkingBudget)
            })
        }
        put("system", buildJsonArray {
            add(buildJsonObject {
                put("type", "text")
                put("text", request.staticSystemPrefix)
                put("cache_control", buildJsonObject {
                    put("type", "ephemeral")
                })
            })
            if (request.dynamicContextSuffix.isNotBlank()) {
                add(buildJsonObject {
                    put("type", "text")
                    put("text", request.dynamicContextSuffix)
                })
            }
        })
        if (request.tools.isNotEmpty()) {
            put("tools", buildJsonArray {
                request.tools.forEachIndexed { idx, spec ->
                    val schema = runCatching { json.parseToJsonElement(spec.parametersSchemaJson) }
                        .getOrDefault(buildJsonObject { put("type", "object") })
                    add(buildJsonObject {
                        put("name", spec.name)
                        put("description", spec.description)
                        put("input_schema", schema)
                        if (idx == request.tools.lastIndex) {
                            put("cache_control", buildJsonObject { put("type", "ephemeral") })
                        }
                    })
                }
            })
        }
        put("messages", buildJsonArray {
            var i = 0
            while (i < request.messages.size) {
                val msg = request.messages[i]
                when (msg.role) {
                    LlmRole.USER -> {
                        add(buildJsonObject {
                            put("role", "user")
                            put("content", buildJsonArray {
                                msg.images.forEach { img ->
                                    add(buildJsonObject {
                                        put("type", "image")
                                        put("source", buildJsonObject {
                                            put("type", "base64")
                                            put("media_type", img.mimeType)
                                            put("data", img.base64)
                                        })
                                    })
                                }
                                if (msg.text.isNotEmpty() || msg.images.isEmpty()) {
                                    add(buildJsonObject {
                                        put("type", "text")
                                        put("text", msg.text)
                                    })
                                }
                            })
                        })
                        i++
                    }
                    LlmRole.ASSISTANT -> {
                        add(buildJsonObject {
                            put("role", "assistant")
                            put("content", buildJsonArray {
                                if (msg.text.isNotEmpty()) {
                                    add(buildJsonObject {
                                        put("type", "text")
                                        put("text", msg.text)
                                    })
                                }
                                msg.toolCalls.forEach { call ->
                                    val inputObj = runCatching { json.parseToJsonElement(call.argumentsJson) }
                                        .getOrDefault(buildJsonObject {})
                                    add(buildJsonObject {
                                        put("type", "tool_use")
                                        put("id", call.id)
                                        put("name", call.name)
                                        put("input", inputObj)
                                    })
                                }
                            })
                        })
                        i++
                    }
                    LlmRole.TOOL -> {
                        add(buildJsonObject {
                            put("role", "user")
                            put("content", buildJsonArray {
                                while (i < request.messages.size && request.messages[i].role == LlmRole.TOOL) {
                                    val toolMsg = request.messages[i]
                                    add(buildJsonObject {
                                        put("type", "tool_result")
                                        put("tool_use_id", toolMsg.toolCallId ?: "unknown")
                                        put("content", toolMsg.text)
                                    })
                                    i++
                                }
                            })
                        })
                    }
                }
            }
        })
    }.toString()

    private fun thinkingBudgetFor(effort: ThinkingEffort): Int = when (effort) {
        ThinkingEffort.OFF -> 0
        ThinkingEffort.LOW -> 1024
        ThinkingEffort.MEDIUM -> 4096
        ThinkingEffort.HIGH -> 10240
    }
}
