package com.lityum.ai.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

class AppStorage(
    private val context: Context,
    private val vault: KeystoreVault
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val lock = Any()
    private val filesDir: File = context.filesDir
    private val imagesDir: File = File(filesDir, "images").apply { mkdirs() }

    private val profilesFile = File(filesDir, "profiles.json")
    private val imageConfigFile = File(filesDir, "image_config.json")
    private val settingsFile = File(filesDir, "settings.json")
    private val conversationsFile = File(filesDir, "conversations.json")

    private val _profiles = MutableStateFlow(readJsonList<ApiProfile>(profilesFile))
    val profiles: StateFlow<List<ApiProfile>> = _profiles.asStateFlow()

    private val _imageConfig = MutableStateFlow(
        readJson(imageConfigFile, ImageApiConfig()).let { cfg ->
            cfg.copy(hasKey = !readImageApiKey().isNullOrBlank())
        }
    )
    val imageConfig: StateFlow<ImageApiConfig> = _imageConfig.asStateFlow()

    private val _settings = MutableStateFlow(readJson(settingsFile, AppSettings()))
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    fun activeProfile(): ApiProfile? {
        val list = _profiles.value
        if (list.isEmpty()) return null
        val selectedId = _settings.value.activeProfileId
        return list.firstOrNull { it.id == selectedId }
            ?: list.firstOrNull { it.isDefault }
            ?: list.first()
    }

    fun selectActiveProfile(profileId: String) {
        updateSettings { it.copy(activeProfileId = profileId) }
    }

    fun saveApiProfile(profile: ApiProfile, apiKeyPlaintext: String?): ApiProfile {
        synchronized(lock) {
            val savedProfile = if (profile.id.isBlank()) {
                profile.copy(id = UUID.randomUUID().toString())
            } else {
                profile
            }
            if (!apiKeyPlaintext.isNullOrBlank()) {
                vault.saveSecret(profileKeyAlias(savedProfile.id), apiKeyPlaintext.trim())
            }
            val current = _profiles.value.toMutableList()
            val shouldBeDefault = savedProfile.isDefault || current.isEmpty()
            val normalized = savedProfile.copy(isDefault = shouldBeDefault)
            val updated = if (shouldBeDefault) {
                current.map { it.copy(isDefault = false) }.toMutableList()
            } else {
                current
            }
            val existingIdx = updated.indexOfFirst { it.id == normalized.id }
            if (existingIdx >= 0) {
                updated[existingIdx] = normalized
            } else {
                updated.add(normalized)
            }
            writeAtomic(profilesFile, json.encodeToString(updated))
            _profiles.value = updated
            if (_settings.value.activeProfileId == null || shouldBeDefault) {
                updateSettings { it.copy(activeProfileId = normalized.id) }
            }
            return normalized
        }
    }

    fun deleteApiProfile(profileId: String) {
        synchronized(lock) {
            vault.deleteSecret(profileKeyAlias(profileId))
            val remaining = _profiles.value.filterNot { it.id == profileId }.let { list ->
                if (list.isNotEmpty() && list.none { it.isDefault }) {
                    list.mapIndexed { index, item -> item.copy(isDefault = index == 0) }
                } else {
                    list
                }
            }
            writeAtomic(profilesFile, json.encodeToString(remaining))
            _profiles.value = remaining
            if (_settings.value.activeProfileId == profileId) {
                updateSettings { it.copy(activeProfileId = remaining.firstOrNull()?.id) }
            }
        }
    }

    fun setDefaultProfile(profileId: String) {
        synchronized(lock) {
            val updated = _profiles.value.map { it.copy(isDefault = it.id == profileId) }
            writeAtomic(profilesFile, json.encodeToString(updated))
            _profiles.value = updated
            updateSettings { it.copy(activeProfileId = profileId) }
        }
    }

    fun readProfileKey(profileId: String): String? =
        runCatching { vault.readSecret(profileKeyAlias(profileId)) }.getOrNull()

    fun saveImageConfig(
        provider: ProviderId,
        modelId: String,
        apiKeyPlaintext: String?,
        accountId: String = ""
    ) {
        synchronized(lock) {
            if (!apiKeyPlaintext.isNullOrBlank()) {
                vault.saveSecret(IMAGE_KEY_ALIAS, apiKeyPlaintext.trim())
            }
            val updated = ImageApiConfig(
                provider = provider,
                modelId = modelId.trim(),
                hasKey = !readImageApiKey().isNullOrBlank(),
                accountId = accountId.trim()
            )
            writeAtomic(imageConfigFile, json.encodeToString(updated))
            _imageConfig.value = updated
        }
    }

    fun deleteImageApiKey() {
        synchronized(lock) {
            vault.deleteSecret(IMAGE_KEY_ALIAS)
            val updated = _imageConfig.value.copy(hasKey = false)
            writeAtomic(imageConfigFile, json.encodeToString(updated))
            _imageConfig.value = updated
        }
    }

    fun readImageApiKey(): String? =
        runCatching { vault.readSecret(IMAGE_KEY_ALIAS) }.getOrNull()

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        synchronized(lock) {
            val updated = transform(_settings.value)
            writeAtomic(settingsFile, json.encodeToString(updated))
            _settings.value = updated
        }
    }

    fun loadConversations(): List<Conversation> =
        readJsonList<Conversation>(conversationsFile).sortedByDescending { it.updatedAtMs }

    fun saveConversations(conversations: List<Conversation>) {
        synchronized(lock) {
            writeAtomic(conversationsFile, json.encodeToString(conversations))
        }
    }

    fun copyUriToInternalImage(uri: Uri): ChatAttachment? {
        return runCatching {
            val mime = context.contentResolver.getType(uri)?.takeIf { it.startsWith("image/") }
                ?: "image/jpeg"
            val ext = extensionForMime(mime)
            val target = File(imagesDir, "user_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.$ext")
            context.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            } ?: return null
            if (!target.exists() || target.length() == 0L) return null
            ChatAttachment(localPath = target.absolutePath, mimeType = mime, isAiGenerated = false)
        }.getOrNull()
    }

    fun saveImageBytes(bytes: ByteArray, mimeType: String, prefix: String = "gen"): File {
        val ext = extensionForMime(mimeType)
        val file = File(imagesDir, "${prefix}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.$ext")
        file.outputStream().use { it.write(bytes) }
        return file
    }

    private fun extensionForMime(mimeType: String): String = when {
        mimeType.contains("png", ignoreCase = true) -> "png"
        mimeType.contains("webp", ignoreCase = true) -> "webp"
        mimeType.contains("gif", ignoreCase = true) -> "gif"
        else -> "jpg"
    }

    private fun profileKeyAlias(profileId: String): String = "api_key_$profileId"

    private inline fun <reified T> readJson(file: File, default: T): T {
        if (!file.exists()) return default
        return runCatching { json.decodeFromString<T>(file.readText(Charsets.UTF_8)) }
            .getOrDefault(default)
    }

    private inline fun <reified T> readJsonList(file: File): List<T> {
        if (!file.exists()) return emptyList()
        return runCatching { json.decodeFromString<List<T>>(file.readText(Charsets.UTF_8)) }
            .getOrDefault(emptyList())
    }

    private fun writeAtomic(file: File, content: String) {
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(content, Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            file.writeText(content, Charsets.UTF_8)
            tmp.delete()
        }
    }

    private companion object {
        const val IMAGE_KEY_ALIAS = "image_api_key"
    }
}
