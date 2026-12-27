package com.lityum.ai.tools.mcp

import android.content.Context
import com.lityum.ai.data.KeystoreVault
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

class McpRepository(
    private val filesDir: File,
    private val vault: KeystoreVault
) {
    constructor(context: Context, vault: KeystoreVault) : this(context.applicationContext.filesDir, vault)

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    private val storageFile = File(filesDir, STORAGE_FILE_NAME)
    private val lock = Any()
    private val _servers = MutableStateFlow(loadFromDisk())
    val servers: StateFlow<List<McpServerConfig>> = _servers.asStateFlow()

    fun list(): List<McpServerConfig> = _servers.value

    fun enabledServers(): List<McpServerConfig> = _servers.value.filter { it.enabled }

    fun find(idOrName: String): McpServerConfig? {
        val needle = idOrName.trim()
        if (needle.isEmpty()) return null
        return _servers.value.firstOrNull {
            it.id.equals(needle, ignoreCase = true) ||
                it.name.equals(needle, ignoreCase = true)
        }
    }

    fun upsert(
        config: McpServerConfig,
        newAuthToken: String? = null,
        clearAuthToken: Boolean = false
    ): McpServerConfig = synchronized(lock) {
        val tokenAlias = tokenAliasFor(config.id)
        val hasToken = when {
            clearAuthToken -> {
                vault.deleteSecret(tokenAlias)
                false
            }
            !newAuthToken.isNullOrBlank() -> {
                vault.saveSecret(tokenAlias, newAuthToken.trim())
                true
            }
            else -> vault.readSecret(tokenAlias) != null
        }

        val normalized = config.copy(
            name = config.name.trim(),
            url = config.url.trim(),
            hasAuthToken = hasToken
        )

        val current = _servers.value.toMutableList()
        val idx = current.indexOfFirst { it.id == normalized.id }
        if (idx >= 0) current[idx] = normalized else current.add(normalized)
        persistAndPublish(current)
        normalized
    }

    fun updateCachedTools(id: String, tools: List<McpToolInfo>): McpServerConfig? = synchronized(lock) {
        val current = _servers.value.toMutableList()
        val idx = current.indexOfFirst { it.id == id }
        if (idx < 0) return@synchronized null
        val updated = current[idx].copy(
            cachedTools = tools,
            lastConnectedAtMs = System.currentTimeMillis()
        )
        current[idx] = updated
        persistAndPublish(current)
        updated
    }

    fun setEnabled(id: String, enabled: Boolean): McpServerConfig? = synchronized(lock) {
        val current = _servers.value.toMutableList()
        val idx = current.indexOfFirst { it.id == id }
        if (idx < 0) return@synchronized null
        val updated = current[idx].copy(enabled = enabled)
        current[idx] = updated
        persistAndPublish(current)
        updated
    }

    fun delete(id: String): Boolean = synchronized(lock) {
        val current = _servers.value.toMutableList()
        val removed = current.removeAll { it.id == id }
        if (!removed) return@synchronized false
        vault.deleteSecret(tokenAliasFor(id))
        persistAndPublish(current)
        true
    }

    fun readAuthToken(id: String): String? = vault.readSecret(tokenAliasFor(id))

    private fun loadFromDisk(): List<McpServerConfig> {
        if (!storageFile.exists()) return emptyList()
        return runCatching {
            val raw = storageFile.readText(Charsets.UTF_8)
            if (raw.isBlank()) emptyList() else json.decodeFromString<List<McpServerConfig>>(raw)
        }.getOrDefault(emptyList())
    }

    private fun persistAndPublish(next: List<McpServerConfig>) {
        runCatching {
            if (!filesDir.exists()) filesDir.mkdirs()
            val tmpFile = File(filesDir, "$STORAGE_FILE_NAME.tmp")
            val payload = json.encodeToString(next)
            tmpFile.writeText(payload, Charsets.UTF_8)
            if (!tmpFile.renameTo(storageFile)) {
                storageFile.writeText(payload, Charsets.UTF_8)
                tmpFile.delete()
            }
        }
        _servers.value = next.toList()
    }

    companion object {
        const val STORAGE_FILE_NAME = "lityum_mcp_servers.json"
        fun tokenAliasFor(serverId: String): String = "mcp_token_$serverId"
    }
}
