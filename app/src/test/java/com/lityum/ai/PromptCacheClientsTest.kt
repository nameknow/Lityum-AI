package com.lityum.ai

import com.lityum.ai.ai.AgentHistoryBuilder
import com.lityum.ai.ai.AgentLoopExecutor
import com.lityum.ai.ai.AgentTaskStateStore
import com.lityum.ai.ai.AnthropicClient
import com.lityum.ai.ai.CallLoopGuard
import com.lityum.ai.ai.GeminiClient
import com.lityum.ai.ai.JsonSafe
import com.lityum.ai.ai.LlmImage
import com.lityum.ai.ai.LlmMessage
import com.lityum.ai.ai.LlmRequest
import com.lityum.ai.ai.LlmRole
import com.lityum.ai.ai.PromptCacheBuilder
import com.lityum.ai.ai.arr
import com.lityum.ai.ai.asObj
import com.lityum.ai.ai.obj
import com.lityum.ai.ai.str
import com.lityum.ai.data.AgentPhase
import com.lityum.ai.data.ChatAttachment
import com.lityum.ai.data.ChatMessage
import com.lityum.ai.data.InMemoryDocIndexStore
import com.lityum.ai.data.MessageRole
import com.lityum.ai.data.ProviderId
import com.lityum.ai.data.VerifyReport
import com.lityum.ai.tools.ToolInvocation
import com.lityum.ai.tools.agent.TaskUpdateTool
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PromptCacheClientsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun anthropicPlacesEphemeralBreakpointOnPenultimateUserMessage() {
        val client = AnthropicClient(OkHttpClient())
        val req = LlmRequest(
            provider = ProviderId.ANTHROPIC,
            apiKey = "k",
            modelId = "claude-sonnet-5-6",
            staticSystemPrefix = "STATIC_SYS",
            dynamicContextSuffix = "DYN_CTX",
            messages = listOf(
                LlmMessage(LlmRole.USER, "Turn 1"),
                LlmMessage(LlmRole.ASSISTANT, "Reply 1"),
                LlmMessage(LlmRole.USER, "Turn 2"),
                LlmMessage(LlmRole.ASSISTANT, "Reply 2"),
                LlmMessage(LlmRole.USER, "Turn 3")
            ),
            tools = emptyList()
        )
        val root = JsonSafe.parseObjectOrNull(client.buildPayload(req, includeThinking = false))!!
        val msgs = root.arr("messages")!!
        val turn1Cache = msgs[0].asObj()?.arr("content")?.lastOrNull().asObj()?.obj("cache_control")
        val turn2Cache = msgs[2].asObj()?.arr("content")?.lastOrNull().asObj()?.obj("cache_control")
        val turn3Cache = msgs[4].asObj()?.arr("content")?.lastOrNull().asObj()?.obj("cache_control")

        assertNull(turn1Cache)
        assertNotNull(turn2Cache)
        assertEquals("ephemeral", turn2Cache?.str("type"))
        assertNull(turn3Cache)
    }

    @Test
    fun anthropicNeverEmitsConsecutiveUserMessagesAfterRequestVerify() = runBlocking {
        val store = AgentTaskStateStore(tempFolder.newFolder("agent_verify"))
        val taskTool = TaskUpdateTool(store) { "convo_1" }
        val executor = AgentLoopExecutor(mapOf(taskTool.name to taskTool), CallLoopGuard()) { false }

        val call = ToolInvocation("call_verify_1", "task_update", """{"action":"request_verify"}""")
        val llmMessages = mutableListOf(
            LlmMessage(LlmRole.USER, "Değişiklikleri doğrula"),
            LlmMessage(LlmRole.ASSISTANT, "", toolCalls = listOf(call))
        )
        val outcome = executor.executeCalls(
            step = 1,
            calls = listOf(call),
            phase = AgentPhase.EXECUTE,
            agentModeEnabled = true,
            webSearchEnabled = false,
            llmMessages = llmMessages,
            toolTraces = mutableListOf(),
            collectedSources = LinkedHashMap(),
            attachments = mutableListOf(),
            toolStepMap = mutableMapOf(),
            toolCallIndex = mutableMapOf(),
            failedCallKeys = mutableSetOf(),
            conversationId = "convo_1",
            workspaceId = "default"
        ) {}
        assertTrue(outcome.verifyRequested)

        val report = VerifyReport(ok = true, checkedFiles = 2, summary = "2 dosya kontrol edildi — hata yok.")
        AgentLoopExecutor.appendVerifyReportToLastToolMessage(llmMessages, report)

        val client = AnthropicClient(OkHttpClient())
        val req = LlmRequest(
            provider = ProviderId.ANTHROPIC,
            apiKey = "k",
            modelId = "claude-sonnet-5-6",
            staticSystemPrefix = "STATIC",
            dynamicContextSuffix = "",
            messages = llmMessages,
            tools = emptyList()
        )
        val root = JsonSafe.parseObjectOrNull(client.buildPayload(req, includeThinking = false))!!
        val wireMessages = root.arr("messages")!!
        val roles = wireMessages.mapNotNull { it.asObj()?.str("role") }
        assertEquals(listOf("user", "assistant", "user"), roles)
        for (i in 1 until roles.size) {
            assertFalse("Ardışık aynı rol olmamalı: $roles", roles[i] == roles[i - 1])
        }
        val toolResultText = wireMessages.last().asObj()?.arr("content")?.firstOrNull().asObj()?.str("content").orEmpty()
        assertTrue(toolResultText.contains("[VERIFY PASS]"))
        assertTrue(toolResultText.contains("2 dosya kontrol edildi"))
    }

    @Test
    fun geminiKeepsSystemInstructionStrictlyStaticAndMovesDynamicSuffixToLastUserMessage() {
        val client = GeminiClient(OkHttpClient())
        val req = LlmRequest(
            provider = ProviderId.GEMINI,
            apiKey = "k",
            modelId = "gemini-4-neon",
            staticSystemPrefix = "STATIC_ONLY_PREFIX",
            dynamicContextSuffix = "DYNAMIC_DATE_AND_MEMORY",
            messages = listOf(
                LlmMessage(LlmRole.USER, "First question"),
                LlmMessage(LlmRole.ASSISTANT, "First answer"),
                LlmMessage(LlmRole.USER, "Latest question")
            ),
            tools = emptyList()
        )
        val root = JsonSafe.parseObjectOrNull(client.buildPayload(req, includeThinkingConfig = false))!!
        val sysParts = root.obj("systemInstruction")?.arr("parts")!!
        assertEquals(1, sysParts.size)
        assertEquals("STATIC_ONLY_PREFIX", sysParts[0].asObj()?.str("text"))

        val contents = root.arr("contents")!!
        val firstUserText = contents[0].asObj()?.arr("parts")?.firstOrNull().asObj()?.str("text").orEmpty()
        val lastUserText = contents[2].asObj()?.arr("parts")?.firstOrNull().asObj()?.str("text").orEmpty()
        assertFalse(firstUserText.contains("DYNAMIC_DATE_AND_MEMORY"))
        assertTrue(lastUserText.contains("Latest question"))
        assertTrue(lastUserText.contains("DYNAMIC_DATE_AND_MEMORY"))
    }

    @Test
    fun historyBuilderPrunesOldUnpinnedImagesAndIndexesLargeDocuments() {
        val docStore = InMemoryDocIndexStore()
        val bigDoc = "Line content about caching. ".repeat(160)
        val history = listOf(
            ChatMessage(
                id = "u1",
                role = MessageRole.USER,
                text = "Old turn",
                attachments = listOf(
                    ChatAttachment("/tmp/old_unpinned.jpg", "image/jpeg", displayName = "old.jpg", isPinned = false),
                    ChatAttachment("/tmp/old_pinned.jpg", "image/jpeg", displayName = "pin.jpg", isPinned = true),
                    ChatAttachment("/tmp/big.txt", "text/plain", displayName = "big.txt", extractedText = bigDoc)
                )
            ),
            ChatMessage(id = "a1", role = MessageRole.ASSISTANT, text = "ok1"),
            ChatMessage(
                id = "u2",
                role = MessageRole.USER,
                text = "Second last",
                attachments = listOf(ChatAttachment("/tmp/recent1.jpg", "image/jpeg", displayName = "r1.jpg"))
            ),
            ChatMessage(id = "a2", role = MessageRole.ASSISTANT, text = "ok2"),
            ChatMessage(
                id = "u3",
                role = MessageRole.USER,
                text = "Latest",
                attachments = listOf(ChatAttachment("/tmp/recent2.jpg", "image/jpeg", displayName = "r2.jpg"))
            )
        )
        val converted = AgentHistoryBuilder.convertHistory(
            history = history,
            docIndexStore = docStore,
            imageEncoder = { path, mime -> LlmImage("b64:$path", mime) }
        )
        val u1 = converted[0]
        assertEquals(1, u1.images.size)
        assertEquals("b64:/tmp/old_pinned.jpg", u1.images[0].base64)
        assertTrue(u1.text.contains("old.jpg"))
        assertTrue(u1.text.contains("doc_search"))
        assertTrue(u1.text.length < bigDoc.length / 2)
        assertEquals(1, converted[2].images.size)
        assertEquals(1, converted[4].images.size)
    }

    @Test
    fun compactToolSpecsOrderIsDeterministicAcrossRepeatedCalls() {
        val a = PromptCacheBuilder.buildCompactToolSpecs(
            webSearchEnabled = true, imageApiReady = true, mcpEnabled = true, modulesEnabled = true,
            agentModeEnabled = true, agentPhase = com.lityum.ai.data.AgentPhase.EXECUTE,
            workspaceAvailable = true, docsIndexed = true
        ).map { it.name }
        val b = PromptCacheBuilder.buildCompactToolSpecs(
            webSearchEnabled = true, imageApiReady = true, mcpEnabled = true, modulesEnabled = true,
            agentModeEnabled = true, agentPhase = com.lityum.ai.data.AgentPhase.EXECUTE,
            workspaceAvailable = true, docsIndexed = true
        ).map { it.name }
        assertEquals(a, b)
    }
}
