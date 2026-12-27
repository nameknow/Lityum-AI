package com.lityum.ai.ai

import com.lityum.ai.data.ProviderId
import com.lityum.ai.data.ThinkingEffort
import com.lityum.ai.tools.ToolInvocation
import kotlinx.coroutines.flow.Flow

enum class LlmRole {
    USER,
    ASSISTANT,
    TOOL
}

data class LlmImage(
    val base64: String,
    val mimeType: String
)

data class LlmMessage(
    val role: LlmRole,
    val text: String,
    val images: List<LlmImage> = emptyList(),
    val thinkingText: String? = null,
    val toolCalls: List<ToolInvocation> = emptyList(),
    val toolCallId: String? = null,
    val toolName: String? = null
)

data class LlmToolSpec(
    val name: String,
    val description: String,
    val parametersSchemaJson: String
)

data class LlmRequest(
    val provider: ProviderId,
    val apiKey: String,
    val modelId: String,
    val staticSystemPrefix: String,
    val dynamicContextSuffix: String,
    val messages: List<LlmMessage>,
    val tools: List<LlmToolSpec>,
    val maxTokens: Int = 4096,
    val thinkingEffort: ThinkingEffort = ThinkingEffort.OFF
)

sealed interface LlmStreamEvent {
    data class ThinkingDelta(val text: String) : LlmStreamEvent
    data class TextDelta(val text: String) : LlmStreamEvent
    data class ToolCallReady(val invocation: ToolInvocation) : LlmStreamEvent
    data class InlineImageReceived(val bytes: ByteArray, val mimeType: String) : LlmStreamEvent
    data class UsageInfo(
        val inputTokens: Int,
        val outputTokens: Int,
        val cachedInputTokens: Int
    ) : LlmStreamEvent
    data object Completed : LlmStreamEvent
    data class Error(val message: String, val httpCode: Int? = null) : LlmStreamEvent
}

interface LlmProviderClient {
    fun stream(request: LlmRequest): Flow<LlmStreamEvent>
}
