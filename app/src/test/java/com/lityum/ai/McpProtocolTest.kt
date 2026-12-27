package com.lityum.ai

import com.lityum.ai.tools.mcp.McpProtocolHelper
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class McpProtocolTest {

    @Test
    fun buildRequestsContainValidJsonRpcFields() {
        val initJson = McpProtocolHelper.buildInitializeRequest(id = 1)
        assertTrue(initJson.contains("\"jsonrpc\":\"2.0\""))
        assertTrue(initJson.contains("\"method\":\"initialize\""))

        val callJson = McpProtocolHelper.buildCallToolRequest(
            id = 5,
            toolName = "search_notes",
            arguments = JsonObject(mapOf("query" to JsonPrimitive("lityum")))
        )
        assertTrue(callJson.contains("\"method\":\"tools/call\""))
        assertTrue(callJson.contains("\"name\":\"search_notes\""))
        assertTrue(callJson.contains("\"query\":\"lityum\""))
    }

    @Test
    fun parseJsonRpcPayloadHandlesBothDirectJsonAndSse() {
        val direct = """{"jsonrpc":"2.0","id":2,"result":{"tools":[{"name":"ping","description":"Ping tool","inputSchema":{"type":"object"}}]}}"""
        val directObj = McpProtocolHelper.parseJsonRpcPayload(direct, "application/json", expectedId = 2).getOrThrow()
        val tools = McpProtocolHelper.extractTools(directObj).getOrThrow()
        assertEquals(1, tools.size)
        assertEquals("ping", tools.first().name)

        val sse = """
            event: message
            data: {"jsonrpc":"2.0","method":"notifications/progress","params":{"progress":50}}

            event: message
            data: {"jsonrpc":"2.0","id":3,"result":{"content":[{"type":"text","text":"Merhaba MCP"}],"isError":false}}
        """.trimIndent()
        val sseObj = McpProtocolHelper.parseJsonRpcPayload(sse, "text/event-stream", expectedId = 3).getOrThrow()
        val text = McpProtocolHelper.extractToolCallText(sseObj).getOrThrow()
        assertEquals("Merhaba MCP", text)
    }

    @Test
    fun validateServerUrlEnforcesLocalNetworkPolicy() {
        assertFalse(McpProtocolHelper.validateServerUrl("http://127.0.0.1:8080/mcp", allowLocalNetwork = false).allowed)
        assertFalse(McpProtocolHelper.validateServerUrl("http://192.168.1.10:3000/mcp", allowLocalNetwork = false).allowed)
        assertTrue(McpProtocolHelper.validateServerUrl("http://192.168.1.10:3000/mcp", allowLocalNetwork = true).allowed)
        assertFalse(McpProtocolHelper.validateServerUrl("file:///etc/passwd", allowLocalNetwork = true).allowed)
        assertTrue(McpProtocolHelper.validateServerUrl("https://mcp.example.com/v1", allowLocalNetwork = false).allowed)
    }
}
