package com.lityum.ai.tools.mcp

import com.lityum.ai.tools.LityumTool
import com.lityum.ai.tools.ToolExecutionResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Locale
import java.util.UUID

class McpTool(
    private val repository: McpRepository,
    private val client: McpHttpClient,
    private val requestApproval: suspend (McpApprovalRequest) -> Boolean
) : LityumTool {

    private val json = Json { ignoreUnknownKeys = true }

    override val name: String = "mcp_tool"
    override val oneLineSummary: String =
        "List, inspect schema, or call tools on user-configured remote Streamable HTTP MCP servers."

    override val detailedGuide: String = """Tool: mcp_tool
2-layer lazy bridge to user-configured remote MCP servers.
Usage discipline:
1. Check [Runtime Context] for active MCP servers and cached tool names.
2. Before calling an unfamiliar MCP tool, call action="inspect" to read its exact JSON input schema.
3. Call action="call" with server, tool_name, and arguments (JSON object). Servers with ALWAYS_ASK policy will prompt the user for explicit approval.

Parameters (JSON):
- action (required): "list_tools" | "inspect" | "call"
- server (string): Server ID or display name (optional for list_tools, required for inspect/call).
- tool_name (string): Exact MCP tool name (required for inspect/call).
- arguments (object, optional for call): JSON object matching the tool's inputSchema."""

    override suspend fun execute(argumentsJson: String): ToolExecutionResult {
        val obj = runCatching { json.parseToJsonElement(argumentsJson).jsonObject }.getOrNull()
            ?: return error("Geçersiz JSON parametreleri.")

        val action = obj.str("action")?.lowercase(Locale.ROOT).orEmpty()
        if (action.isEmpty()) {
            return error("action parametresi gerekli (list_tools, inspect, call).")
        }

        return when (action) {
            "list_tools" -> handleListTools(obj.str("server"))
            "inspect" -> handleInspect(obj.str("server"), obj.str("tool_name"))
            "call" -> handleCall(obj)
            else -> error("Bilinmeyen action: '$action'. Kullanılabilir: list_tools, inspect, call.")
        }
    }

    private suspend fun handleListTools(serverQuery: String?): ToolExecutionResult {
        val targets = if (!serverQuery.isNullOrBlank()) {
            val found = repository.find(serverQuery)
                ?: return error("'$serverQuery' adında bir MCP sunucusu bulunamadı.")
            if (!found.enabled) return error("'${found.name}' MCP sunucusu şu an kapalı.")
            listOf(found)
        } else {
            repository.enabledServers()
        }

        if (targets.isEmpty()) {
            return ok("Etkin MCP sunucusu yok. Kullanıcı sol menüdeki MCP sekmesinden sunucu ekleyebilir.")
        }

        val sb = StringBuilder()
        targets.forEach { server ->
            val tools = if (server.cachedTools.isNotEmpty()) {
                server.cachedTools
            } else {
                client.discoverTools(server).getOrElse { err ->
                    sb.appendLine("${server.name} (${server.id}): Bağlantı hatası -> ${err.message}")
                    return@forEach
                }
            }
            sb.appendLine("MCP Sunucusu: ${server.name} (id=${server.id}, ${tools.size} araç)")
            tools.forEach { t ->
                val desc = t.description.take(120).ifBlank { "Açıklama yok" }
                sb.appendLine("  - ${t.name}: $desc")
            }
        }
        return ok(sb.toString().trimEnd())
    }

    private suspend fun handleInspect(serverQuery: String?, toolName: String?): ToolExecutionResult {
        if (serverQuery.isNullOrBlank() || toolName.isNullOrBlank()) {
            return error("inspect için server ve tool_name parametreleri zorunludur.")
        }
        val server = repository.find(serverQuery)
            ?: return error("'$serverQuery' adında bir MCP sunucusu bulunamadı.")
        if (!server.enabled) return error("'${server.name}' MCP sunucusu kapalı.")

        var tool = server.cachedTools.firstOrNull { it.name.equals(toolName, ignoreCase = true) }
        if (tool == null) {
            val refreshed = client.discoverTools(server).getOrElse {
                return error("Araç listesi alınamadı: ${it.message}")
            }
            tool = refreshed.firstOrNull { it.name.equals(toolName, ignoreCase = true) }
        }
        if (tool == null) {
            return error("'${server.name}' sunucusunda '$toolName' aracı bulunamadı.")
        }

        val detail = buildString {
            appendLine("MCP Aracı: ${tool.name} (Sunucu: ${server.name})")
            if (tool.description.isNotBlank()) appendLine("Açıklama: ${tool.description}")
            appendLine("Input Schema:")
            append(tool.inputSchemaJson.take(3000))
        }
        return ok(detail)
    }

    private suspend fun handleCall(obj: JsonObject): ToolExecutionResult {
        val serverQuery = obj.str("server")
        val toolName = obj.str("tool_name")
        if (serverQuery.isNullOrBlank() || toolName.isNullOrBlank()) {
            return error("call için server ve tool_name parametreleri zorunludur.")
        }
        val server = repository.find(serverQuery)
            ?: return error("'$serverQuery' adında bir MCP sunucusu bulunamadı.")
        if (!server.enabled) return error("'${server.name}' MCP sunucusu kapalı.")

        val argsObj = (obj["arguments"] as? JsonObject) ?: JsonObject(emptyMap())

        if (server.approvalPolicy == McpApprovalPolicy.ALWAYS_ASK) {
            val approved = requestApproval(
                McpApprovalRequest(
                    requestId = UUID.randomUUID().toString(),
                    serverId = server.id,
                    serverName = server.name,
                    toolName = toolName,
                    argumentsPreview = argsObj.toString().take(400)
                )
            )
            if (!approved) {
                return ok("Kullanıcı '${server.name} / $toolName' çağrısını reddetti. İşlemi yapmadan devam et.")
            }
        }

        return client.callTool(server, toolName, argsObj).fold(
            onSuccess = { output -> ok(output) },
            onFailure = { err -> error(err.message ?: "MCP çağrısı başarısız oldu.") }
        )
    }

    private fun JsonObject.str(key: String): String? =
        this[key]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

    private fun ok(text: String) = ToolExecutionResult("", name, text, isError = false)
    private fun error(text: String) = ToolExecutionResult("", name, "Hata: $text", isError = true)
}
