package com.lityum.ai

import com.lityum.ai.ai.AgentLoopExecutor
import com.lityum.ai.ai.PromptCacheBuilder
import com.lityum.ai.data.AgentPhase
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentPhaseIsolationTest {

    @Test
    fun planPhaseExcludesMutatingToolsFromDeclaredSchema() {
        val planTools = PromptCacheBuilder.buildCompactToolSpecs(
            webSearchEnabled = true,
            imageApiReady = true,
            mcpEnabled = true,
            modulesEnabled = true,
            agentModeEnabled = true,
            agentPhase = AgentPhase.PLAN,
            workspaceAvailable = true,
            docsIndexed = true
        )
        val planNames = planTools.map { it.name }.toSet()
        assertFalse("mcp_tool" in planNames)
        assertFalse("manage_skills" in planNames)
        assertFalse("generate_image" in planNames)
        assertTrue("workspace_tool" in planNames)
        assertTrue("research_batch" in planNames)

        val wsSchema = planTools.first { it.name == "workspace_tool" }.parametersSchemaJson
        assertFalse(wsSchema.contains("\"patch\""))
        assertFalse(wsSchema.contains("\"content\""))

        val execNames = PromptCacheBuilder.buildCompactToolSpecs(
            webSearchEnabled = true,
            imageApiReady = true,
            mcpEnabled = true,
            modulesEnabled = true,
            agentModeEnabled = true,
            agentPhase = AgentPhase.EXECUTE,
            workspaceAvailable = true,
            docsIndexed = true
        ).map { it.name }.toSet()
        assertTrue("mcp_tool" in execNames)
        assertTrue("generate_image" in execNames)
    }

    @Test
    fun executorBlocksMutatingCallsDuringPlanPhaseAndAllowsReadOnly() {
        assertNotNull(AgentLoopExecutor.checkPhaseIsolation(AgentPhase.PLAN, true, "mcp_tool", """{"action":"call"}"""))
        assertNotNull(AgentLoopExecutor.checkPhaseIsolation(AgentPhase.PLAN, true, "workspace_tool", """{"action":"write_file","path":"a.js"}"""))
        assertNotNull(AgentLoopExecutor.checkPhaseIsolation(AgentPhase.PLAN, true, "workspace_tool", """{"action":"patch_file","path":"a.js"}"""))
        assertNotNull(AgentLoopExecutor.checkPhaseIsolation(AgentPhase.PLAN, true, "memory_tool", """{"action":"save"}"""))

        assertNull(AgentLoopExecutor.checkPhaseIsolation(AgentPhase.PLAN, true, "workspace_tool", """{"action":"read_lines","path":"a.js"}"""))
        assertNull(AgentLoopExecutor.checkPhaseIsolation(AgentPhase.PLAN, true, "workspace_tool", """{"action":"symbol_map"}"""))
        assertNull(AgentLoopExecutor.checkPhaseIsolation(AgentPhase.PLAN, true, "research_batch", """{"web_queries":["test"]}"""))
        assertNull(AgentLoopExecutor.checkPhaseIsolation(AgentPhase.EXECUTE, true, "workspace_tool", """{"action":"patch_file","path":"a.js"}"""))
    }
}
