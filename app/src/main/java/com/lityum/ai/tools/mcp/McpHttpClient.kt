package com.lityum.ai.tools.mcp

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class McpHttpClient(
    private val repository: McpRepository,
    private val okHttpClient: OkHttpClient
) {
    private val sessionIds = ConcurrentHashMap<String, String>()
    private val protocolVersions = ConcurrentHashMap<String, String>()
    private val requestId = AtomicInteger(1)

    suspend fun discoverTools(server: McpServerConfig): Result<List<McpToolInfo>> =
        withContext(Dispatchers.IO) {
            val urlCheck = McpProtocolHelper.validateServerUrl(
                rawUrl = server.url,
                allowLocalNetwork = server.allowLocalNetwork,
                resolveDns = true
            )
            if (!urlCheck.allowed) {
                return@withContext Result.failure(
                    IllegalArgumentException("Güvenlik engeli: ${urlCheck.reason ?: "Geçersiz URL"}")
                )
            }

            val initResult = initializeSession(server)
            if (initResult.isFailure) return@withContext Result.failure(initResult.exceptionOrNull()!!)

            val collected = mutableListOf<McpToolInfo>()
            var cursor: String? = null
            var pages = 0

            while (pages < MAX_TOOL_PAGES) {
                val id = requestId.getAndIncrement()
                val body = McpProtocolHelper.buildListToolsRequest(id = id, cursor = cursor)
                val responseJson = postJsonRpc(server, body, expectedId = id, allowRetryOn404 = true)
                    .getOrElse { return@withContext Result.failure(it) }
                val pageTools = McpProtocolHelper.extractTools(responseJson)
                    .getOrElse { return@withContext Result.failure(it) }
                collected.addAll(pageTools)

                val next = McpProtocolHelper.extractNextCursor(responseJson)
                if (next.isNullOrBlank()) break
                cursor = next
                pages++
            }

            repository.updateCachedTools(server.id, collected)
            Result.success(collected)
        }

    suspend fun callTool(
        server: McpServerConfig,
        toolName: String,
        argumentsObj: JsonObject
    ): Result<String> = withContext(Dispatchers.IO) {
        val urlCheck = McpProtocolHelper.validateServerUrl(
            rawUrl = server.url,
            allowLocalNetwork = server.allowLocalNetwork,
            resolveDns = true
        )
        if (!urlCheck.allowed) {
            return@withContext Result.failure(
                IllegalArgumentException("Güvenlik engeli: ${urlCheck.reason ?: "Geçersiz URL"}")
            )
        }

        if (!sessionIds.containsKey(server.id) && !protocolVersions.containsKey(server.id)) {
            val initResult = initializeSession(server)
            if (initResult.isFailure) return@withContext Result.failure(initResult.exceptionOrNull()!!)
        }

        val id = requestId.getAndIncrement()
        val body = McpProtocolHelper.buildCallToolRequest(
            id = id,
            toolName = toolName,
            arguments = argumentsObj
        )
        val responseJson = postJsonRpc(server, body, expectedId = id, allowRetryOn404 = true)
            .getOrElse { return@withContext Result.failure(it) }
        McpProtocolHelper.extractToolCallText(responseJson, McpProtocolHelper.MAX_OUTPUT_CHARS)
    }

    fun clearSession(serverId: String) {
        sessionIds.remove(serverId)
        protocolVersions.remove(serverId)
    }

    private fun initializeSession(server: McpServerConfig): Result<Unit> {
        clearSession(server.id)
        val initId = requestId.getAndIncrement()
        val initBody = McpProtocolHelper.buildInitializeRequest(id = initId)
        val initRequest = buildPostRequest(server, initBody, includeSession = false)

        return runCatching {
            okHttpClient.newCall(initRequest).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IllegalStateException("MCP initialize hatası (HTTP ${response.code}): ${rawBody.take(300)}")
                }
                response.header(McpProtocolHelper.HEADER_SESSION_ID)
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { sessionIds[server.id] = it }

                val jsonObj = McpProtocolHelper.parseJsonRpcPayload(
                    rawBody = rawBody,
                    contentType = response.header("Content-Type"),
                    expectedId = initId
                ).getOrThrow()

                McpProtocolHelper.formatJsonRpcError(jsonObj)?.let { throw IllegalStateException(it) }
                val negotiated = McpProtocolHelper.extractNegotiatedProtocolVersion(jsonObj)
                    ?: McpProtocolHelper.DEFAULT_PROTOCOL_VERSION
                protocolVersions[server.id] = negotiated
            }

            val notifRequest = buildPostRequest(
                server = server,
                bodyJson = McpProtocolHelper.buildInitializedNotification(),
                includeSession = true
            )
            runCatching {
                okHttpClient.newCall(notifRequest).execute().use { }
            }
        }
    }

    private fun postJsonRpc(
        server: McpServerConfig,
        bodyJson: String,
        expectedId: Int,
        allowRetryOn404: Boolean
    ): Result<JsonObject> {
        val request = buildPostRequest(server, bodyJson, includeSession = true)
        return runCatching {
            okHttpClient.newCall(request).execute().use { response ->
                val code = response.code
                val rawBody = response.body?.string().orEmpty()
                if (code == 404 && allowRetryOn404) {
                    clearSession(server.id)
                    initializeSession(server).getOrThrow()
                    return postJsonRpc(server, bodyJson, expectedId, allowRetryOn404 = false)
                }
                if (!response.isSuccessful) {
                    throw IllegalStateException("MCP HTTP hatası ($code): ${rawBody.take(300)}")
                }
                response.header(McpProtocolHelper.HEADER_SESSION_ID)
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { sessionIds[server.id] = it }

                McpProtocolHelper.parseJsonRpcPayload(
                    rawBody = rawBody,
                    contentType = response.header("Content-Type"),
                    expectedId = expectedId
                ).getOrThrow()
            }
        }
    }

    private fun buildPostRequest(
        server: McpServerConfig,
        bodyJson: String,
        includeSession: Boolean
    ): Request {
        val builder = Request.Builder()
            .url(server.url)
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
            .header("Content-Type", "application/json")
            .header("Accept", McpProtocolHelper.ACCEPT_HEADER)
            .header(
                McpProtocolHelper.HEADER_PROTOCOL_VERSION,
                protocolVersions[server.id] ?: McpProtocolHelper.DEFAULT_PROTOCOL_VERSION
            )

        if (includeSession) {
            sessionIds[server.id]?.let { sid ->
                builder.header(McpProtocolHelper.HEADER_SESSION_ID, sid)
            }
        }

        repository.readAuthToken(server.id)
            ?.takeIf { it.isNotBlank() }
            ?.let { token -> builder.header("Authorization", "Bearer $token") }

        return builder.build()
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private const val MAX_TOOL_PAGES = 5
    }
}
