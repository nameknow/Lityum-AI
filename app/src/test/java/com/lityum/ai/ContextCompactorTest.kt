package com.lityum.ai

import com.lityum.ai.ai.CompactionSurvivalState
import com.lityum.ai.ai.ContextCompactor
import com.lityum.ai.ai.LlmMessage
import com.lityum.ai.ai.LlmRole
import com.lityum.ai.data.AgentTaskItem
import com.lityum.ai.data.AgentTaskStatus
import com.lityum.ai.data.ChatAttachment
import com.lityum.ai.data.ChatMessage
import com.lityum.ai.data.MessageRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextCompactorTest {

    @Test
    fun compactHistoryPreservesSurvivalStateAndKeepsRecentMessages() {
        val msgs = (1..8).map { i ->
            ChatMessage(
                id = "m$i",
                role = if (i % 2 == 1) MessageRole.USER else MessageRole.ASSISTANT,
                text = when (i) {
                    1 -> "Hilt kullanma ve her dosya max 350 satır olmalı."
                    else -> "Mesaj içeriği #$i " + "veri ".repeat(120)
                },
                attachments = if (i == 1) {
                    listOf(ChatAttachment("/tmp/spec.md", "text/markdown", displayName = "spec.md", isPinned = true))
                } else emptyList()
            )
        }
        val survival = CompactionSurvivalState(
            activePlan = "PLAN: Refactor auth module safely",
            tasks = listOf(AgentTaskItem("t1", "Write unit tests", AgentTaskStatus.IN_PROGRESS, "50%")),
            workspacePaths = listOf("app/Main.kt", "app/Auth.kt")
        )

        val result = ContextCompactor.compactHistory(
            messages = msgs,
            survivalState = survival,
            keepRecentMessages = 4
        )!!

        assertEquals("m4", result.compactedUpToMessageId)
        assertEquals(4, result.compactedMessageCount)
        assertTrue(result.beforeTokens > result.afterTokens)
        assertTrue(result.anchorSummary.contains("[SURVIVAL STATE]"))
        assertTrue(result.anchorSummary.contains("Refactor auth module safely"))
        assertTrue(result.anchorSummary.contains("[IN_PROGRESS] t1: Write unit tests"))
        assertTrue(result.anchorSummary.contains("app/Main.kt"))
        assertTrue(result.anchorSummary.contains("spec.md"))
        assertTrue(result.anchorSummary.contains("Hilt kullanma"))
    }

    @Test
    fun estimateBreakdownFlagsShouldCompactAbove80Percent() {
        val bigText = "a".repeat(20_000) // ~5000 tokens
        val breakdown = ContextCompactor.estimateBreakdown(
            staticSystemPrefix = "sys",
            dynamicContextSuffix = "ctx",
            tools = emptyList(),
            llmMessages = listOf(LlmMessage(LlmRole.USER, bigText)),
            budgetTokens = 6_000
        )
        assertTrue(breakdown.usageRatio >= 0.80f)
        assertTrue(breakdown.shouldCompact)
    }

    @Test
    fun compactInLoopMessagesNeverSplitsMidToolBatch() {
        val msgs = listOf(
            LlmMessage(LlmRole.USER, "Goal"),
            LlmMessage(LlmRole.ASSISTANT, "Calling tool 1"),
            LlmMessage(LlmRole.TOOL, "Result 1 ".repeat(30), toolCallId = "1", toolName = "web_search"),
            LlmMessage(LlmRole.TOOL, "Result 2 ".repeat(30), toolCallId = "2", toolName = "doc_search"),
            LlmMessage(LlmRole.ASSISTANT, "Step 2"),
            LlmMessage(LlmRole.TOOL, "Latest result", toolCallId = "3", toolName = "workspace_tool")
        )
        val compacted = ContextCompactor.compactInLoopMessages(
            messages = msgs,
            survivalState = CompactionSurvivalState(activePlan = "Keep plan"),
            keepRecentMessages = 3
        )
        assertNotNull(compacted.firstOrNull())
        assertTrue(compacted.first().text.startsWith(ContextCompactor.ANCHOR_HEADER))
        assertTrue(compacted.first().text.contains("Keep plan"))
        // Should not start the kept slice with a dangling TOOL message
        assertTrue(compacted[1].role != LlmRole.TOOL)
    }
}
