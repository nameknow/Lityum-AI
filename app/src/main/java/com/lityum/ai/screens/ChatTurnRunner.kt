package com.lityum.ai.screens

import com.lityum.ai.AppContainer
import com.lityum.ai.ai.AgentEvent
import com.lityum.ai.data.ApiProfile
import com.lityum.ai.data.ChatAttachment
import com.lityum.ai.data.ChatMessage
import com.lityum.ai.data.MessageRole
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.UUID

internal fun launchAssistantTurn(
    scope: CoroutineScope,
    container: AppContainer,
    convoId: String,
    profile: ApiProfile,
    historySnapshot: List<ChatMessage>,
    onStreamingChanged: (String?) -> Unit,
    onToolStatus: (String?) -> Unit,
    onFinished: () -> Unit
): Job {
    val modelDisplayName = profile.label.ifBlank { profile.modelId }
    val assistantId = UUID.randomUUID().toString()
    container.chatRepository.appendMessage(
        convoId,
        ChatMessage(
            id = assistantId,
            role = MessageRole.ASSISTANT,
            text = "",
            modelLabel = modelDisplayName,
            modelId = profile.modelId,
            provider = profile.provider
        )
    )
    onStreamingChanged(assistantId)
    onToolStatus(null)

    return scope.launch {
        val txtBuf = StringBuilder()
        val thinkBuf = StringBuilder()
        val genAtts = mutableListOf<ChatAttachment>()
        try {
            container.agentLoop.runTurn(profile, historySnapshot).collect { ev ->
                when (ev) {
                    is AgentEvent.ThinkingDelta -> {
                        thinkBuf.append(ev.text)
                        container.chatRepository.updateMessage(convoId, assistantId, persistToDisk = false) {
                            it.copy(thinkingText = thinkBuf.toString())
                        }
                    }
                    is AgentEvent.TextDelta -> {
                        onToolStatus(null)
                        txtBuf.append(ev.text)
                        container.chatRepository.updateMessage(convoId, assistantId, persistToDisk = false) {
                            it.copy(text = txtBuf.toString())
                        }
                    }
                    is AgentEvent.ToolProgress -> onToolStatus(ev.status)
                    is AgentEvent.ImageAttached -> {
                        genAtts.add(ev.attachment)
                        container.chatRepository.updateMessage(convoId, assistantId, persistToDisk = true) {
                            it.copy(attachments = genAtts.toList())
                        }
                    }
                    is AgentEvent.WebSourcesFound -> {
                        container.chatRepository.updateMessage(convoId, assistantId, persistToDisk = false) {
                            it.copy(webSources = ev.sources)
                        }
                    }
                    is AgentEvent.GeminiHandoffReady -> {
                        container.chatRepository.updateMessage(convoId, assistantId, persistToDisk = true) {
                            it.copy(geminiHandoff = ev.draft)
                        }
                    }
                    is AgentEvent.Done -> container.chatRepository.updateMessage(convoId, assistantId, persistToDisk = true) {
                        it.copy(
                            text = ev.finalText,
                            thinkingText = ev.finalThinking,
                            attachments = ev.attachments,
                            modelLabel = modelDisplayName,
                            modelId = profile.modelId,
                            provider = profile.provider,
                            inputTokens = ev.inputTokens.takeIf { n -> n > 0 },
                            outputTokens = ev.outputTokens.takeIf { n -> n > 0 },
                            cachedTokens = ev.cachedTokens.takeIf { n -> n > 0 },
                            geminiHandoff = ev.geminiHandoff ?: it.geminiHandoff,
                            webSources = ev.webSources.ifEmpty { it.webSources }
                        )
                    }
                    is AgentEvent.Error -> container.chatRepository.updateMessage(convoId, assistantId, persistToDisk = true) {
                        it.copy(text = ev.message, isError = true)
                    }
                }
            }
        } catch (_: CancellationException) {
            container.chatRepository.flush()
        } finally {
            onStreamingChanged(null)
            onToolStatus(null)
            onFinished()
        }
    }
}

internal fun launchGeminiHandoff(
    scope: CoroutineScope,
    container: AppContainer,
    convoId: String,
    message: ChatMessage,
    onSendingChanged: (String?) -> Unit
) {
    val draft = message.geminiHandoff ?: return
    onSendingChanged(message.id)
    scope.launch {
        val result = container.geminiBridgeTool.executeDraft(draft)
        val nextStatus = if (result.isError) "FAILED" else "SENT"
        container.chatRepository.updateMessage(convoId, message.id, persistToDisk = true) {
            it.copy(geminiHandoff = draft.copy(status = nextStatus, resultNote = result.output))
        }
        onSendingChanged(null)
    }
}
