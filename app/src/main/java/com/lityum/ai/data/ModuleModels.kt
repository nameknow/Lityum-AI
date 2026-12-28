package com.lityum.ai.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject

@Serializable
data class LityumModuleManifest(
    val id: String,
    val name: String,
    val version: String = "1.0.0",
    val description: String,
    val entry: String = "engine.js",
    val wasmFile: String? = null,
    val timeoutMs: Long = 5_000L,
    val inputSchema: JsonObject = buildJsonObject {}
)

@Serializable
data class InstalledModule(
    val manifest: LityumModuleManifest,
    val enabled: Boolean = true,
    val installedAtMs: Long = System.currentTimeMillis(),
    val sizeBytes: Long = 0L
)

data class ModuleRunResult(
    val ok: Boolean,
    val output: String,
    val savedOutputPath: String? = null,
    val durationMs: Long = 0L,
    val truncated: Boolean = false
)
