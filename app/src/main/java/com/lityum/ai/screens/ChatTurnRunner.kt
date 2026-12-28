package com.lityum.ai.screens

import android.os.SystemClock
import com.lityum.ai.AppContainer
import com.lityum.ai.ai.AgentEvent
import com.lityum.ai.data.ApiProfile
import com.lityum.ai.data.ChatAttachment
import com.lityum.ai.data.ChatMessage
import com.lityum.ai.data.LityumSkill
import com.lityum.ai.data.MessageRole
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.UUID

private const val STREAM_UI_FLUSH_MS = 40L

internal fun launchAssistantTurn(
    scope: CoroutineScope,
    container: AppContainer,
    convoId: String,
    profile: ApiProfile,
    historySnapshot: List<ChatMessage>,
    activeSlashSkill: LityumSkill? = null,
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
        var lastUiFlushAt = 0L
        var dirtyText = false
        var dirtyThinking = false

        fun flushUiIfNeeded(force: Boolean) {
            if (!dirtyText && !dirtyThinking) return
            val now = SystemClock.uptimeMillis()
            if (!force && (now - lastUiFlushAt) < STREAM_UI_FLUSH_MS) return
            lastUiFlushAt = now
            val nextText = if (dirtyText) txtBuf.toString() else null
            val nextThinking = if (dirtyThinking) thinkBuf.toString() else null
            dirtyText = false
            dirtyThinking = false
            container.chatRepository.updateMessage(convoId, assistantId, persistToDisk = false) { msg ->
                msg.copy(
                    text = nextText ?: msg.text,
                    thinkingText = nextThinking ?: msg.thinkingText
                )
            }
        }

        try {
            container.agentLoop.runTurn(profile, historySnapshot, activeSlashSkill).collect { ev ->
                when (ev) {
                    is AgentEvent.ThinkingDelta -> {
                        val isFirst = thinkBuf.isEmpty()
                        thinkBuf.append(ev.text)
                        dirtyThinking = true
                        flushUiIfNeeded(force = isFirst)
                    }
                    is AgentEvent.TextDelta -> {
                        val isFirst = txtBuf.isEmpty()
                        onToolStatus(null)
                        txtBuf.append(ev.text)
                        dirtyText = true
                        flushUiIfNeeded(force = isFirst)
                    }
                    is AgentEvent.ToolProgress -> {
                        flushUiIfNeeded(force = true)
                        onToolStatus(ev.status)
                    }
                    is AgentEvent.ImageAttached -> {
                        flushUiIfNeeded(force = true)
                        genAtts.add(ev.attachment)
                        container.chatRepository.updateMessage(convoId, assistantId, persistToDisk = true) {
                            it.copy(attachments = genAtts.toList())
                        }
                    }
                    is AgentEvent.WebSourcesFound -> {
                        flushUiIfNeeded(force = true)
                        container.chatRepository.updateMessage(convoId, assistantId, persistToDisk = false) {
                            it.copy(webSources = ev.sources)
                        }
                    }
                    is AgentEvent.Done -> {
                        dirtyText = false
                        dirtyThinking = false
                        container.chatRepository.updateMessage(convoId, assistantId, persistToDisk = true) {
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
                                webSources = ev.webSources.ifEmpty { it.webSources },
                                toolTraces = ev.toolTraces
                            )
                        }
                    }
                    is AgentEvent.Error -> {
                        dirtyText = false
                        dirtyThinking = false
                        container.chatRepository.updateMessage(convoId, assistantId, persistToDisk = true) {
                            it.copy(text = ev.message, isError = true)
                        }
                    }
                }
            }
        } catch (_: CancellationException) {
            flushUiIfNeeded(force = true)
            container.chatRepository.flush()
        } finally {
            container.resolveMcpApproval(false)
            onStreamingChanged(null)
            onToolStatus(null)
            onFinished()
        }
    }
}
