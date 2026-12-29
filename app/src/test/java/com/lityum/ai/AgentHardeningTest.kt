package com.lityum.ai

import com.lityum.ai.ai.AgentLoopExecutor
import com.lityum.ai.ai.AgentSessionSnapshot
import com.lityum.ai.ai.AgentTaskStateStore
import com.lityum.ai.ai.CallLoopGuard
import com.lityum.ai.ai.LlmMessage
import com.lityum.ai.ai.resolveNextAgentPhase
import com.lityum.ai.components.ArtifactHtmlBuilder
import com.lityum.ai.data.AgentPhase
import com.lityum.ai.data.AgentTaskItem
import com.lityum.ai.data.AgentTaskStatus
import com.lityum.ai.data.VerifyReport
import com.lityum.ai.data.WorkspaceManager
import com.lityum.ai.data.WorkspaceVerifier
import com.lityum.ai.tools.ToolInvocation
import com.lityum.ai.tools.agent.TaskUpdateTool
import com.lityum.ai.tools.workspace.WorkspaceTool
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AgentHardeningTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun executionContextPinsConversationAndWorkspaceWhenActiveChatSwitches() = runBlocking {
        val store = AgentTaskStateStore(tempFolder.newFolder("agent_ctx"))
        val wsManager = WorkspaceManager(tempFolder.newFolder("ws_ctx"))
        val wsA = wsManager.createWorkspace("Workspace A")
        val wsB = wsManager.createWorkspace("Workspace B")
        val verifier = WorkspaceVerifier(wsManager)

        var activeConvo = "convo_B"
        var activeWs = wsB.id

        val taskTool = TaskUpdateTool(store) { activeConvo }
        val workspaceTool = WorkspaceTool(wsManager, verifier) { activeWs }
        val executor = AgentLoopExecutor(
            tools = mapOf(taskTool.name to taskTool, workspaceTool.name to workspaceTool),
            loopGuard = CallLoopGuard(),
            requestLoopApproval = { false }
        )

        val calls = listOf(
            ToolInvocation("c1", "task_update", """{"action":"update","id":"t1","title":"Build A","status":"IN_PROGRESS"}"""),
            ToolInvocation("c2", "workspace_tool", """{"action":"write_file","path":"hello.kt","content":"val x = 1"}""")
        )
        executor.executeCalls(
            step = 1,
            calls = calls,
            phase = AgentPhase.EXECUTE,
            agentModeEnabled = true,
            webSearchEnabled = false,
            llmMessages = mutableListOf<LlmMessage>(),
            toolTraces = mutableListOf(),
            collectedSources = LinkedHashMap(),
            attachments = mutableListOf(),
            toolStepMap = mutableMapOf(),
            toolCallIndex = mutableMapOf(),
            failedCallKeys = mutableSetOf(),
            conversationId = "convo_A",
            workspaceId = wsA.id
        ) {}

        // Convo A and Workspace A received the writes; active Convo B and Workspace B stayed untouched
        assertEquals(1, store.get("convo_A").tasks.size)
        assertEquals("t1", store.get("convo_A").tasks.first().id)
        assertTrue(store.get("convo_B").tasks.isEmpty())
        assertTrue(wsManager.readFile(wsA.id, "hello.kt").isSuccess)
        assertFalse(wsManager.hasFiles(wsB.id))

        // Outside AgentExecutionContext, tools fall back to active convo/workspace
        val fallbackRes = workspaceTool.execute("""{"action":"write_file","path":"b.kt","content":"val b = 2"}""")
        assertFalse(fallbackRes.isError)
        assertTrue(wsManager.readFile(wsB.id, "b.kt").isSuccess)
    }

    @Test
    fun resolveNextAgentPhasePreservesExecuteUntilCompletedOrReset() {
        val unfinishedExecute = AgentSessionSnapshot(
            conversationId = "c1",
            phase = AgentPhase.EXECUTE,
            tasks = listOf(AgentTaskItem("t1", "Step 1", AgentTaskStatus.IN_PROGRESS))
        )
        assertEquals(AgentPhase.EXECUTE, resolveNextAgentPhase(true, unfinishedExecute))

        val failedVerify = AgentSessionSnapshot(
            conversationId = "c1",
            phase = AgentPhase.VERIFY,
            tasks = listOf(AgentTaskItem("t1", "Step 1", AgentTaskStatus.DONE)),
            lastVerifyReport = VerifyReport(ok = false, checkedFiles = 1, summary = "1 hata")
        )
        assertEquals(AgentPhase.EXECUTE, resolveNextAgentPhase(true, failedVerify))

        val completedVerify = failedVerify.copy(lastVerifyReport = VerifyReport(ok = true, checkedFiles = 1, summary = "ok"))
        assertEquals(AgentPhase.PLAN, resolveNextAgentPhase(true, completedVerify))

        val freshPlan = AgentSessionSnapshot(conversationId = "c1", phase = AgentPhase.PLAN)
        assertEquals(AgentPhase.PLAN, resolveNextAgentPhase(true, freshPlan))
        assertEquals(AgentPhase.IDLE, resolveNextAgentPhase(false, unfinishedExecute))
        assertEquals(AgentPhase.PLAN, resolveNextAgentPhase(true, unfinishedExecute, phaseOverride = AgentPhase.PLAN))
    }

    @Test
    fun artifactHtmlBuilderEscapesScriptMermaidAndInjectsStrictCsp() {
        val jsHtml = ArtifactHtmlBuilder.buildSandboxedHtml(
            "js",
            "console.log('</script><img src=x></SCRIPT>')",
            isLight = false
        )
        assertTrue(jsHtml.contains(ArtifactHtmlBuilder.SANDBOX_CSP_META))
        assertTrue(jsHtml.contains("<\\/script><img src=x><\\/script>"))
        assertEquals(1, Regex("""</script>""", RegexOption.IGNORE_CASE).findAll(jsHtml).count())

        val mermaidHtml = ArtifactHtmlBuilder.buildSandboxedHtml(
            "mermaid",
            "graph TD\nA[<img onerror=alert(1)>] -->|x<y| B[Done]",
            isLight = true
        )
        assertTrue(mermaidHtml.contains(ArtifactHtmlBuilder.SANDBOX_CSP_META))
        assertTrue(mermaidHtml.contains("const esc=s=>"))
        assertTrue(mermaidHtml.contains("esc(e.lbl)"))
        assertTrue(mermaidHtml.contains("esc(nodes[id].slice(0,22))"))
        assertTrue(mermaidHtml.contains("esc(src.join"))

        val htmlWithHead = ArtifactHtmlBuilder.buildSandboxedHtml(
            "html",
            "<!doctype html><html><head><title>T</title></head><body>Hi</body></html>",
            isLight = false
        )
        assertTrue(htmlWithHead.contains("<head>${ArtifactHtmlBuilder.SANDBOX_CSP_META}<title>T</title></head>"))

        val htmlWithoutHead = ArtifactHtmlBuilder.buildSandboxedHtml("html", "<div>Bare</div>", isLight = false)
        assertTrue(htmlWithoutHead.startsWith("<head>${ArtifactHtmlBuilder.SANDBOX_CSP_META}</head>"))
    }
}
