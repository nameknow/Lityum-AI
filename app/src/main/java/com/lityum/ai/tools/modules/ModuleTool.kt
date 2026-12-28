package com.lityum.ai.tools.modules

import com.lityum.ai.ai.JsonSafe
import com.lityum.ai.ai.arr
import com.lityum.ai.ai.asObj
import com.lityum.ai.ai.bool
import com.lityum.ai.ai.str
import com.lityum.ai.data.ModuleRepository
import com.lityum.ai.data.ModuleValidator
import com.lityum.ai.tools.LityumTool
import com.lityum.ai.tools.ToolExecutionResult
import kotlinx.serialization.json.JsonObject

class ModuleTool(
    private val repository: ModuleRepository,
    private val runner: ModuleSandboxRunner
) : LityumTool {
    override val name: String = "module_tool"
    override val oneLineSummary: String =
        "Inspect and run installed on-device deterministic modules without spending LLM tokens on computation."

    override val detailedGuide: String = """Tool: module_tool
Runs external deterministic engines (.lityum-mod) on-device in an isolated JS/WASM sandbox.
Workflow: call action="describe" once for an unfamiliar module, then run all independent operations in a single action="batch" call.
Actions:
- action="describe", id="<id>" (compact schema; add verbose:true for full JSON)
- action="run", id="<id>", params={...}
- action="batch", calls=[{"id":"<id>","params":{...}}, ...] (runs up to 6 calls in 1 turn)
- action="list"
Never retry blind parameter guesses; read the returned schema and fix parameters once."""

    override suspend fun execute(argumentsJson: String): ToolExecutionResult {
        val obj = JsonSafe.parseObjectOrNull(argumentsJson)
            ?: return ToolExecutionResult("", name, "Hata: Geçersiz JSON parametreleri.", isError = true)
        val action = obj.str("action")?.trim()?.lowercase().orEmpty()

        return when (action) {
            "list" -> handleList()
            "describe" -> {
                val id = obj.str("id").orEmpty()
                val verbose = obj.bool("verbose") == true
                handleDescribe(id, verbose)
            }
            "run" -> {
                val id = obj.str("id").orEmpty()
                val paramsJson = extractParamsJson(obj)
                handleRun(id, paramsJson, includeSchemaOnError = true)
            }
            "batch" -> handleBatch(obj)
            else -> ToolExecutionResult(
                "",
                name,
                "Geçersiz action '$action'. Kullanım: list, describe, run, batch.",
                isError = true
            )
        }
    }

    private fun extractParamsJson(obj: JsonObject): String {
        val explicit = obj["params"]?.asObj()
        if (explicit != null) return explicit.toString()
        val fallbackEntries = obj.filterKeys { it !in RESERVED_KEYS }
        return if (fallbackEntries.isNotEmpty()) JsonObject(fallbackEntries).toString() else "{}"
    }

    private fun handleList(): ToolExecutionResult {
        val enabled = repository.enabledModules()
        if (enabled.isEmpty()) {
            return ToolExecutionResult("", name, "Yüklü aktif modül yok.")
        }
        val text = enabled.joinToString("\n") { mod ->
            "- ${mod.manifest.id} (${mod.manifest.name} v${mod.manifest.version}): ${mod.manifest.description}"
        }
        return ToolExecutionResult("", name, text)
    }

    private fun handleDescribe(id: String, verbose: Boolean): ToolExecutionResult {
        val mod = repository.findById(id)
            ?: return ToolExecutionResult("", name, "Modül bulunamadı: '$id'", isError = true)
        if (!mod.enabled) {
            return ToolExecutionResult("", name, "Modül devre dışı: '${mod.manifest.id}'", isError = true)
        }
        val m = mod.manifest
        val schemaText = if (verbose) {
            m.inputSchema.toString()
        } else {
            ModuleValidator.formatCompactSchema(m.inputSchema)
        }
        val desc = buildString {
            appendLine("${m.id} v${m.version} (${m.timeoutMs}ms)")
            appendLine(schemaText)
        }.trimEnd()
        return ToolExecutionResult("", name, desc)
    }

    private suspend fun handleRun(
        id: String,
        paramsJson: String,
        includeSchemaOnError: Boolean
    ): ToolExecutionResult {
        val mod = repository.findById(id)
            ?: return ToolExecutionResult("", name, "Modül bulunamadı: '$id'", isError = true)
        if (!mod.enabled) {
            return ToolExecutionResult("", name, "Modül devre dışı: '${mod.manifest.id}'", isError = true)
        }
        val result = runner.execute(mod, paramsJson)
        return if (result.ok) {
            ToolExecutionResult(
                invocationId = "",
                toolName = name,
                output = "[${mod.manifest.id} | ${result.durationMs}ms]\n${result.output}",
                isError = false
            )
        } else {
            val baseErr = "Modül hatası (${mod.manifest.id}): ${result.output}"
            val fullErr = if (includeSchemaOnError) {
                val compactSchema = ModuleValidator.formatCompactSchema(mod.manifest.inputSchema)
                "$baseErr\nSchema:\n$compactSchema"
            } else {
                baseErr
            }
            ToolExecutionResult("", name, fullErr, isError = true)
        }
    }

    private suspend fun handleBatch(obj: JsonObject): ToolExecutionResult {
        val calls = obj.arr("calls")
        if (calls.isNullOrEmpty()) {
            return ToolExecutionResult("", name, "Hata: batch için 'calls' dizisi boş olamaz.", isError = true)
        }
        val defaultId = obj.str("id").orEmpty()
        val limited = calls.take(MAX_BATCH_CALLS)
        val outputs = mutableListOf<String>()
        val failedModuleIds = linkedSetOf<String>()
        var okCount = 0
        var errCount = 0

        limited.forEachIndexed { idx, element ->
            val callObj = element.asObj()
            if (callObj == null) {
                errCount++
                outputs.add("#${idx + 1}: Geçersiz çağrı nesnesi.")
                return@forEachIndexed
            }
            val id = callObj.str("id")?.takeIf { it.isNotBlank() } ?: defaultId
            val paramsJson = extractParamsJson(callObj)
            val res = handleRun(id, paramsJson, includeSchemaOnError = false)
            if (res.isError) {
                errCount++
                if (id.isNotBlank()) failedModuleIds.add(id)
            } else {
                okCount++
            }
            outputs.add("#${idx + 1} ${res.output}")
        }

        val header = if (errCount == 0) {
            "[batch: $okCount/${limited.size} ok]"
        } else {
            "[batch: $okCount/${limited.size} ok, $errCount hata]"
        }

        val schemaAppendix = failedModuleIds.mapNotNull { modId ->
            repository.findById(modId)?.takeIf { it.enabled }?.let { mod ->
                "Schema (${mod.manifest.id}):\n${ModuleValidator.formatCompactSchema(mod.manifest.inputSchema)}"
            }
        }.joinToString("\n\n")

        val combined = buildString {
            appendLine(header)
            append(outputs.joinToString("\n\n"))
            if (schemaAppendix.isNotBlank()) {
                append("\n\n").append(schemaAppendix)
            }
        }
        val (clipped, wasClipped) = ModuleValidator.truncateOutput(combined)
        val finalOut = if (wasClipped) "$clipped\n...[kırpıldı]" else clipped
        return ToolExecutionResult("", name, finalOut, isError = errCount > 0)
    }

    private companion object {
        const val MAX_BATCH_CALLS = 6
        val RESERVED_KEYS = setOf("action", "id", "params", "calls", "verbose")
    }
}
