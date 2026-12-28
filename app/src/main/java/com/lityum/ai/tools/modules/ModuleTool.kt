package com.lityum.ai.tools.modules

import com.lityum.ai.data.ModuleRepository
import com.lityum.ai.tools.LityumTool
import com.lityum.ai.tools.ToolExecutionResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class ModuleTool(
    private val repository: ModuleRepository,
    private val runner: ModuleSandboxRunner
) : LityumTool {
    private val json = Json { ignoreUnknownKeys = true }

    override val name: String = "module_tool"
    override val oneLineSummary: String =
        "Inspect and run the user's installed deterministic on-device modules without spending LLM tokens on computation."

    override val detailedGuide: String = """Tool: module_tool
Runs external deterministic engines (.lityum-mod) imported by the user on-device in an isolated JS/WASM sandbox.
Parameters (JSON):
- action (required): "list" | "describe" | "run"
- id (required for describe/run): Module ID from the [Modules] list.
- params (optional for run, JSON object): Input parameters matching the module's inputSchema.
Workflow:
1) If you don't know a module's exact parameters, call action="describe" with its id first.
2) Then call action="run" with id and params to compute deterministically on-device."""

    override suspend fun execute(argumentsJson: String): ToolExecutionResult {
        val obj = runCatching { json.parseToJsonElement(argumentsJson).jsonObject }.getOrNull()
            ?: return ToolExecutionResult("", name, "Hata: Geçersiz JSON parametreleri.", isError = true)
        val action = obj["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()

        return when (action) {
            "list" -> handleList()
            "describe" -> handleDescribe(obj["id"]?.jsonPrimitive?.contentOrNull.orEmpty())
            "run" -> {
                val id = obj["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val paramsJson = obj["params"]?.toString() ?: "{}"
                handleRun(id, paramsJson)
            }
            else -> ToolExecutionResult(
                "",
                name,
                "Geçersiz action '$action'. Kullanım: list, describe, run.",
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

    private fun handleDescribe(id: String): ToolExecutionResult {
        val mod = repository.findById(id)
            ?: return ToolExecutionResult("", name, "Modül bulunamadı: '$id'", isError = true)
        if (!mod.enabled) {
            return ToolExecutionResult("", name, "Modül devre dışı: '${mod.manifest.id}'", isError = true)
        }
        val m = mod.manifest
        val desc = buildString {
            appendLine("Module: ${m.id} (${m.name} v${m.version})")
            appendLine("Description: ${m.description}")
            appendLine("Timeout: ${m.timeoutMs}ms")
            appendLine("Input Schema:")
            append(m.inputSchema.toString())
        }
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
            ToolExecutionResult(
                invocationId = "",
                toolName = name,
                output = "Modül hatası (${mod.manifest.id}): ${result.output}",
                isError = true
            )
        }
    }
}
