package com.lityum.ai.ai

import com.lityum.ai.data.AgentPhase
import com.lityum.ai.data.AgentProfileDetector
import com.lityum.ai.data.AppStorage
import com.lityum.ai.data.BudgetApprovalPrompt
import com.lityum.ai.data.ChatAttachment
import com.lityum.ai.data.ChatMessage
import com.lityum.ai.data.DocFtsChunker
import com.lityum.ai.data.DocIndexStore
import com.lityum.ai.data.LityumSkill
import com.lityum.ai.data.LoopDecision
import com.lityum.ai.data.LoopGuardPrompt
import com.lityum.ai.data.MemoryDatabase
import com.lityum.ai.data.MemoryQuerySanitizer
import com.lityum.ai.data.ModelCatalog
import com.lityum.ai.data.ModuleRepository
import com.lityum.ai.data.ModuleValidator
import com.lityum.ai.data.ProviderId
import com.lityum.ai.data.SkillRepository
import com.lityum.ai.data.ToolTraceItem
import com.lityum.ai.data.WebSource
import com.lityum.ai.data.WorkspaceManager
import com.lityum.ai.data.WorkspaceVerifier
import com.lityum.ai.data.ApiProfile
import com.lityum.ai.tools.LityumTool
import com.lityum.ai.tools.ToolInvocation
import com.lityum.ai.tools.mcp.McpProtocolHelper
import com.lityum.ai.tools.mcp.McpRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.util.UUID

class AgentLoop(
    private val storage: AppStorage,
    private val geminiClient: GeminiClient,
    private val anthropicClient: AnthropicClient,
    private val openAiCompatClient: OpenAiCompatClient,
    private val tools: Map<String, LityumTool>,
    private val skillRepository: SkillRepository,
    private val memoryDatabase: MemoryDatabase,
    private val mcpRepository: McpRepository,
    private val moduleRepository: ModuleRepository,
    private val docIndexStore: DocIndexStore? = null,
    private val workspaceManager: WorkspaceManager? = null,
    private val workspaceVerifier: WorkspaceVerifier? = null,
    private val agentTaskStore: AgentTaskStateStore? = null,
    private val requestLoopApproval: suspend (LoopGuardPrompt) -> Boolean = { false },
    private val requestBudgetApproval: suspend (BudgetApprovalPrompt) -> Boolean = { false }
) {
    fun runTurn(
        profile: ApiProfile,
        history: List<ChatMessage>,
        activeSlashSkill: LityumSkill? = null,
        runConfig: AgentRunConfig = AgentRunConfig(activeSlashSkill = activeSlashSkill)
    ): Flow<AgentEvent> = flow {
        val apiKey = storage.readProfileKey(profile.id)
        if (apiKey.isNullOrBlank()) {
            emit(AgentEvent.Error("${profile.provider.displayName} (${profile.label}) için API anahtarı bulunamadı. API sekmesinden ekleyin."))
            return@flow
        }

        val currentSettings = storage.settings.value
        val imgCfg = storage.imageConfig.value
        val imageApiReady = imgCfg.hasKey && (imgCfg.provider != ProviderId.CLOUDFLARE || imgCfg.accountId.isNotBlank())
        val enabledMcp = mcpRepository.enabledServers()
        val enabledModules = moduleRepository.enabledModules()
        val client = clientFor(profile.provider)
        val staticPrefix = PromptCacheBuilder.buildStaticSystemPrefix()

        val lastUserText = history.lastOrNull { it.role == com.lityum.ai.data.MessageRole.USER }?.text.orEmpty()
        val resolvedProfile = AgentProfileDetector.detect(lastUserText, runConfig.requestedProfile)
        var currentPhase = if (runConfig.agentModeEnabled) {
            if (runConfig.phase == AgentPhase.IDLE) AgentPhase.PLAN else runConfig.phase
        } else AgentPhase.IDLE

        if (runConfig.agentModeEnabled) {
            agentTaskStore?.setProfile(runConfig.conversationId, runConfig.requestedProfile, resolvedProfile)
            agentTaskStore?.setPhase(runConfig.conversationId, currentPhase, awaitingApproval = false)
            emit(AgentEvent.PhaseChanged(currentPhase, resolvedProfile))
        }

        val wsId = runConfig.workspaceId ?: WorkspaceManager.DEFAULT_WORKSPACE_ID
        val docsList = docIndexStore?.listDocuments(8).orEmpty()
        val memoryIndex = MemoryQuerySanitizer.formatPromptIndex(memoryDatabase.activeMemories.value)
        val mcpIndex = McpProtocolHelper.formatCompactPromptIndex(enabledMcp)
        val modulesIndex = ModuleValidator.formatPromptIndex(enabledModules)
        val docsIndex = DocFtsChunker.formatPromptIndex(docsList)

        val loopGuard = CallLoopGuard()
        val executor = AgentLoopExecutor(tools, loopGuard, requestLoopApproval)
        val llmMessages = AgentHistoryBuilder.convertHistory(
            history = history,
            anchorSummary = runConfig.anchorSummary,
            compactedUpToMessageId = runConfig.compactedUpToMessageId,
            docIndexStore = docIndexStore
        ).toMutableList()

        val fullText = StringBuilder()
        val fullThinking = StringBuilder()
        val attachments = mutableListOf<ChatAttachment>()
        val collectedSources = LinkedHashMap<String, WebSource>()
        val toolTraces = mutableListOf<ToolTraceItem>()
        val failedCallKeys = mutableSetOf<String>()
        val toolStepMap = mutableMapOf<String, Int>()
        val toolCallIndex = mutableMapOf<String, ToolInvocation>()
        val mutatedPaths = linkedSetOf<String>()

        var totalInputTokens = 0
        var totalOutputTokens = 0
        var totalCachedTokens = 0
        var totalMaskedSavedChars = 0
        var workspaceMutated = false
        var verifyRetries = 0
        var budgetApprovedThisTurn = false
        val maxSteps = if (runConfig.agentModeEnabled) MAX_AGENT_STEPS else MAX_CHAT_STEPS

        for (step in 1..maxSteps) {
            val agentBlock = if (runConfig.agentModeEnabled) {
                agentTaskStore?.formatPromptBlock(runConfig.conversationId).orEmpty()
            } else ""
            val dynamicSuffix = PromptCacheBuilder.buildDynamicContextSuffix(
                customMemory = currentSettings.customMemory,
                enabledSkills = skillRepository.autoModelSkills(),
                activeSlashSkill = runConfig.activeSlashSkill,
                memoryIndex = memoryIndex,
                mcpIndex = mcpIndex,
                modulesIndex = modulesIndex,
                indexedDocsIndex = docsIndex,
                agentContextBlock = agentBlock
            )
            // Keep declared tool schema stable inside a phase for prompt caching
            val toolSpecs = PromptCacheBuilder.buildCompactToolSpecs(
                webSearchEnabled = currentSettings.webSearchEnabled,
                imageApiReady = imageApiReady,
                mcpEnabled = enabledMcp.isNotEmpty(),
                modulesEnabled = enabledModules.isNotEmpty(),
                agentModeEnabled = runConfig.agentModeEnabled,
                agentPhase = currentPhase,
                workspaceAvailable = workspaceManager != null && workspaceManager.listFiles(wsId, 2).isNotEmpty(),
                docsIndexed = docsList.isNotEmpty()
            )

            val masked = ObservationMasker.maskOlderObservations(
                messages = llmMessages,
                currentStep = step,
                keepRecentSteps = ObservationMasker.DEFAULT_KEEP_RECENT_STEPS,
                toolStepMap = toolStepMap,
                toolCallIndex = toolCallIndex
            )
            totalMaskedSavedChars += masked.savedChars
            val breakdown = ContextCompactor.estimateBreakdown(
                staticSystemPrefix = staticPrefix,
                dynamicContextSuffix = dynamicSuffix,
                tools = toolSpecs,
                llmMessages = masked.messages,
                anchorSummary = runConfig.anchorSummary,
                maskedSavedChars = totalMaskedSavedChars
            )
            val stepDecision = if (breakdown.shouldCompact && step > 1) LoopDecision.COMPACT else LoopDecision.CONTINUE
            val requestMessages = if (stepDecision == LoopDecision.COMPACT) {
                val stateSnap = agentTaskStore?.get(runConfig.conversationId)
                val survival = CompactionSurvivalState(
                    activePlan = stateSnap?.planSummary,
                    tasks = stateSnap?.tasks.orEmpty(),
                    workspacePaths = workspaceManager?.recentFilePaths(wsId).orEmpty()
                )
                val compacted = ContextCompactor.compactInLoopMessages(masked.messages, survival)
                llmMessages.clear()
                llmMessages.addAll(compacted)
                val afterTokens = ContextCompactor.estimateBreakdown(staticPrefix, dynamicSuffix, toolSpecs, compacted).totalEstimatedTokens
                emit(AgentEvent.ContextCompacted(breakdown.totalEstimatedTokens, afterTokens, compacted.firstOrNull()?.text.orEmpty()))
                compacted
            } else {
                masked.messages
            }

            if (runConfig.sessionBudgetUsd > 0.0 && !budgetApprovedThisTurn) {
                val turnSpent = ModelCatalog.estimateCostUsd(profile.modelId, profile.label, profile.provider, totalInputTokens, totalOutputTokens, totalCachedTokens) ?: 0.0
                val projected = runConfig.sessionSpentUsd + turnSpent
                if (projected >= runConfig.sessionBudgetUsd) {
                    emit(AgentEvent.BudgetWarning(projected, runConfig.sessionBudgetUsd))
                    val allow = requestBudgetApproval(BudgetApprovalPrompt(UUID.randomUUID().toString(), projected, runConfig.sessionBudgetUsd))
                    if (!allow) {
                        emit(AgentEvent.Done(fullText.toString().ifBlank { "Oturum bütçe sınırı nedeniyle durduruldu." }, fullThinking.toString().ifBlank { null }, attachments.toList(), totalInputTokens, totalOutputTokens, totalCachedTokens, collectedSources.values.take(8), toolTraces.toList(), totalMaskedSavedChars / 4, workspaceMutated))
                        return@flow
                    }
                    budgetApprovedThisTurn = true
                }
            }

            val stepText = StringBuilder()
            val stepThinking = StringBuilder()
            val pendingCalls = mutableListOf<ToolInvocation>()
            var streamError: String? = null
            var stepInput = 0
            var stepOutput = 0
            var stepCached = 0

            val request = LlmRequest(profile.provider, apiKey, profile.modelId, staticPrefix, dynamicSuffix, requestMessages, toolSpecs, thinkingEffort = currentSettings.thinkingEffort)

            for (attempt in 0..MAX_TRANSIENT_RETRIES) {
                streamError = null
                var streamErrorCode: Int? = null
                var emittedAnything = false
                try {
                    client.stream(request).collect { ev ->
                        when (ev) {
                            is LlmStreamEvent.ThinkingDelta -> { emittedAnything = true; stepThinking.append(ev.text); fullThinking.append(ev.text); emit(AgentEvent.ThinkingDelta(ev.text)) }
                            is LlmStreamEvent.TextDelta -> { emittedAnything = true; stepText.append(ev.text); fullText.append(ev.text); emit(AgentEvent.TextDelta(ev.text)) }
                            is LlmStreamEvent.ToolCallReady -> { emittedAnything = true; pendingCalls.add(ev.invocation) }
                            is LlmStreamEvent.InlineImageReceived -> {
                                emittedAnything = true
                                val saved = storage.saveImageBytes(ev.bytes, ev.mimeType, prefix = "gem_inline")
                                ChatAttachment(saved.absolutePath, ev.mimeType, isAiGenerated = true).also { attachments.add(it); emit(AgentEvent.ImageAttached(it)) }
                            }
                            is LlmStreamEvent.UsageInfo -> { stepInput = maxOf(stepInput, ev.inputTokens); stepOutput = maxOf(stepOutput, ev.outputTokens); stepCached = maxOf(stepCached, ev.cachedInputTokens) }
                            is LlmStreamEvent.Completed -> Unit
                            is LlmStreamEvent.Error -> { streamError = ev.message; streamErrorCode = ev.httpCode }
                        }
                    }
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { streamError = e.message ?: "Bilinmeyen akış hatası."; streamErrorCode = (e as? LlmHttpException)?.code }

                val canRetry = streamError != null && !emittedAnything && attempt < MAX_TRANSIENT_RETRIES && isRetryableStreamError(streamErrorCode, streamError)
                if (!canRetry) break
                emit(AgentEvent.ToolProgress("retry", "Sunucu yoğun, yeniden deneniyor (${attempt + 1}/$MAX_TRANSIENT_RETRIES)..."))
                delay(RETRY_DELAYS_MS[attempt])
            }

            totalInputTokens += stepInput; totalOutputTokens += stepOutput; totalCachedTokens += stepCached
            if (streamError != null) { emit(AgentEvent.Error(streamError!!)); return@flow }

            if (pendingCalls.isEmpty()) {
                if (runConfig.agentModeEnabled && currentPhase == AgentPhase.PLAN) {
                    val snap = agentTaskStore?.get(runConfig.conversationId)
                    val summary = snap?.planSummary ?: fullText.toString().trim().take(500)
                    agentTaskStore?.setPhase(runConfig.conversationId, AgentPhase.PLAN, awaitingApproval = true)
                    emit(AgentEvent.PlanReadyForApproval(summary, snap?.tasks.orEmpty()))
                } else if (runConfig.agentModeEnabled && workspaceMutated && workspaceVerifier != null && verifyRetries < MAX_VERIFY_RETRIES) {
                    currentPhase = AgentPhase.VERIFY
                    agentTaskStore?.setPhase(runConfig.conversationId, AgentPhase.VERIFY)
                    emit(AgentEvent.PhaseChanged(AgentPhase.VERIFY, resolvedProfile))
                    val report = workspaceVerifier.verifyWorkspace(wsId, mutatedPaths.toList())
                    agentTaskStore?.setVerifyReport(runConfig.conversationId, report)
                    emit(AgentEvent.VerifyReportReady(report))
                    if (!report.ok) {
                        verifyRetries++
                        val issueText = report.issues.joinToString("\n") { "- ${it.path}${it.line?.let { l -> ":$l" }.orEmpty()}: ${it.message}" }
                        llmMessages.add(LlmMessage(LlmRole.ASSISTANT, stepText.toString()))
                        llmMessages.add(LlmMessage(LlmRole.USER, "[VERIFY FAIL]\n$issueText\nHataları patch_file ile düzelt ve tekrar özetle."))
                        continue
                    }
                }
                emit(AgentEvent.Done(fullText.toString(), fullThinking.toString().ifBlank { null }, attachments.toList(), totalInputTokens, totalOutputTokens, totalCachedTokens, collectedSources.values.take(8), toolTraces.toList(), totalMaskedSavedChars / 4, workspaceMutated))
                return@flow
            }

            llmMessages.add(LlmMessage(LlmRole.ASSISTANT, stepText.toString(), thinkingText = stepThinking.toString().ifBlank { null }, toolCalls = pendingCalls.toList()))
            val outcome = executor.executeCalls(
                step, pendingCalls, currentPhase, runConfig.agentModeEnabled, currentSettings.webSearchEnabled,
                llmMessages, toolTraces, collectedSources, attachments, toolStepMap, toolCallIndex, failedCallKeys
            ) { emit(it) }
            if (outcome.workspaceMutated) { workspaceMutated = true; mutatedPaths.addAll(outcome.mutatedPaths) }
            if (outcome.verifyRequested && workspaceVerifier != null && runConfig.agentModeEnabled) {
                currentPhase = AgentPhase.VERIFY
                agentTaskStore?.setPhase(runConfig.conversationId, AgentPhase.VERIFY)
                emit(AgentEvent.PhaseChanged(AgentPhase.VERIFY, resolvedProfile))
                val rep = workspaceVerifier.verifyWorkspace(wsId, mutatedPaths.toList())
                agentTaskStore?.setVerifyReport(runConfig.conversationId, rep)
                emit(AgentEvent.VerifyReportReady(rep))
                llmMessages.add(LlmMessage(LlmRole.USER, "[VERIFY ${if (rep.ok) "PASS" else "FAIL"}] ${rep.summary}\n${rep.issues.joinToString("\n") { "- ${it.path}: ${it.message}" }}"))
            }
            if (outcome.stopByLoopGuard) break
            if (stepText.isNotEmpty()) { fullText.append("\n\n"); emit(AgentEvent.TextDelta("\n\n")) }
        }

        emit(AgentEvent.Done(fullText.toString().ifBlank { "Maksimum araç adımı sayısına ulaşıldı." }, fullThinking.toString().ifBlank { null }, attachments.toList(), totalInputTokens, totalOutputTokens, totalCachedTokens, collectedSources.values.take(8), toolTraces.toList(), totalMaskedSavedChars / 4, workspaceMutated))
    }.flowOn(Dispatchers.IO)

    private fun clientFor(provider: ProviderId): LlmProviderClient = when (provider) {
        ProviderId.GEMINI -> geminiClient
        ProviderId.ANTHROPIC -> anthropicClient
        ProviderId.OPENAI, ProviderId.DEEPSEEK, ProviderId.OPENROUTER, ProviderId.GROQ, ProviderId.HUGGINGFACE, ProviderId.CLOUDFLARE -> openAiCompatClient
    }

    private companion object {
        const val MAX_CHAT_STEPS = 8
        const val MAX_AGENT_STEPS = 14
        const val MAX_VERIFY_RETRIES = 2
        const val MAX_TRANSIENT_RETRIES = 3
        val RETRY_DELAYS_MS = longArrayOf(1200L, 2500L, 4500L)
    }
}
