package com.lityum.ai.ai

import com.lityum.ai.tools.ToolInvocation

data class ToolStepRecord(
    val stepIndex: Int,
    val call: ToolInvocation,
    val rawOutput: String,
    val isError: Boolean
)

data class MaskedHistoryResult(
    val messages: List<LlmMessage>,
    val maskedCount: Int,
    val savedChars: Int
)

object ObservationMasker {
    const val DEFAULT_KEEP_RECENT_STEPS = 2
    const val MIN_CHARS_TO_MASK = 140

    fun maskOlderObservations(
        messages: List<LlmMessage>,
        currentStep: Int,
        keepRecentSteps: Int = DEFAULT_KEEP_RECENT_STEPS,
        toolStepMap: Map<String, Int>,
        toolCallIndex: Map<String, ToolInvocation> = emptyMap()
    ): MaskedHistoryResult {
        if (messages.isEmpty() || toolStepMap.isEmpty()) {
            return MaskedHistoryResult(messages, 0, 0)
        }
        var maskedCount = 0
        var savedChars = 0

        val out = messages.map { msg ->
            if (msg.role != LlmRole.TOOL || msg.text.length <= MIN_CHARS_TO_MASK) {
                return@map msg
            }
            val callId = msg.toolCallId ?: return@map msg
            val step = toolStepMap[callId] ?: return@map msg
            if (currentStep - step <= keepRecentSteps) {
                return@map msg
            }
            if (msg.text.startsWith("[") && msg.text.endsWith("]") && !msg.text.contains('\n')) {
                return@map msg
            }
            val call = toolCallIndex[callId]
            val summary = summarizeObservation(
                toolName = msg.toolName ?: call?.name ?: "tool",
                argsJson = call?.argumentsJson.orEmpty(),
                rawOutput = msg.text,
                stepIndex = step
            )
            if (summary.length < msg.text.length) {
                maskedCount++
                savedChars += (msg.text.length - summary.length)
                msg.copy(text = summary)
            } else {
                msg
            }
        }
        return MaskedHistoryResult(out, maskedCount, savedChars)
    }

    fun maskOlderObservationsInPlace(
        messages: MutableList<LlmMessage>,
        currentStep: Int,
        keepRecentSteps: Int = DEFAULT_KEEP_RECENT_STEPS,
        toolStepMap: Map<String, Int>,
        toolCallIndex: Map<String, ToolInvocation> = emptyMap()
    ): MaskedHistoryResult {
        val masked = maskOlderObservations(
            messages = messages,
            currentStep = currentStep,
            keepRecentSteps = keepRecentSteps,
            toolStepMap = toolStepMap,
            toolCallIndex = toolCallIndex
        )
        if (masked.maskedCount > 0) {
            messages.clear()
            messages.addAll(masked.messages)
        }
        return masked
    }

    fun summarizeObservation(
        toolName: String,
        argsJson: String,
        rawOutput: String,
        stepIndex: Int
    ): String {
        val obj = JsonSafe.parseObjectOrNull(argsJson)
        val action = obj?.str("action")?.trim().orEmpty()
        val lines = rawOutput.lineSequence().count()
        val isErr = rawOutput.startsWith("Hata", ignoreCase = true) ||
            rawOutput.startsWith("Araç hatası", ignoreCase = true) ||
            rawOutput.startsWith("Modül hatası", ignoreCase = true)

        if (isErr) {
            val first = rawOutput.lineSequence().firstOrNull().orEmpty().take(72)
            return "[$toolName${if (action.isNotEmpty()) ": $action" else ""} -> hata: $first, #adım$stepIndex]"
        }

        val detail = when (toolName) {
            "workspace_tool" -> {
                val path = obj?.str("path")?.takeIf { it.isNotBlank() }
                when (action) {
                    "read_lines" -> "${path ?: "dosya"} -> $lines satır okundu"
                    "list_files" -> "$lines öğe listelendi"
                    "grep_files" -> "${countHits(rawOutput)} eşleşme"
                    "symbol_map" -> "${path ?: "proje"} -> $lines sembol"
                    "write_file" -> "${path ?: "dosya"} yazıldı"
                    "patch_file" -> "${path ?: "dosya"} yamalandı"
                    "snapshot" -> "snapshot alındı"
                    "rollback" -> "geri alındı"
                    "verify_js" -> "doğrulama tamamlandı"
                    else -> "${action.ifBlank { "işlem" }} -> $lines satır"
                }
            }
            "web_search" -> {
                val qCount = obj?.arr("queries")?.size ?: 0
                val hits = Regex("""(?m)^\d+\.\s+""").findAll(rawOutput).count()
                if (qCount > 0) "$qCount sorgu -> $hits sonuç" else "$lines satır sayfa"
            }
            "research_batch" -> {
                val sections = Regex("""(?m)^##\s+""").findAll(rawOutput).count()
                "$sections kaynak grubu -> $lines satır özet"
            }
            "doc_search" -> {
                val docId = obj?.str("doc_id")
                val query = obj?.str("query")?.replace('\n', ' ')
                when (action) {
                    "search" -> "search \"${query.orEmpty().take(28)}\" -> ${countHits(rawOutput)} parça"
                    "read_chunk" -> "${docId ?: "belge"} parça okundu ($lines satır)"
                    "read_lines" -> "${docId ?: "belge"} $lines satır okundu"
                    else -> "$lines satır belge verisi"
                }
            }
            "memory_tool" -> "${action.ifBlank { "search" }} -> $lines satır"
            "module_tool" -> "${obj?.str("id") ?: action.ifBlank { "modül" }} -> $lines satır"
            "mcp_tool" -> "${obj?.str("tool_name") ?: action.ifBlank { "mcp" }} -> $lines satır"
            else -> "$lines satır (${rawOutput.length} kr)"
        }
        return "[$toolName: $detail, #adım$stepIndex]"
    }

    private fun countHits(output: String): Int {
        val numbered = Regex("""(?m)^\d+\.\s+""").findAll(output).count()
        if (numbered > 0) return numbered
        val bulleted = Regex("""(?m)^-\s+""").findAll(output).count()
        return if (bulleted > 0) bulleted else output.lineSequence().count { it.isNotBlank() }
    }
}
