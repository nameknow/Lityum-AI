package com.lityum.ai

import com.lityum.ai.ai.LlmMessage
import com.lityum.ai.ai.LlmRole
import com.lityum.ai.ai.ObservationMasker
import com.lityum.ai.tools.ToolInvocation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ObservationMaskerTest {

    @Test
    fun masksObservationsOlderThanTwoStepsAndKeepsRecentTwoFull() {
        val longRead = (1..184).joinToString("\n") { "line $it: val x = $it" }
        val longSearch = (1..12).joinToString("\n") { "$it. Result title $it\n   URL: https://example.com/$it" }
        val recentRead = (1..40).joinToString("\n") { "recent line $it: ok" }

        val messages = listOf(
            LlmMessage(LlmRole.USER, "Check the repo"),
            LlmMessage(LlmRole.TOOL, longRead, toolCallId = "c1", toolName = "workspace_tool"),
            LlmMessage(LlmRole.TOOL, longSearch, toolCallId = "c2", toolName = "web_search"),
            LlmMessage(LlmRole.TOOL, recentRead, toolCallId = "c3", toolName = "workspace_tool"),
            LlmMessage(LlmRole.TOOL, recentRead, toolCallId = "c4", toolName = "workspace_tool")
        )
        val stepMap = mapOf("c1" to 1, "c2" to 2, "c3" to 3, "c4" to 4)
        val callIndex = mapOf(
            "c1" to ToolInvocation("c1", "workspace_tool", """{"action":"read_lines","path":"App.kt"}"""),
            "c2" to ToolInvocation("c2", "web_search", """{"queries":["kotlin","compose"]}"""),
            "c3" to ToolInvocation("c3", "workspace_tool", """{"action":"read_lines","path":"Recent.kt"}"""),
            "c4" to ToolInvocation("c4", "workspace_tool", """{"action":"read_lines","path":"Latest.kt"}""")
        )

        val res = ObservationMasker.maskOlderObservations(
            messages = messages,
            currentStep = 4,
            keepRecentSteps = 2,
            toolStepMap = stepMap,
            toolCallIndex = callIndex
        )

        assertEquals(1, res.maskedCount)
        assertTrue(res.savedChars > 1000)
        assertTrue(res.messages[1].text.contains("workspace_tool: App.kt -> 184 satır okundu, #adım1"))
        // Step 2 (4-2=2), Step 3, and Step 4 must remain unmasked
        assertEquals(longSearch, res.messages[2].text)
        assertEquals(recentRead, res.messages[3].text)
        assertEquals(recentRead, res.messages[4].text)
    }

    @Test
    fun summarizesErrorsAndAlreadyShortOutputsSafely() {
        val longErr = "Hata: dosya bulunamadı\n" + "detay ".repeat(40)
        val shortOut = "ok: 3 lines"
        val messages = listOf(
            LlmMessage(LlmRole.TOOL, longErr, toolCallId = "e1", toolName = "workspace_tool"),
            LlmMessage(LlmRole.TOOL, shortOut, toolCallId = "s1", toolName = "workspace_tool")
        )
        val res = ObservationMasker.maskOlderObservations(
            messages = messages,
            currentStep = 5,
            keepRecentSteps = 2,
            toolStepMap = mapOf("e1" to 1, "s1" to 1),
            toolCallIndex = mapOf("e1" to ToolInvocation("e1", "workspace_tool", """{"action":"read_lines"}"""))
        )
        assertEquals(1, res.maskedCount)
        assertTrue(res.messages[0].text.contains("hata"))
        assertTrue(res.messages[0].text.contains("#adım1"))
        assertEquals(shortOut, res.messages[1].text)
        assertFalse(res.messages[0].text.contains("\n"))
    }

    @Test
    fun inPlaceMaskingNeverDoubleCountsSavedCharsAcrossMultiStepLoop() {
        val out1 = (1..80).joinToString("\n") { "step1 line $it: payload_alpha" }
        val out2 = (1..60).joinToString("\n") { "step2 line $it: payload_beta" }
        val llmMessages = mutableListOf(LlmMessage(LlmRole.USER, "start"))
        val stepMap = mutableMapOf<String, Int>()
        val callIndex = mutableMapOf<String, ToolInvocation>()
        var totalSavedChars = 0

        // Step 1 adds c1
        llmMessages.add(LlmMessage(LlmRole.TOOL, out1, toolCallId = "c1", toolName = "workspace_tool"))
        stepMap["c1"] = 1
        callIndex["c1"] = ToolInvocation("c1", "workspace_tool", """{"action":"read_lines","path":"A.kt"}""")

        // Step 2 adds c2
        llmMessages.add(LlmMessage(LlmRole.TOOL, out2, toolCallId = "c2", toolName = "workspace_tool"))
        stepMap["c2"] = 2
        callIndex["c2"] = ToolInvocation("c2", "workspace_tool", """{"action":"read_lines","path":"B.kt"}""")

        val expectedSaved1 = out1.length - ObservationMasker.summarizeObservation(
            "workspace_tool", """{"action":"read_lines","path":"A.kt"}""", out1, 1
        ).length
        val expectedSaved2 = out2.length - ObservationMasker.summarizeObservation(
            "workspace_tool", """{"action":"read_lines","path":"B.kt"}""", out2, 2
        ).length

        for (step in 3..7) {
            val masked = ObservationMasker.maskOlderObservationsInPlace(
                messages = llmMessages,
                currentStep = step,
                keepRecentSteps = ObservationMasker.DEFAULT_KEEP_RECENT_STEPS,
                toolStepMap = stepMap,
                toolCallIndex = callIndex
            )
            totalSavedChars += masked.savedChars
            when (step) {
                3 -> assertEquals(0, masked.savedChars)
                4 -> assertEquals(expectedSaved1, masked.savedChars)
                5 -> assertEquals(expectedSaved2, masked.savedChars)
                6, 7 -> assertEquals(0, masked.savedChars)
            }
        }
        assertEquals(expectedSaved1 + expectedSaved2, totalSavedChars)
    }
}
