package com.lityum.ai.ai

import com.lityum.ai.data.AgentPhase
import com.lityum.ai.data.AgentProfile
import com.lityum.ai.data.AgentTaskItem
import com.lityum.ai.data.ChatAttachment
import com.lityum.ai.data.LityumSkill
import com.lityum.ai.data.ToolTraceItem
import com.lityum.ai.data.VerifyReport
import com.lityum.ai.data.WebSource
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

data class AgentExecutionContext(
    val conversationId: String,
    val workspaceId: String
) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<AgentExecutionContext>
}

data class AgentRunConfig(
    val conversationId: String = "",
    val activeSlashSkill: LityumSkill? = null,
    val agentModeEnabled: Boolean = false,
    val requestedProfile: AgentProfile = AgentProfile.AUTO,
    val phase: AgentPhase = AgentPhase.IDLE,
    val workspaceId: String? = null,
    val anchorSummary: String? = null,
    val compactedUpToMessageId: String? = null,
    val sessionSpentUsd: Double = 0.0,
    val sessionBudgetUsd: Double = 0.0
)

sealed interface AgentEvent {
    data class ThinkingDelta(val text: String) : AgentEvent
    data class TextDelta(val text: String) : AgentEvent
    data class ToolProgress(val toolName: String, val status: String) : AgentEvent
    data class ImageAttached(val attachment: ChatAttachment) : AgentEvent
    data class WebSourcesFound(val sources: List<WebSource>) : AgentEvent
    data class ContextCompacted(val beforeTokens: Int, val afterTokens: Int, val summary: String) : AgentEvent
    data class PhaseChanged(val phase: AgentPhase, val profile: AgentProfile) : AgentEvent
    data class PlanReadyForApproval(val summary: String, val tasks: List<AgentTaskItem>) : AgentEvent
    data class VerifyReportReady(val report: VerifyReport) : AgentEvent
    data class BudgetWarning(val spentUsd: Double, val budgetUsd: Double) : AgentEvent
    data class Done(
        val finalText: String,
        val finalThinking: String?,
        val attachments: List<ChatAttachment>,
        val inputTokens: Int = 0,
        val outputTokens: Int = 0,
        val cachedTokens: Int = 0,
        val webSources: List<WebSource> = emptyList(),
        val toolTraces: List<ToolTraceItem> = emptyList(),
        val maskedSavedTokens: Int = 0,
        val workspaceMutated: Boolean = false
    ) : AgentEvent
    data class Error(val message: String) : AgentEvent
}
