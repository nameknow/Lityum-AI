package com.lityum.ai.tools.modules

import com.lityum.ai.data.ModuleRepository
import com.lityum.ai.data.ModuleValidator
import com.lityum.ai.tools.LityumTool
import com.lityum.ai.tools.ToolExecutionResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class ModuleTool(
    private val repository: ModuleRepository,
    private val runner: ModuleSandboxRunner
) : LityumTool {
    private val json = Json { ignoreUnknownKeys = true }

    override val name: String = "module_tool"
    override val oneLineSummary: String =
        "Inspect and run installed on-device deterministic modules without spending LLM tokens on computation."

    override val detailedGuide: String = """Tool: module_tool
Runs external deterministic engines (.lityum-mod) on-device in an isolated JS/WASM sandbox.
Actions:
- action="describe", id="<id>" (returns compact schema; add verbose:true for full JSON)
- action="run", id="<id>", params={...}
- action="batch", calls=[{"id":"<id>","params":{...}}, ...] (runs multiple calls in 1 turn)
- action="list"
Prefer batching independent calls in a single turn to minimize token usage."""

    override suspend fun execute(argumentsJson: String): ToolExecutionResult {
        val obj = runCatching { json.parseToJsonElement(argumentsJson).jsonObject }.getOrNull()
            ?: return ToolExecutionResult("", name, "Hata: Geçersiz JSON parametreleri.", isError = true)
        val action = obj["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()

        return when (action) {
            "list" -> handleList()
            "describe" -> {
                val id = obj["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val verbose = obj["verbose"]?.jsonPrimitive?.booleanOrNull == true
                handleDescribe(id, verbose)
            }
            "run" -> {
                val id = obj["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val paramsJson = obj["params"]?.toString() ?: "{}"
                handleRun(id, paramsJson)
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

    private suspend fun handleRun(id: String, paramsJson: String): ToolExecutionResult {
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
            val compactSchema = ModuleValidator.formatCompactSchema(mod.manifest.inputSchema)
            ToolExecutionResult(
                invocationId = "",
                toolName = name,
                output = "Modül hatası (${mod.manifest.id}): ${result.output}\nSchema:\n$compactSchema",
                isError = true
            )
        }
    }

    private suspend fun handleBatch(obj: kotlinx.serialization.json.JsonObject): ToolExecutionResult {
        val calls = runCatching { obj["calls"]?.jsonArray }.getOrNull()
        if (calls.isNullOrEmpty()) {
            return ToolExecutionResult("", name, "Hata: batch için 'calls' dizisi boş olamaz.", isError = true)
        }
        val limited = calls.take(MAX_BATCH_CALLS)
        val outputs = mutableListOf<String>()
        var anyError = false
        limited.forEachIndexed { idx, element ->
            val callObj = runCatching { element.jsonObject }.getOrNull()
            if (callObj == null) {
                anyError = true
                outputs.add("#${idx + 1}: Geçersiz çağrı nesnesi.")
                return@forEachIndexed
            }
            val id = callObj["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val paramsJson = callObj["params"]?.toString() ?: "{}"
            val res = handleRun(id, paramsJson)
            if (res.isError) anyError = true
            outputs.add("#${idx + 1} ${res.output}")
        }
        val combined = outputs.joinToString("\n\n")
        val (clipped, wasClipped) = ModuleValidator.truncateOutput(combined)
        val finalOut = if (wasClipped) "$clipped\n...[kırpıldı]" else clipped
        return ToolExecutionResult("", name, finalOut, isError = anyError)
    }

    private companion object {
        const val MAX_BATCH_CALLS = 6
    }
}
