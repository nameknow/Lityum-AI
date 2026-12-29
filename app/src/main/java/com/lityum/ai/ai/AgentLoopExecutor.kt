package com.lityum.ai.ai

import com.lityum.ai.data.AgentPhase
import com.lityum.ai.data.ChatAttachment
import com.lityum.ai.data.LoopGuardPrompt
import com.lityum.ai.data.ToolTraceItem
import com.lityum.ai.data.VerifyReport
import com.lityum.ai.data.WebSource
import com.lityum.ai.data.WorkspaceManager
import com.lityum.ai.tools.LityumTool
import com.lityum.ai.tools.ToolInvocation
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID

internal data class StepExecOutcome(
    val workspaceMutated: Boolean = false,
    val verifyRequested: Boolean = false,
    val mutatedPaths: List<String> = emptyList(),
    val stopByLoopGuard: Boolean = false
)

internal class AgentLoopExecutor(
    private val tools: Map<String, LityumTool>,
    private val loopGuard: CallLoopGuard,
    private val requestLoopApproval: suspend (LoopGuardPrompt) -> Boolean
) {
    suspend fun executeCalls(
        step: Int,
        calls: List<ToolInvocation>,
        phase: AgentPhase,
        agentModeEnabled: Boolean,
        webSearchEnabled: Boolean,
        llmMessages: MutableList<LlmMessage>,
        toolTraces: MutableList<ToolTraceItem>,
        collectedSources: LinkedHashMap<String, WebSource>,
        attachments: MutableList<ChatAttachment>,
        toolStepMap: MutableMap<String, Int>,
        toolCallIndex: MutableMap<String, ToolInvocation>,
        failedCallKeys: MutableSet<String>,
        conversationId: String = "",
        workspaceId: String = WorkspaceManager.DEFAULT_WORKSPACE_ID,
        emitEvent: suspend (AgentEvent) -> Unit
    ): StepExecOutcome = withContext(AgentExecutionContext(conversationId, workspaceId)) {
        var workspaceMutated = false
        var verifyRequested = false
        val mutatedPaths = mutableListOf<String>()

        for (call in calls) {
            toolStepMap[call.id] = step
            toolCallIndex[call.id] = call

            val isolationBlock = checkPhaseIsolation(phase, agentModeEnabled, call.name, call.argumentsJson)
            if (isolationBlock != null) {
                toolTraces.add(ToolTraceItem(call.name, "${call.name}: PLAN izolasyonu engelledi", isError = true))
                llmMessages.add(LlmMessage(LlmRole.TOOL, isolationBlock, toolCallId = call.id, toolName = call.name))
                continue
            }

            if (call.name == "load_tool_guide") {
                emitEvent(AgentEvent.ToolProgress(call.name, "Araç kılavuzu yükleniyor..."))
                val guideText = AgentHistoryBuilder.resolveToolGuide(call.argumentsJson, tools)
                toolTraces.add(ToolTraceItem(call.name, "kılavuz: ${call.argumentsJson.take(60)}"))
                llmMessages.add(LlmMessage(LlmRole.TOOL, guideText, toolCallId = call.id, toolName = call.name))
                continue
            }

            if (call.name == "web_search" && !webSearchEnabled) {
                llmMessages.add(LlmMessage(LlmRole.TOOL, "Web araması kullanıcı tarafından kapatıldı.", toolCallId = call.id, toolName = call.name))
                continue
            }

            val guardDecision = loopGuard.recordAndCheck(call.name, call.argumentsJson)
            when (guardDecision) {
                is LoopGuardDecision.WarnModel -> {
                    toolTraces.add(ToolTraceItem(call.name, "${call.name}: tekrar uyarısı (${guardDecision.repeatCount}x)", isError = true))
                    llmMessages.add(LlmMessage(LlmRole.TOOL, guardDecision.hint, toolCallId = call.id, toolName = call.name))
                    continue
                }
                is LoopGuardDecision.PauseForUser -> {
                    emitEvent(AgentEvent.ToolProgress(call.name, "Döngü kırıcı: kullanıcı onayı bekleniyor..."))
                    val proceed = requestLoopApproval(
                        LoopGuardPrompt(
                            requestId = UUID.randomUUID().toString(),
                            toolName = guardDecision.toolName,
                            fingerprint = guardDecision.fingerprint,
                            repeatCount = guardDecision.repeatCount,
                            previewArgs = guardDecision.previewArgs
                        )
                    )
                    if (!proceed) {
                        toolTraces.add(ToolTraceItem(call.name, "${call.name}: döngü kırıcı ile durduruldu", isError = true))
                        llmMessages.add(
                            LlmMessage(
                                LlmRole.TOOL,
                                "Kullanıcı tekrarlanan '${call.name}' çağrısını durdurdu. Mevcut verilerle özet yanıt ver.",
                                toolCallId = call.id,
                                toolName = call.name
                            )
                        )
                        return@withContext StepExecOutcome(workspaceMutated, verifyRequested, mutatedPaths, stopByLoopGuard = true)
                    }
                    loopGuard.allowOnce(guardDecision.fingerprint)
                }
                LoopGuardDecision.Allow -> Unit
            }

            val callKey = "${call.name}:${CallLoopGuard.canonicalizeArgs(call.argumentsJson)}"
            if (callKey in failedCallKeys && guardDecision is LoopGuardDecision.Allow) {
                val hint = "Bu araç çağrısı aynı parametrelerle az önce başarısız oldu. Parametreleri değiştir veya şemayı kontrol et."
                toolTraces.add(ToolTraceItem(call.name, "${call.name}: tekrarlanan hatalı çağrı engellendi", isError = true))
                llmMessages.add(LlmMessage(LlmRole.TOOL, hint, toolCallId = call.id, toolName = call.name))
                continue
            }

            val tool = tools[call.name]
            if (tool == null) {
                toolTraces.add(ToolTraceItem(call.name, "${call.name}: bulunamadı", isError = true))
                llmMessages.add(LlmMessage(LlmRole.TOOL, "Hata: '${call.name}' adında bir araç bulunamadı.", toolCallId = call.id, toolName = call.name))
                continue
            }

            emitEvent(AgentEvent.ToolProgress(call.name, AgentHistoryBuilder.toolLabel(call.name)))
            val result = runCatching { tool.execute(call.argumentsJson) }.getOrElse { err ->
                failedCallKeys.add(callKey)
                toolTraces.add(ToolTraceItem(call.name, "${call.name}: ${err.message?.take(80) ?: "hata"}", isError = true))
                llmMessages.add(LlmMessage(LlmRole.TOOL, "Araç çalıştırma hatası: ${err.message}", toolCallId = call.id, toolName = call.name))
                continue
            }

            if (result.isError) failedCallKeys.add(callKey)
            val argsObj = JsonSafe.parseObjectOrNull(call.argumentsJson)
            val action = argsObj?.str("action")?.trim()?.lowercase(Locale.ROOT).orEmpty()
            if (!result.isError && call.name == "workspace_tool" && action in WORKSPACE_MUTATIONS) {
                workspaceMutated = true
                argsObj?.str("path")?.takeIf { it.isNotBlank() }?.let { mutatedPaths.add(it) }
            }
            if (!result.isError && call.name == "task_update" && action == "request_verify") {
                verifyRequested = true
            }

            val firstLine = result.output.lineSequence().firstOrNull().orEmpty().take(90)
            toolTraces.add(ToolTraceItem(call.name, "${call.name}: $firstLine", isError = result.isError))

            if (result.webSources.isNotEmpty()) {
                result.webSources.forEach { src -> collectedSources.putIfAbsent(src.url, src) }
                emitEvent(AgentEvent.WebSourcesFound(collectedSources.values.take(8)))
            }
            result.generatedImagePath?.let { path ->
                val att = ChatAttachment(localPath = path, mimeType = AgentHistoryBuilder.mimeForPath(path), isAiGenerated = true)
                attachments.add(att)
                emitEvent(AgentEvent.ImageAttached(att))
            }
            llmMessages.add(LlmMessage(LlmRole.TOOL, result.output, toolCallId = call.id, toolName = call.name))
        }

        StepExecOutcome(workspaceMutated, verifyRequested, mutatedPaths, stopByLoopGuard = false)
    }

    companion object {
        val WORKSPACE_MUTATIONS = setOf("write_file", "patch_file", "delete_file", "rollback", "snapshot")
        private val MEMORY_MUTATIONS = setOf("save", "supersede")
        private val PLAN_BLOCKED_TOOLS = setOf("mcp_tool", "manage_skills", "generate_image")

        fun appendVerifyReportToLastToolMessage(
            llmMessages: MutableList<LlmMessage>,
            report: VerifyReport
        ) {
            val verifyBlock = buildString {
                append("[VERIFY ${if (report.ok) "PASS" else "FAIL"}] ${report.summary}")
                if (report.issues.isNotEmpty()) {
                    append('\n')
                    append(report.issues.joinToString("\n") { "- ${it.path}: ${it.message}" })
                }
            }
            val idx = llmMessages.indexOfLast { it.role == LlmRole.TOOL && it.toolName == "task_update" }
                .takeIf { it >= 0 }
                ?: llmMessages.indexOfLast { it.role == LlmRole.TOOL }
            if (idx >= 0) {
                val target = llmMessages[idx]
                val combined = if (target.text.isBlank()) verifyBlock else "${target.text}\n\n$verifyBlock"
                llmMessages[idx] = target.copy(text = combined)
            } else {
                llmMessages.add(LlmMessage(LlmRole.USER, verifyBlock))
            }
        }

        fun checkPhaseIsolation(
            phase: AgentPhase,
            agentModeEnabled: Boolean,
            toolName: String,
            argsJson: String
        ): String? {
            if (!agentModeEnabled || phase != AgentPhase.PLAN) return null
            if (toolName in PLAN_BLOCKED_TOOLS) {
                return "Güvenlik (PLAN İzolasyonu): '$toolName' aracı PLAN fazında kullanılamaz. Önce planı tamamlayıp kullanıcı onayını bekle."
            }
            val action = JsonSafe.parseObjectOrNull(argsJson)?.str("action")?.trim()?.lowercase(Locale.ROOT).orEmpty()
            if (toolName == "workspace_tool" && action in WORKSPACE_MUTATIONS) {
                return "Güvenlik (PLAN İzolasyonu): workspace_tool '$action' aksiyonu PLAN fazında yasaktır (yalnızca salt-okunur inceleme yapılabilir)."
            }
            if (toolName == "memory_tool" && action in MEMORY_MUTATIONS) {
                return "Güvenlik (PLAN İzolasyonu): memory_tool '$action' aksiyonu PLAN fazında yasaktır."
            }
            return null
        }
    }
}
