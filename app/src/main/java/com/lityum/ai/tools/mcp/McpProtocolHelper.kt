package com.lityum.ai.tools.mcp

import com.lityum.ai.tools.web.UrlGuardResult
import com.lityum.ai.tools.web.WebUrlGuard
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.net.URI

object McpProtocolHelper {
    const val DEFAULT_PROTOCOL_VERSION = "2025-03-26"
    const val ACCEPT_HEADER = "application/json, text/event-stream"
    const val HEADER_PROTOCOL_VERSION = "MCP-Protocol-Version"
    const val HEADER_SESSION_ID = "Mcp-Session-Id"
    const val MAX_OUTPUT_CHARS = 8000

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun buildInitializeRequest(
        id: Int = 1,
        protocolVersion: String = DEFAULT_PROTOCOL_VERSION,
        clientName: String = "Lityum",
        clientVersion: String = "1.0.0"
    ): String = buildJsonObject {
        put("jsonrpc", "2.0")
        put("id", id)
        put("method", "initialize")
        putJsonObject("params") {
            put("protocolVersion", protocolVersion)
            putJsonObject("capabilities") {}
            putJsonObject("clientInfo") {
                put("name", clientName)
                put("version", clientVersion)
            }
        }
    }.toString()

    fun buildInitializedNotification(): String = buildJsonObject {
        put("jsonrpc", "2.0")
        put("method", "notifications/initialized")
    }.toString()

    fun buildListToolsRequest(id: Int = 2, cursor: String? = null): String = buildJsonObject {
        put("jsonrpc", "2.0")
        put("id", id)
        put("method", "tools/list")
        if (!cursor.isNullOrBlank()) {
            putJsonObject("params") {
                put("cursor", cursor)
            }
        }
    }.toString()

    fun buildCallToolRequest(
        id: Int = 3,
        toolName: String,
        arguments: JsonObject = JsonObject(emptyMap())
    ): String = buildJsonObject {
        put("jsonrpc", "2.0")
        put("id", id)
        put("method", "tools/call")
        putJsonObject("params") {
            put("name", toolName)
            put("arguments", arguments)
        }
    }.toString()

    fun validateServerUrl(
        rawUrl: String,
        allowLocalNetwork: Boolean,
        resolveDns: Boolean = false
    ): UrlGuardResult {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            return UrlGuardResult(allowed = false, reason = "URL boş olamaz.")
        }
        if (!allowLocalNetwork) {
            return WebUrlGuard.validate(trimmed, resolveDns = resolveDns)
        }
        val uri = runCatching { URI(trimmed) }.getOrNull()
            ?: return UrlGuardResult(allowed = false, reason = "Geçersiz URL formatı.")
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") {
            return UrlGuardResult(
                allowed = false,
                reason = "Yalnızca http veya https protokolüne izin verilir."
            )
        }
        if (uri.host.isNullOrBlank()) {
            return UrlGuardResult(allowed = false, reason = "Geçerli bir sunucu adresi gerekli.")
        }
        return UrlGuardResult(allowed = true, reason = null)
    }

    fun parseJsonRpcPayload(
        rawBody: String,
        contentType: String? = null,
        expectedId: Int? = null
    ): Result<JsonObject> {
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalStateException("MCP sunucusu boş yanıt döndürdü."))
        }
        val looksLikeSse = contentType?.contains("text/event-stream", ignoreCase = true) == true ||
            trimmed.startsWith("data:") ||
            trimmed.startsWith("event:") ||
            trimmed.startsWith("id:") ||
            trimmed.startsWith(":")

        return if (looksLikeSse) {
            val extracted = extractSseJsonRpc(trimmed, expectedId)
                ?: return Result.failure(IllegalStateException("SSE yanıtında geçerli JSON-RPC mesajı bulunamadı."))
            Result.success(extracted)
        } else {
            runCatching {
                json.parseToJsonElement(trimmed).jsonObject
            }.recoverCatching { parseErr ->
                extractSseJsonRpc(trimmed, expectedId) ?: throw parseErr
            }
        }
    }

    fun extractSseJsonRpc(ssePayload: String, expectedId: Int? = null): JsonObject? {
        val candidates = mutableListOf<JsonObject>()
        val dataLines = mutableListOf<String>()

        fun flushEvent() {
            if (dataLines.isEmpty()) return
            val joined = dataLines.joinToString("\n").trim()
            dataLines.clear()
            if (joined.isEmpty() || joined == "[DONE]") return
            runCatching { json.parseToJsonElement(joined).jsonObject }
                .getOrNull()
                ?.let { candidates.add(it) }
        }

        ssePayload.lineSequence().forEach { line ->
            when {
                line.isBlank() -> flushEvent()
                line.startsWith(":") -> Unit
                line.startsWith("data:") -> dataLines.add(line.removePrefix("data:").trimStart())
            }
        }
        flushEvent()

        if (expectedId != null) {
            candidates.lastOrNull { obj ->
                val idElem = obj["id"] as? JsonPrimitive
                idElem?.intOrNull == expectedId || idElem?.contentOrNull == expectedId.toString()
            }?.let { return it }
        }
        return candidates.lastOrNull { it.containsKey("result") || it.containsKey("error") }
            ?: candidates.lastOrNull()
    }

    fun extractNegotiatedProtocolVersion(response: JsonObject): String? =
        response["result"]?.jsonObject?.get("protocolVersion")?.jsonPrimitive?.contentOrNull

    fun extractNextCursor(response: JsonObject): String? =
        response["result"]?.jsonObject?.get("nextCursor")?.jsonPrimitive?.contentOrNull

    fun extractTools(response: JsonObject): Result<List<McpToolInfo>> {
        formatJsonRpcError(response)?.let { return Result.failure(IllegalStateException(it)) }
        val resultObj = response["result"]?.jsonObject
            ?: return Result.failure(IllegalStateException("tools/list yanıtında result alanı yok."))
        val toolsArray = resultObj["tools"]?.jsonArray ?: return Result.success(emptyList())
        val tools = toolsArray.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val name = obj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (name.isEmpty()) return@mapNotNull null
            val desc = obj["description"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val schema = obj["inputSchema"]?.toString() ?: "{}"
            McpToolInfo(name = name, description = desc, inputSchemaJson = schema)
        }
        return Result.success(tools)
    }

    fun extractToolCallText(
        response: JsonObject,
        maxChars: Int = MAX_OUTPUT_CHARS
    ): Result<String> {
        formatJsonRpcError(response)?.let { return Result.failure(IllegalStateException(it)) }
        val resultObj = response["result"]?.jsonObject
            ?: return Result.failure(IllegalStateException("tools/call yanıtında result alanı yok."))
        val isError = resultObj["isError"]?.jsonPrimitive?.booleanOrNull == true

        val textParts = resultObj["content"]?.jsonArray?.mapNotNull { elem ->
            val item = elem as? JsonObject ?: return@mapNotNull null
            val type = item["type"]?.jsonPrimitive?.contentOrNull
            if (type == "text") item["text"]?.jsonPrimitive?.contentOrNull else null
        }.orEmpty()

        val rawText = if (textParts.isNotEmpty()) {
            textParts.joinToString("\n\n")
        } else {
            resultObj.toString()
        }
        val capped = truncate(rawText, maxChars)
        return if (isError) {
            Result.failure(IllegalStateException("MCP araç hatası: $capped"))
        } else {
            Result.success(capped)
        }
    }

    fun formatJsonRpcError(response: JsonObject): String? {
        val err = response["error"] as? JsonObject ?: return null
        val code = err["code"]?.jsonPrimitive?.contentOrNull ?: "?"
        val message = err["message"]?.jsonPrimitive?.contentOrNull ?: "Bilinmeyen JSON-RPC hatası"
        return "JSON-RPC hatası ($code): $message"
    }

    fun formatCompactPromptIndex(servers: List<McpServerConfig>): String {
        val active = servers.filter { it.enabled }
        if (active.isEmpty()) return ""
        return buildString {
            active.forEach { server ->
                val toolNames = server.cachedTools.take(12).joinToString(", ") { it.name }
                val suffix = if (toolNames.isNotEmpty()) toolNames else "(henüz keşfedilmedi — list_tools çağır)"
                appendLine("- ${server.name} [id=${server.id}]: $suffix")
            }
        }.trimEnd()
    }

    private fun truncate(text: String, maxChars: Int): String =
        if (text.length <= maxChars) text else text.take(maxChars) + "\n...[kesildi, toplam ${text.length} karakter]"
}
