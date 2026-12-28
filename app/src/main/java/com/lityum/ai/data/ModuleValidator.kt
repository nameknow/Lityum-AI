package com.lityum.ai.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

object ModuleValidator {
    const val MAX_ARCHIVE_BYTES: Long = 10L * 1024L * 1024L
    const val MAX_ARCHIVE_ENTRIES: Int = 32
    const val MIN_TIMEOUT_MS: Long = 500L
    const val MAX_TIMEOUT_MS: Long = 30_000L
    const val DEFAULT_MAX_OUTPUT_CHARS: Int = 4_000

    private val idRegex = Regex("^[a-z0-9][a-z0-9_-]{1,39}$")
    private val json = Json { ignoreUnknownKeys = true }

    fun isValidModuleId(id: String): Boolean = idRegex.matches(id.trim())

    fun parseAndValidateManifest(rawJson: String): Result<LityumModuleManifest> {
        val parsed = runCatching { json.decodeFromString<LityumModuleManifest>(rawJson) }
            .getOrElse { err ->
                return Result.failure(IllegalArgumentException("manifest.json okunamadı: ${err.message}"))
            }

        val cleanId = parsed.id.trim().lowercase()
        if (!isValidModuleId(cleanId)) {
            return Result.failure(
                IllegalArgumentException("Geçersiz modül kimliği '$cleanId'. Sadece küçük harf, rakam, '_' veya '-' kullanın (2-40 karakter).")
            )
        }
        val cleanName = parsed.name.trim()
        if (cleanName.isEmpty()) {
            return Result.failure(IllegalArgumentException("manifest.json içinde 'name' alanı boş olamaz."))
        }
        val cleanDesc = parsed.description.trim()
        if (cleanDesc.isEmpty()) {
            return Result.failure(IllegalArgumentException("manifest.json içinde 'description' alanı boş olamaz."))
        }
        val cleanEntry = normalizeRelativeFile(parsed.entry)
            ?: return Result.failure(IllegalArgumentException("Geçersiz 'entry' dosya yolu: ${parsed.entry}"))
        if (!cleanEntry.endsWith(".js", ignoreCase = true)) {
            return Result.failure(IllegalArgumentException("'entry' dosyası .js uzantılı olmalıdır."))
        }
        val cleanWasm = parsed.wasmFile?.takeIf { it.isNotBlank() }?.let { rawWasm ->
            val norm = normalizeRelativeFile(rawWasm)
                ?: return Result.failure(IllegalArgumentException("Geçersiz 'wasmFile' yolu: $rawWasm"))
            if (!norm.endsWith(".wasm", ignoreCase = true)) {
                return Result.failure(IllegalArgumentException("'wasmFile' .wasm uzantılı olmalıdır."))
            }
            norm
        }

        val normalized = parsed.copy(
            id = cleanId,
            name = cleanName.take(64),
            version = parsed.version.trim().ifBlank { "1.0.0" }.take(24),
            description = cleanDesc.take(140),
            entry = cleanEntry,
            wasmFile = cleanWasm,
            timeoutMs = parsed.timeoutMs.coerceIn(MIN_TIMEOUT_MS, MAX_TIMEOUT_MS)
        )
        return Result.success(normalized)
    }

    fun normalizeRelativeFile(path: String): String? {
        val trimmed = path.trim().replace('\\', '/').removePrefix("./")
        if (trimmed.isEmpty() || trimmed.startsWith("/")) return null
        val segments = trimmed.split('/')
        if (segments.any { it.isEmpty() || it == "." || it == ".." }) return null
        return segments.joinToString("/")
    }

    fun resolveSafeEntryPath(rootDir: File, zipEntryName: String): File? {
        val normalized = normalizeRelativeFile(zipEntryName) ?: return null
        val rootCanonical = rootDir.canonicalFile
        val target = File(rootCanonical, normalized).canonicalFile
        val rootPath = rootCanonical.path.trimEnd(File.separatorChar) + File.separator
        return if (target.path.startsWith(rootPath)) target else null
    }

    fun formatPromptIndex(modules: List<InstalledModule>): String {
        val active = modules.filter { it.enabled }
        if (active.isEmpty()) return ""
        return active.joinToString("\n") { mod ->
            val base = "- ${mod.manifest.id}: ${mod.manifest.description.take(90)}"
            val paramSummary = formatInlineParamHint(mod.manifest.inputSchema)
            if (paramSummary.isBlank()) base else "$base | params: $paramSummary"
        }
    }

    fun formatCompactSchema(schema: JsonObject): String {
        val props = runCatching { schema["properties"]?.jsonObject }.getOrNull()
            ?: return schema.toString().take(600)
        if (props.isEmpty()) return "{}"

        val requiredSet = runCatching {
            schema["required"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }?.toSet()
        }.getOrNull().orEmpty()

        return buildString {
            props.entries.forEachIndexed { idx, (key, element) ->
                if (idx > 0) append('\n')
                val propObj = element as? JsonObject
                val type = propObj?.get("type")?.jsonPrimitive?.contentOrNull ?: "any"
                val reqMark = if (key in requiredSet) "*" else ""
                val enumVals = (propObj?.get("enum") as? JsonArray)
                    ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                append(key).append(reqMark).append(':').append(type)
                if (!enumVals.isNullOrEmpty()) {
                    append('[').append(enumVals.joinToString("|")).append(']')
                } else {
                    val hint = propObj?.get("description")?.jsonPrimitive?.contentOrNull
                        ?.replace('\n', ' ')?.trim()?.take(110)
                    if (!hint.isNullOrBlank()) {
                        append(" — ").append(hint)
                    }
                }
            }
        }
    }

    private fun formatInlineParamHint(schema: JsonObject): String {
        val props = runCatching { schema["properties"]?.jsonObject }.getOrNull() ?: return ""
        if (props.isEmpty()) return ""
        val requiredSet = runCatching {
            schema["required"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }?.toSet()
        }.getOrNull().orEmpty()
        return props.keys.take(8).joinToString(", ") { key ->
            if (key in requiredSet) "$key*" else key
        }
    }

    fun truncateOutput(raw: String, maxChars: Int = DEFAULT_MAX_OUTPUT_CHARS): Pair<String, Boolean> {
        if (raw.length <= maxChars) return raw to false
        return raw.take(maxChars) to true
    }
}
