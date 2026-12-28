package com.lityum.ai.ai

import com.lityum.ai.data.ApiProfile
import com.lityum.ai.data.AppStorage
import com.lityum.ai.data.ChatAttachment
import com.lityum.ai.data.ChatMessage
import com.lityum.ai.data.LityumSkill
import com.lityum.ai.data.MemoryDatabase
import com.lityum.ai.data.MemoryQuerySanitizer
import com.lityum.ai.data.ModuleRepository
import com.lityum.ai.data.ModuleValidator
import com.lityum.ai.data.ProviderId
import com.lityum.ai.data.SkillRepository
import com.lityum.ai.data.ToolTraceItem
import com.lityum.ai.data.WebSource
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

sealed interface AgentEvent {
    data class ThinkingDelta(val text: String) : AgentEvent
    data class TextDelta(val text: String) : AgentEvent
    data class ToolProgress(val toolName: String, val status: String) : AgentEvent
    data class ImageAttached(val attachment: ChatAttachment) : AgentEvent
    data class WebSourcesFound(val sources: List<WebSource>) : AgentEvent
    data class Done(
        val finalText: String,
        val finalThinking: String?,
        val attachments: List<ChatAttachment>,
        val inputTokens: Int = 0,
        val outputTokens: Int = 0,
        val cachedTokens: Int = 0,
        val webSources: List<WebSource> = emptyList(),
        val toolTraces: List<ToolTraceItem> = emptyList()
    ) : AgentEvent
    data class Error(val message: String) : AgentEvent
}

class AgentLoop(
    private val storage: AppStorage,
    private val geminiClient: GeminiClient,
    private val anthropicClient: AnthropicClient,
    private val openAiCompatClient: OpenAiCompatClient,
    private val tools: Map<String, LityumTool>,
    private val skillRepository: SkillRepository,
    private val memoryDatabase: MemoryDatabase,
    private val mcpRepository: McpRepository,
    private val moduleRepository: ModuleRepository
) {
    fun runTurn(
        profile: ApiProfile,
        history: List<ChatMessage>,
        activeSlashSkill: LityumSkill? = null
    ): Flow<AgentEvent> = flow {
        val apiKey = storage.readProfileKey(profile.id)
        if (apiKey.isNullOrBlank()) {
            emit(AgentEvent.Error("${profile.provider.displayName} (${profile.label}) için API anahtarı bulunamadı. API sekmesinden ekleyin."))
            return@flow
        }

        val currentSettings = storage.settings.value
        val imgCfg = storage.imageConfig.value
        val imageApiReady = imgCfg.hasKey &&
            (imgCfg.provider != ProviderId.CLOUDFLARE || imgCfg.accountId.isNotBlank())
        val enabledMcp = mcpRepository.enabledServers()
        val enabledModules = moduleRepository.enabledModules()
        val client = clientFor(profile.provider)
        val staticPrefix = PromptCacheBuilder.buildStaticSystemPrefix()
        val memoryIndex = MemoryQuerySanitizer.formatPromptIndex(memoryDatabase.activeMemories.value)
        val mcpIndex = McpProtocolHelper.formatCompactPromptIndex(enabledMcp)
        val modulesIndex = ModuleValidator.formatPromptIndex(enabledModules)
        val dynamicSuffix = PromptCacheBuilder.buildDynamicContextSuffix(
            customMemory = currentSettings.customMemory,
            enabledSkills = skillRepository.autoModelSkills(),
            activeSlashSkill = activeSlashSkill,
            memoryIndex = memoryIndex,
            mcpIndex = mcpIndex,
            modulesIndex = modulesIndex
        )
        val toolSpecs = PromptCacheBuilder.buildCompactToolSpecs(
            webSearchEnabled = currentSettings.webSearchEnabled,
            imageApiReady = imageApiReady,
            mcpEnabled = enabledMcp.isNotEmpty(),
            modulesEnabled = enabledModules.isNotEmpty()
        )
        val llmMessages = AgentHistoryBuilder.convertHistory(history).toMutableList()

        val fullText = StringBuilder()
        val fullThinking = StringBuilder()
        val attachments = mutableListOf<ChatAttachment>()
        val collectedSources = LinkedHashMap<String, WebSource>()
        val toolTraces = mutableListOf<ToolTraceItem>()
        val failedCallKeys = mutableSetOf<String>()
        var totalInputTokens = 0
        var totalOutputTokens = 0
        var totalCachedTokens = 0

        for (step in 1..MAX_STEPS) {
            val stepText = StringBuilder()
            val stepThinking = StringBuilder()
            val pendingCalls = mutableListOf<ToolInvocation>()
            var streamError: String? = null
            var stepInput = 0
            var stepOutput = 0
            var stepCached = 0

            val request = LlmRequest(
                provider = profile.provider,
                apiKey = apiKey,
                modelId = profile.modelId,
                staticSystemPrefix = staticPrefix,
                dynamicContextSuffix = dynamicSuffix,
                messages = llmMessages.toList(),
                tools = toolSpecs,
                thinkingEffort = currentSettings.thinkingEffort
            )

            for (attempt in 0..MAX_TRANSIENT_RETRIES) {
                streamError = null
                var streamErrorCode: Int? = null
                var emittedAnything = false
                try {
                    client.stream(request).collect { event ->
                        when (event) {
                            is LlmStreamEvent.ThinkingDelta -> {
                                emittedAnything = true
                                stepThinking.append(event.text)
                                fullThinking.append(event.text)
                                emit(AgentEvent.ThinkingDelta(event.text))
                            }
                            is LlmStreamEvent.TextDelta -> {
                                emittedAnything = true
                                stepText.append(event.text)
                                fullText.append(event.text)
                                emit(AgentEvent.TextDelta(event.text))
                            }
                            is LlmStreamEvent.ToolCallReady -> {
                                emittedAnything = true
                                pendingCalls.add(event.invocation)
                            }
                            is LlmStreamEvent.InlineImageReceived -> {
                                emittedAnything = true
                                val saved = storage.saveImageBytes(event.bytes, event.mimeType, prefix = "gem_inline")
                                val attachment = ChatAttachment(saved.absolutePath, event.mimeType, isAiGenerated = true)
                                attachments.add(attachment)
                                emit(AgentEvent.ImageAttached(attachment))
                            }
                            is LlmStreamEvent.UsageInfo -> {
                                stepInput = maxOf(stepInput, event.inputTokens)
                                stepOutput = maxOf(stepOutput, event.outputTokens)
                                stepCached = maxOf(stepCached, event.cachedInputTokens)
                            }
                            is LlmStreamEvent.Completed -> Unit
                            is LlmStreamEvent.Error -> {
                                streamError = event.message
                                streamErrorCode = event.httpCode
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    streamError = e.message ?: "Bilinmeyen akış hatası."
                    streamErrorCode = (e as? LlmHttpException)?.code
                }

                val canRetry = streamError != null &&
                    !emittedAnything &&
                    attempt < MAX_TRANSIENT_RETRIES &&
                    isRetryableStreamError(streamErrorCode, streamError)
                if (!canRetry) break

                val nextTry = attempt + 1
                emit(AgentEvent.ToolProgress("retry", "Sunucu yoğun, yeniden deneniyor ($nextTry/$MAX_TRANSIENT_RETRIES)..."))
                delay(RETRY_DELAYS_MS[attempt])
            }

            totalInputTokens += stepInput
            totalOutputTokens += stepOutput
            totalCachedTokens += stepCached

            if (streamError != null) {
                emit(AgentEvent.Error(streamError!!))
                return@flow
            }

            if (pendingCalls.isEmpty()) {
                emit(
                    AgentEvent.Done(
                        finalText = fullText.toString(),
                        finalThinking = fullThinking.toString().ifBlank { null },
                        attachments = attachments.toList(),
                        inputTokens = totalInputTokens,
                        outputTokens = totalOutputTokens,
                        cachedTokens = totalCachedTokens,
                        webSources = collectedSources.values.take(8),
                        toolTraces = toolTraces.toList()
                    )
                )
                return@flow
            }

            llmMessages.add(
                LlmMessage(
                    role = LlmRole.ASSISTANT,
                    text = stepText.toString(),
                    thinkingText = stepThinking.toString().ifBlank { null },
                    toolCalls = pendingCalls.toList()
                )
            )

            for (call in pendingCalls) {
                if (call.name == "load_tool_guide") {
                    emit(AgentEvent.ToolProgress(call.name, "Araç kılavuzu yükleniyor..."))
                    val guideText = AgentHistoryBuilder.resolveToolGuide(call.argumentsJson, tools)
                    toolTraces.add(ToolTraceItem(call.name, "kılavuz: ${call.argumentsJson.take(60)}"))
                    llmMessages.add(LlmMessage(LlmRole.TOOL, guideText, toolCallId = call.id, toolName = call.name))
                    continue
                }

                if (call.name == "web_search" && !currentSettings.webSearchEnabled) {
                    llmMessages.add(LlmMessage(LlmRole.TOOL, "Web araması kullanıcı tarafından kapatıldı.", toolCallId = call.id, toolName = call.name))
                    continue
                }

                val callKey = "${call.name}:${call.argumentsJson.trim()}"
                if (callKey in failedCallKeys) {
                    val hint = "Bu araç çağrısı aynı parametrelerle az önce başarısız oldu. Parametreleri değiştir veya önce action=\"describe\" ile şemayı kontrol et."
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

                emit(AgentEvent.ToolProgress(call.name, AgentHistoryBuilder.toolLabel(call.name)))
                val result = runCatching { tool.execute(call.argumentsJson) }.getOrElse { err ->
                    failedCallKeys.add(callKey)
                    emit(AgentEvent.ToolProgress(call.name, "Araç hatası"))
                    toolTraces.add(ToolTraceItem(call.name, "${call.name}: ${err.message?.take(80) ?: "hata"}", isError = true))
                    llmMessages.add(LlmMessage(LlmRole.TOOL, "Araç çalıştırma hatası: ${err.message}", toolCallId = call.id, toolName = call.name))
                    continue
                }

                if (result.isError) failedCallKeys.add(callKey)
                val firstLine = result.output.lineSequence().firstOrNull().orEmpty().take(90)
                val traceSummary = "${call.name}: $firstLine"
                toolTraces.add(ToolTraceItem(call.name, traceSummary, isError = result.isError))

                if (result.webSources.isNotEmpty()) {
                    result.webSources.forEach { src -> collectedSources.putIfAbsent(src.url, src) }
                    emit(AgentEvent.WebSourcesFound(collectedSources.values.take(8)))
                }
                result.generatedImagePath?.let { path ->
                    val att = ChatAttachment(localPath = path, mimeType = AgentHistoryBuilder.mimeForPath(path), isAiGenerated = true)
                    attachments.add(att)
                    emit(AgentEvent.ImageAttached(att))
                }
                llmMessages.add(LlmMessage(LlmRole.TOOL, result.output, toolCallId = call.id, toolName = call.name))
            }

            if (stepText.isNotEmpty()) {
                fullText.append("\n\n")
                emit(AgentEvent.TextDelta("\n\n"))
            }
        }

        emit(
            AgentEvent.Done(
                finalText = fullText.toString().ifBlank { "Maksimum araç adımı sayısına ulaşıldı." },
                finalThinking = fullThinking.toString().ifBlank { null },
                attachments = attachments.toList(),
                inputTokens = totalInputTokens,
                outputTokens = totalOutputTokens,
                cachedTokens = totalCachedTokens,
                webSources = collectedSources.values.take(8),
                toolTraces = toolTraces.toList()
            )
        )
    }.flowOn(Dispatchers.IO)

    private fun clientFor(provider: ProviderId): LlmProviderClient = when (provider) {
        ProviderId.GEMINI -> geminiClient
        ProviderId.ANTHROPIC -> anthropicClient
        ProviderId.OPENAI, ProviderId.DEEPSEEK, ProviderId.OPENROUTER, ProviderId.GROQ, ProviderId.HUGGINGFACE, ProviderId.CLOUDFLARE ->
            openAiCompatClient
    }

    private companion object {
        const val MAX_STEPS = 8
        const val MAX_TRANSIENT_RETRIES = 3
        val RETRY_DELAYS_MS = longArrayOf(1200L, 2500L, 4500L)
    }
}
