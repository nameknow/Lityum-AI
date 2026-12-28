package com.lityum.ai.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

class ChatRepository(
    private val storage: AppStorage,
    private val memoryDatabase: MemoryDatabase? = null
) {
    private val lock = Any()
    private val _conversations = MutableStateFlow(loadInitialConversations())
    val conversations: StateFlow<List<Conversation>> = _conversations.asStateFlow()

    private val _activeConversationId = MutableStateFlow(resolveInitialActiveId(_conversations.value))
    val activeConversationId: StateFlow<String> = _activeConversationId.asStateFlow()

    init {
        runCatching { memoryDatabase?.syncConversationsIfEmpty(_conversations.value) }
    }

    private fun loadInitialConversations(): List<Conversation> {
        val existing = storage.loadConversations()
        if (existing.isNotEmpty()) return existing
        val welcome = Conversation(
            id = UUID.randomUUID().toString(),
            title = DEFAULT_TITLE
        )
        storage.saveConversations(listOf(welcome))
        return listOf(welcome)
    }

    private fun resolveInitialActiveId(list: List<Conversation>): String {
        val savedId = storage.settings.value.activeConversationId
        val chosen = list.firstOrNull { it.id == savedId }?.id ?: list.first().id
        storage.updateSettings { it.copy(activeConversationId = chosen) }
        return chosen
    }

    fun createConversation(): Conversation {
        synchronized(lock) {
            val fresh = Conversation(
                id = UUID.randomUUID().toString(),
                title = DEFAULT_TITLE
            )
            val updated = listOf(fresh) + _conversations.value
            persist(updated, fresh.id)
            return fresh
        }
    }

    fun selectConversation(id: String) {
        synchronized(lock) {
            if (_conversations.value.none { it.id == id }) return
            _activeConversationId.value = id
            storage.updateSettings { it.copy(activeConversationId = id) }
        }
    }

    fun deleteConversation(id: String) {
        synchronized(lock) {
            val remaining = _conversations.value.filterNot { it.id == id }
            if (remaining.isEmpty()) {
                val fresh = Conversation(
                    id = UUID.randomUUID().toString(),
                    title = DEFAULT_TITLE
                )
                persist(listOf(fresh), fresh.id)
            } else {
                val nextActive = if (_activeConversationId.value == id) {
                    remaining.first().id
                } else {
                    _activeConversationId.value
                }
                persist(remaining, nextActive)
            }
            runCatching { memoryDatabase?.deleteConversationIndex(id) }
        }
    }

    fun getConversation(id: String): Conversation? =
        _conversations.value.firstOrNull { it.id == id }

    fun messagesFor(conversationId: String): List<ChatMessage> =
        getConversation(conversationId)?.messages.orEmpty()

    fun appendMessage(conversationId: String, message: ChatMessage) {
        synchronized(lock) {
            val now = System.currentTimeMillis()
            var targetTitle = DEFAULT_TITLE
            val updated = _conversations.value.map { convo ->
                if (convo.id != conversationId) {
                    convo
                } else {
                    val newTitle = if (convo.title == DEFAULT_TITLE &&
                        message.role == MessageRole.USER &&
                        message.text.isNotBlank()
                    ) {
                        summarizeTitle(message.text)
                    } else {
                        convo.title
                    }
                    targetTitle = newTitle
                    convo.copy(
                        title = newTitle,
                        messages = convo.messages + message,
                        updatedAtMs = now
                    )
                }
            }.sortedByDescending { it.updatedAtMs }
            persist(updated, _activeConversationId.value)
            if (!message.isError && message.text.isNotBlank()) {
                runCatching {
                    memoryDatabase?.indexMessage(
                        conversationId = conversationId,
                        conversationTitle = targetTitle,
                        message = message
                    )
                }
            }
        }
    }

    fun updateMessage(
        conversationId: String,
        messageId: String,
        persistToDisk: Boolean = true,
        transform: (ChatMessage) -> ChatMessage
    ) {
        synchronized(lock) {
            var updatedMsg: ChatMessage? = null
            var convoTitle = DEFAULT_TITLE
            val updated = _conversations.value.map { convo ->
                if (convo.id != conversationId) {
                    convo
                } else {
                    convoTitle = convo.title
                    convo.copy(
                        messages = convo.messages.map { msg ->
                            if (msg.id == messageId) transform(msg).also { updatedMsg = it } else msg
                        },
                        updatedAtMs = System.currentTimeMillis()
                    )
                }
            }
            _conversations.value = updated
            if (persistToDisk) {
                storage.saveConversations(updated)
                val finalMsg = updatedMsg
                if (finalMsg != null && !finalMsg.isError && finalMsg.text.isNotBlank()) {
                    runCatching {
                        memoryDatabase?.indexMessage(
                            conversationId = conversationId,
                            conversationTitle = convoTitle,
                            message = finalMsg
                        )
                    }
                }
            }
        }
    }

    fun truncateFromMessage(
        conversationId: String,
        messageId: String,
        includeTarget: Boolean = true
    ): List<ChatMessage> {
        synchronized(lock) {
            var result: List<ChatMessage> = emptyList()
            val updated = _conversations.value.map { convo ->
                if (convo.id != conversationId) {
                    convo
                } else {
                    val idx = convo.messages.indexOfFirst { it.id == messageId }
                    val kept = if (idx < 0) {
                        convo.messages
                    } else if (includeTarget) {
                        convo.messages.take(idx)
                    } else {
                        convo.messages.take(idx + 1)
                    }
                    result = kept
                    convo.copy(messages = kept, updatedAtMs = System.currentTimeMillis())
                }
            }
            _conversations.value = updated
            storage.saveConversations(updated)
            return result
        }
    }

    fun replaceMessageAndTruncateAfter(
        conversationId: String,
        messageId: String,
        newText: String
    ): List<ChatMessage> {
        synchronized(lock) {
            var result: List<ChatMessage> = emptyList()
            val updated = _conversations.value.map { convo ->
                if (convo.id != conversationId) {
                    convo
                } else {
                    val idx = convo.messages.indexOfFirst { it.id == messageId }
                    if (idx < 0) {
                        result = convo.messages
                        convo
                    } else {
                        val kept = convo.messages.take(idx + 1).mapIndexed { i, msg ->
                            if (i == idx) msg.copy(text = newText) else msg
                        }
                        val title = if (idx == 0 && kept.first().role == MessageRole.USER && newText.isNotBlank()) {
                            summarizeTitle(newText)
                        } else {
                            convo.title
                        }
                        result = kept
                        convo.copy(title = title, messages = kept, updatedAtMs = System.currentTimeMillis())
                    }
                }
            }
            _conversations.value = updated
            storage.saveConversations(updated)
            return result
        }
    }

    fun applyCompaction(
        conversationId: String,
        anchorSummary: String,
        compactedUpToMessageId: String
    ) {
        synchronized(lock) {
            val updated = _conversations.value.map { convo ->
                if (convo.id != conversationId) convo
                else convo.copy(
                    anchorSummary = anchorSummary,
                    compactedUpToMessageId = compactedUpToMessageId,
                    updatedAtMs = System.currentTimeMillis()
                )
            }
            _conversations.value = updated
            storage.saveConversations(updated)
        }
    }

    fun toggleAttachmentPin(
        conversationId: String,
        messageId: String,
        localPath: String
    ) {
        synchronized(lock) {
            val updated = _conversations.value.map { convo ->
                if (convo.id != conversationId) convo
                else convo.copy(
                    messages = convo.messages.map { msg ->
                        if (msg.id != messageId) msg
                        else msg.copy(
                            attachments = msg.attachments.map { att ->
                                if (att.localPath == localPath) att.copy(isPinned = !att.isPinned) else att
                            }
                        )
                    }
                )
            }
            _conversations.value = updated
            storage.saveConversations(updated)
        }
    }

    fun updateConversationAgentConfig(
        conversationId: String,
        agentModeEnabled: Boolean? = null,
        agentProfile: AgentProfile? = null,
        workspaceId: String? = null
    ) {
        synchronized(lock) {
            val updated = _conversations.value.map { convo ->
                if (convo.id != conversationId) convo
                else convo.copy(
                    agentModeEnabled = agentModeEnabled ?: convo.agentModeEnabled,
                    agentProfile = agentProfile ?: convo.agentProfile,
                    workspaceId = workspaceId ?: convo.workspaceId
                )
            }
            _conversations.value = updated
            storage.saveConversations(updated)
        }
    }

    fun flush() {
        synchronized(lock) {
            storage.saveConversations(_conversations.value)
        }
    }

    private fun summarizeTitle(text: String): String {
        val cleaned = text.trim().replace(Regex("\\s+"), " ")
        return if (cleaned.length <= 38) cleaned else cleaned.take(35).trimEnd() + "..."
    }

    private fun persist(list: List<Conversation>, activeId: String) {
        _conversations.value = list
        _activeConversationId.value = activeId
        storage.saveConversations(list)
        storage.updateSettings { it.copy(activeConversationId = activeId) }
    }

    companion object {
        const val DEFAULT_TITLE = "Yeni Sohbet"
    }
}
