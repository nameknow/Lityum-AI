package com.lityum.ai.overlay

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.lityum.ai.AppContainer
import com.lityum.ai.ai.AgentEvent
import com.lityum.ai.components.SpeechInputHelper
import com.lityum.ai.data.ApiProfile
import com.lityum.ai.data.ChatAttachment
import com.lityum.ai.data.ChatMessage
import com.lityum.ai.data.MessageRole
import com.lityum.ai.data.ProviderId
import com.lityum.ai.data.ThinkingEffort
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class OverlayUiState(
    val isMinimized: Boolean = false,
    val inputText: String = "",
    val isListening: Boolean = false,
    val isStreaming: Boolean = false,
    val thinkingEnabled: Boolean = false,
    val streamingText: String = "",
    val streamingThinking: String = "",
    val toolStatus: String? = null,
    val errorText: String? = null,
    val generatedImagePath: String? = null,
    val conversationId: String? = null,
    val lastModelLabel: String? = null,
    val lastProvider: ProviderId? = null,
    val lastInputTokens: Int = 0,
    val lastOutputTokens: Int = 0
)

class OverlayController(
    private val context: Context,
    private val container: AppContainer,
    private val onMinimizedChanged: (Boolean) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(OverlayUiState())
    val state: StateFlow<OverlayUiState> = _state.asStateFlow()

    val profiles: StateFlow<List<ApiProfile>> = container.storage.profiles
    private var activeJob: Job? = null

    private val speechHelper = SpeechInputHelper(
        context = context,
        onPartialText = { partial -> _state.update { it.copy(inputText = partial) } },
        onFinalText = { final ->
            _state.update { it.copy(inputText = final) }
            if (final.isNotBlank()) sendPrompt()
        },
        onListeningChanged = { listening -> _state.update { it.copy(isListening = listening) } },
        onError = { err -> _state.update { it.copy(errorText = err) } }
    )

    fun activeProfile(): ApiProfile? = container.storage.activeProfile()

    fun cycleProfile() {
        val list = container.storage.profiles.value
        if (list.size <= 1) return
        val currentId = activeProfile()?.id
        val currentIdx = list.indexOfFirst { it.id == currentId }
        val next = list[(currentIdx + 1) % list.size]
        container.storage.selectActiveProfile(next.id)
    }

    fun updateInput(text: String) {
        _state.update { it.copy(inputText = text, errorText = null) }
    }

    fun setMinimized(minimized: Boolean) {
        _state.update { it.copy(isMinimized = minimized) }
        onMinimizedChanged(minimized)
    }

    fun toggleVoiceInput() {
        if (_state.value.isListening) {
            speechHelper.stopListening()
            return
        }
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            _state.update { it.copy(errorText = "Sesli giriş için mikrofon iznini uygulamadan verin.") }
            return
        }
        _state.update { it.copy(errorText = null, isMinimized = false) }
        onMinimizedChanged(false)
        speechHelper.startListening()
    }

    fun stopStreaming() {
        activeJob?.cancel()
        activeJob = null
        _state.update { it.copy(isStreaming = false, toolStatus = null) }
    }

    fun sendPrompt() {
        val prompt = _state.value.inputText.trim()
        if (prompt.isEmpty()) return
        val profile = activeProfile() ?: run {
            _state.update { it.copy(errorText = "Lütfen önce uygulamadan bir API profili ekleyin.") }
            return
        }

        val convoId = _state.value.conversationId ?: container.chatRepository.createConversation().id
        val modelDisplayName = profile.label.ifBlank { profile.modelId }
        val isThinkingOn = container.storage.settings.value.thinkingEffort != ThinkingEffort.OFF

        val userMsg = ChatMessage(
            id = UUID.randomUUID().toString(),
            role = MessageRole.USER,
            text = prompt
        )
        container.chatRepository.appendMessage(convoId, userMsg)
        val history = container.chatRepository.messagesFor(convoId)
        val assistantId = UUID.randomUUID().toString()
        container.chatRepository.appendMessage(
            convoId,
            ChatMessage(
                id = assistantId,
                role = MessageRole.ASSISTANT,
                text = "",
                modelLabel = modelDisplayName,
                provider = profile.provider
            )
        )

        _state.update {
            it.copy(
                conversationId = convoId,
                inputText = "",
                isStreaming = true,
                thinkingEnabled = isThinkingOn,
                streamingText = "",
                streamingThinking = "",
                toolStatus = null,
                errorText = null,
                generatedImagePath = null,
                lastModelLabel = modelDisplayName,
                lastProvider = profile.provider,
                lastInputTokens = 0,
                lastOutputTokens = 0
            )
        }

        activeJob?.cancel()
        activeJob = scope.launch {
            val txtBuf = StringBuilder()
            val thinkBuf = StringBuilder()
            val atts = mutableListOf<ChatAttachment>()
            try {
                container.agentLoop.runTurn(profile, history).collect { event ->
                    when (event) {
                        is AgentEvent.ThinkingDelta -> {
                            thinkBuf.append(event.text)
                            _state.update { it.copy(streamingThinking = thinkBuf.toString()) }
                            container.chatRepository.updateMessage(convoId, assistantId, persistToDisk = false) {
                                it.copy(thinkingText = thinkBuf.toString())
                            }
                        }
                        is AgentEvent.TextDelta -> {
                            txtBuf.append(event.text)
                            _state.update { it.copy(streamingText = txtBuf.toString(), toolStatus = null) }
                            container.chatRepository.updateMessage(convoId, assistantId, persistToDisk = false) {
                                it.copy(text = txtBuf.toString())
                            }
                        }
                        is AgentEvent.ToolProgress -> {
                            _state.update { it.copy(toolStatus = event.status) }
                        }
                        is AgentEvent.ImageAttached -> {
                            atts.add(event.attachment)
                            _state.update { it.copy(generatedImagePath = event.attachment.localPath) }
                            container.chatRepository.updateMessage(convoId, assistantId, persistToDisk = true) {
                                it.copy(attachments = atts.toList())
                            }
                        }
                        is AgentEvent.Done -> {
                            container.chatRepository.updateMessage(convoId, assistantId, persistToDisk = true) {
                                it.copy(
                                    text = event.finalText,
                                    thinkingText = event.finalThinking,
                                    attachments = event.attachments,
                                    modelLabel = modelDisplayName,
                                    provider = profile.provider,
                                    inputTokens = event.inputTokens.takeIf { n -> n > 0 },
                                    outputTokens = event.outputTokens.takeIf { n -> n > 0 },
                                    cachedTokens = event.cachedTokens.takeIf { n -> n > 0 }
                                )
                            }
                            _state.update {
                                it.copy(
                                    streamingText = event.finalText,
                                    streamingThinking = event.finalThinking.orEmpty(),
                                    isStreaming = false,
                                    toolStatus = null,
                                    lastInputTokens = event.inputTokens,
                                    lastOutputTokens = event.outputTokens
                                )
                            }
                        }
                        is AgentEvent.Error -> {
                            container.chatRepository.updateMessage(convoId, assistantId, persistToDisk = true) {
                                it.copy(text = event.message, isError = true)
                            }
                            _state.update {
                                it.copy(errorText = event.message, isStreaming = false, toolStatus = null)
                            }
                        }
                    }
                }
            } catch (_: CancellationException) {
                container.chatRepository.flush()
            } finally {
                _state.update { it.copy(isStreaming = false, toolStatus = null) }
                activeJob = null
            }
        }
    }

    fun destroy() {
        stopStreaming()
        speechHelper.destroy()
        scope.cancel()
    }
}
