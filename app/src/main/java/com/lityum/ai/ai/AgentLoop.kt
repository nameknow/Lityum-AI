package com.lityum.ai.ai

import com.lityum.ai.data.ApiProfile
import com.lityum.ai.data.AppStorage
import com.lityum.ai.data.ChatAttachment
import com.lityum.ai.data.ChatMessage
import com.lityum.ai.data.GeminiHandoffDraft
import com.lityum.ai.data.MessageRole
import com.lityum.ai.data.ProviderId
import com.lityum.ai.data.WebSource
import com.lityum.ai.tools.LityumTool
import com.lityum.ai.tools.ToolInvocation
import com.lityum.ai.tools.phone.LityumAccessibilityService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

sealed interface AgentEvent {
    data class ThinkingDelta(val text: String) : AgentEvent
    data class TextDelta(val text: String) : AgentEvent
    data class ToolProgress(val toolName: String, val status: String) : AgentEvent
    data class ImageAttached(val attachment: ChatAttachment) : AgentEvent
    data class WebSourcesFound(val sources: List<WebSource>) : AgentEvent
    data class GeminiHandoffReady(val draft: GeminiHandoffDraft) : AgentEvent
    data class Done(
        val finalText: String,
        val finalThinking: String?,
        val attachments: List<ChatAttachment>,
        val inputTokens: Int = 0,
        val outputTokens: Int = 0,
        val cachedTokens: Int = 0,
        val geminiHandoff: GeminiHandoffDraft? = null,
        val webSources: List<WebSource> = emptyList()
    ) : AgentEvent
    data class Error(val message: String) : AgentEvent
}

class AgentLoop(
    private val storage: AppStorage,
    private val geminiClient: GeminiClient,
    private val anthropicClient: AnthropicClient,
    private val openAiCompatClient: OpenAiCompatClient,
    private val tools: Map<String, LityumTool>
) {
    private val json = Json { ignoreUnknownKeys = true }

    fun runTurn(
        profile: ApiProfile,
        history: List<ChatMessage>
    ): Flow<AgentEvent> = flow {
        val apiKey = storage.readProfileKey(profile.id)
        if (apiKey.isNullOrBlank()) {
            emit(AgentEvent.Error("${profile.provider.displayName} (${profile.label}) için API anahtarı bulunamadı. API sekmesinden ekleyin."))
            return@flow
        }

        val currentSettings = storage.settings.value
        val client = clientFor(profile.provider)
        val staticPrefix = PromptCacheBuilder.buildStaticSystemPrefix()
        val dynamicSuffix = PromptCacheBuilder.buildDynamicContextSuffix(
            customMemory = currentSettings.customMemory,
            activeAppPackage = LityumAccessibilityService.currentPackageName.value
        )
        val toolSpecs = PromptCacheBuilder.buildCompactToolSpecs(
            webSearchEnabled = currentSettings.webSearchEnabled
        )
        val llmMessages = convertHistory(history).toMutableList()

        val fullText = StringBuilder()
        val fullThinking = StringBuilder()
        val attachments = mutableListOf<ChatAttachment>()
        val collectedSources = LinkedHashMap<String, WebSource>()
        var pendingGeminiHandoff: GeminiHandoffDraft? = null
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

            try {
                client.stream(request).collect { event ->
                    when (event) {
                        is LlmStreamEvent.ThinkingDelta -> {
                            stepThinking.append(event.text)
                            fullThinking.append(event.text)
                            emit(AgentEvent.ThinkingDelta(event.text))
                        }
                        is LlmStreamEvent.TextDelta -> {
                            stepText.append(event.text)
                            fullText.append(event.text)
                            emit(AgentEvent.TextDelta(event.text))
                        }
                        is LlmStreamEvent.ToolCallReady -> {
                            pendingCalls.add(event.invocation)
                        }
                        is LlmStreamEvent.InlineImageReceived -> {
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
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                streamError = e.message ?: "Bilinmeyen akış hatası."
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
                        geminiHandoff = pendingGeminiHandoff,
                        webSources = collectedSources.values.take(8)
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

            val visionFallbacks = mutableListOf<LlmImage>()
            for (call in pendingCalls) {
                if (call.name == "load_tool_guide") {
                    emit(AgentEvent.ToolProgress(call.name, "Araç kılavuzu yükleniyor..."))
                    val guideText = resolveToolGuide(call.argumentsJson)
                    llmMessages.add(
                        LlmMessage(
                            role = LlmRole.TOOL,
                            text = guideText,
                            toolCallId = call.id,
                            toolName = call.name
                        )
                    )
                    continue
                }

                if (call.name == "web_search" && !currentSettings.webSearchEnabled) {
                    llmMessages.add(
                        LlmMessage(
                            role = LlmRole.TOOL,
                            text = "Web araması kullanıcı tarafından kapatıldı.",
                            toolCallId = call.id,
                            toolName = call.name
                        )
                    )
                    continue
                }

                if (call.name == "gemini_bridge") {
                    val draft = parseGeminiDraft(call.argumentsJson)
                    if (draft == null) {
                        llmMessages.add(
                            LlmMessage(
                                role = LlmRole.TOOL,
                                text = "Hata: prompt boş olamaz.",
                                toolCallId = call.id,
                                toolName = call.name
                            )
                        )
                    } else {
                        pendingGeminiHandoff = draft
                        emit(AgentEvent.GeminiHandoffReady(draft))
                        llmMessages.add(
                            LlmMessage(
                                role = LlmRole.TOOL,
                                text = "Gemini onay kartı sohbet ekranında oluşturuldu. Kullanıcı 'Onayla ve Gönder' düğmesine bastığında Gemini uygulaması açılıp prompt gönderilecek. Şimdi kullanıcıya kısaca sor ve onaylamasını bekle.",
                                toolCallId = call.id,
                                toolName = call.name
                            )
                        )
                    }
                    continue
                }

                val tool = tools[call.name]
                if (tool == null) {
                    llmMessages.add(
                        LlmMessage(
                            role = LlmRole.TOOL,
                            text = "Hata: '${call.name}' adında bir araç bulunamadı.",
                            toolCallId = call.id,
                            toolName = call.name
                        )
                    )
                    continue
                }

                emit(AgentEvent.ToolProgress(call.name, toolLabel(call.name)))
                val result = runCatching { tool.execute(call.argumentsJson) }
                    .getOrElse { err ->
                        emit(AgentEvent.ToolProgress(call.name, "Araç hatası"))
                        llmMessages.add(
                            LlmMessage(
                                role = LlmRole.TOOL,
                                text = "Araç çalıştırma hatası: ${err.message}",
                                toolCallId = call.id,
                                toolName = call.name
                            )
                        )
                        continue
                    }

                if (result.webSources.isNotEmpty()) {
                    result.webSources.forEach { src -> collectedSources.putIfAbsent(src.url, src) }
                    emit(AgentEvent.WebSourcesFound(collectedSources.values.take(8)))
                }
                result.generatedImagePath?.let { path ->
                    val att = ChatAttachment(localPath = path, mimeType = mimeForPath(path), isAiGenerated = true)
                    attachments.add(att)
                    emit(AgentEvent.ImageAttached(att))
                }
                result.visionImagePath?.let { path ->
                    PromptCacheBuilder.encodeImageForLlm(path, maxDim = 512)?.let { img ->
                        visionFallbacks.add(img)
                    }
                }
                llmMessages.add(
                    LlmMessage(
                        role = LlmRole.TOOL,
                        text = result.output,
                        toolCallId = call.id,
                        toolName = call.name
                    )
                )
            }

            if (visionFallbacks.isNotEmpty()) {
                llmMessages.add(
                    LlmMessage(
                        role = LlmRole.USER,
                        text = "[Auto vision fallback screenshot attached because <3 interactive UI nodes were found. Inspect and choose the next phone_control action.]",
                        images = visionFallbacks
                    )
                )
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
                geminiHandoff = pendingGeminiHandoff,
                webSources = collectedSources.values.take(8)
            )
        )
    }.flowOn(Dispatchers.IO)

    private fun parseGeminiDraft(argsJson: String): GeminiHandoffDraft? {
        val obj = runCatching { json.parseToJsonElement(argsJson).jsonObject }.getOrNull() ?: return null
        val prompt = obj["prompt"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (prompt.isEmpty()) return null
        val mode = obj["target_mode"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val model = obj["target_model"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        return GeminiHandoffDraft(prompt = prompt, targetMode = mode, targetModel = model)
    }

    private fun resolveToolGuide(argsJson: String): String {
        val toolName = runCatching {
            json.parseToJsonElement(argsJson).jsonObject["tool_name"]?.jsonPrimitive?.contentOrNull
        }.getOrNull()?.trim().orEmpty()
        val tool = tools[toolName]
            ?: return "Bilinmeyen araç: '$toolName'. Mevcut araçlar: ${tools.keys.joinToString(", ")}"
        return tool.detailedGuide
    }

    private fun clientFor(provider: ProviderId): LlmProviderClient = when (provider) {
        ProviderId.GEMINI -> geminiClient
        ProviderId.ANTHROPIC -> anthropicClient
        ProviderId.OPENAI, ProviderId.DEEPSEEK, ProviderId.OPENROUTER, ProviderId.GROQ, ProviderId.HUGGINGFACE ->
            openAiCompatClient
    }

    private fun convertHistory(history: List<ChatMessage>): List<LlmMessage> =
        history.filterNot { it.isError }.mapNotNull { msg ->
            when (msg.role) {
                MessageRole.USER -> {
                    val encodedImages = msg.attachments.mapNotNull { att ->
                        PromptCacheBuilder.encodeImageForLlm(att.localPath, att.mimeType)
                    }
                    LlmMessage(role = LlmRole.USER, text = msg.text, images = encodedImages)
                }
                MessageRole.ASSISTANT -> {
                    if (msg.text.isBlank() && msg.attachments.isEmpty()) null
                    else LlmMessage(role = LlmRole.ASSISTANT, text = msg.text)
                }
                MessageRole.TOOL -> null
            }
        }

    private fun toolLabel(name: String): String = when (name) {
        "web_search" -> "Web'de aranıyor..."
        "generate_image" -> "Görsel oluşturuluyor..."
        "phone_control" -> "Ekran kontrol ediliyor..."
        "gemini_bridge" -> "Gemini promptu hazırlanıyor..."
        else -> "$name çalıştırılıyor..."
    }

    private fun mimeForPath(path: String): String = when {
        path.endsWith(".jpg", true) || path.endsWith(".jpeg", true) -> "image/jpeg"
        path.endsWith(".webp", true) -> "image/webp"
        else -> "image/png"
    }

    private companion object {
        const val MAX_STEPS = 8
    }
}
