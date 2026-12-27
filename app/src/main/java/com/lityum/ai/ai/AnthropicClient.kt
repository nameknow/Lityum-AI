package com.lityum.ai.ai

import com.lityum.ai.data.ProviderId
import com.lityum.ai.tools.ToolInvocation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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
        val httpReq = Request.Builder()
            .url(url)
            .addHeader("x-api-key", request.apiKey)
            .addHeader("anthropic-version", "2023-06-01")
            .addHeader("content-type", "application/json")
            .addHeader("Accept", "text/event-stream")
            .post(buildPayload(request).toRequestBody(mediaType))
            .build()

        val activeTools = mutableMapOf<Int, PendingToolBlock>()
        var inputTokens = 0
        var outputTokens = 0
        var cachedTokens = 0

        try {
            httpClient.streamSse(httpReq) { eventType, data ->
                if (data.isBlank() || data == "[DONE]") return@streamSse
                val root = runCatching { json.parseToJsonElement(data).jsonObject }.getOrNull() ?: return@streamSse
                val resolvedType = eventType ?: root["type"]?.jsonPrimitive?.contentOrNull
                when (resolvedType) {
                    "message_start" -> {
                        val usage = root["message"]?.jsonObject?.get("usage")?.jsonObject
                        inputTokens = usage?.get("input_tokens")?.jsonPrimitive?.intOrNull ?: inputTokens
                        cachedTokens = usage?.get("cache_read_input_tokens")?.jsonPrimitive?.intOrNull ?: cachedTokens
                    }
                    "content_block_start" -> {
                        val index = root["index"]?.jsonPrimitive?.intOrNull ?: return@streamSse
                        val block = root["content_block"]?.jsonObject ?: return@streamSse
                        if (block["type"]?.jsonPrimitive?.contentOrNull == "tool_use") {
                            val id = block["id"]?.jsonPrimitive?.contentOrNull ?: "tool_$index"
                            val name = block["name"]?.jsonPrimitive?.contentOrNull ?: return@streamSse
                            activeTools[index] = PendingToolBlock(id, name)
                        }
                    }
                    "content_block_delta" -> {
                        val index = root["index"]?.jsonPrimitive?.intOrNull ?: 0
                        val delta = root["delta"]?.jsonObject ?: return@streamSse
                        when (delta["type"]?.jsonPrimitive?.contentOrNull) {
                            "text_delta" -> {
                                delta["text"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() }?.let {
                                    emit(LlmStreamEvent.TextDelta(it))
                                }
                            }
                            "thinking_delta" -> {
                                delta["thinking"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() }?.let {
                                    emit(LlmStreamEvent.ThinkingDelta(it))
                                }
                            }
                            "input_json_delta" -> {
                                delta["partial_json"]?.jsonPrimitive?.contentOrNull?.let { part ->
                                    activeTools[index]?.args?.append(part)
                                }
                            }
                        }
                    }
                    "content_block_stop" -> {
                        val index = root["index"]?.jsonPrimitive?.intOrNull ?: return@streamSse
                        val pending = activeTools.remove(index) ?: return@streamSse
                        val argsJson = pending.args.toString().ifBlank { "{}" }
                        emit(LlmStreamEvent.ToolCallReady(ToolInvocation(pending.id, pending.name, argsJson)))
                    }
                    "message_delta" -> {
                        val usage = root["usage"]?.jsonObject
                        outputTokens = usage?.get("output_tokens")?.jsonPrimitive?.intOrNull ?: outputTokens
                        emit(LlmStreamEvent.UsageInfo(inputTokens, outputTokens, cachedTokens))
                    }
                    "error" -> {
                        val msg = root["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
                            ?: "Anthropic akis hatasi"
                        emit(LlmStreamEvent.Error(msg))
                        return@streamSse
                    }
                }
            }
            activeTools.values.forEach { pending ->
                emit(LlmStreamEvent.ToolCallReady(ToolInvocation(pending.id, pending.name, pending.args.toString().ifBlank { "{}" })))
            }
            emit(LlmStreamEvent.Completed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emit(LlmStreamEvent.Error(e.message ?: "Anthropic baglanti hatasi.", (e as? LlmHttpException)?.code))
        }
    }

    private fun buildPayload(request: LlmRequest): String = buildJsonObject {
        put("model", request.modelId)
        put("max_tokens", request.maxTokens)
        put("stream", true)
        put("system", buildJsonArray {
            // Mandatory prompt caching rule: cache_control ephemeral on static prefix block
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
                        // Group consecutive tool results into a single user message for Anthropic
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
}
