package com.lityum.ai.screens

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.lityum.ai.AppContainer
import com.lityum.ai.ai.AgentEvent
import com.lityum.ai.components.ImageViewerDialog
import com.lityum.ai.components.ModelPickerSheet
import com.lityum.ai.components.SpeechInputHelper
import com.lityum.ai.data.ChatAttachment
import com.lityum.ai.data.ChatMessage
import com.lityum.ai.data.MessageRole
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.UUID

@Composable
fun ChatScreen(
    container: AppContainer,
    onGoToApiTab: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val listState = rememberLazyListState()

    val profiles by container.storage.profiles.collectAsState()
    val settings by container.storage.settings.collectAsState()
    val conversations by container.chatRepository.conversations.collectAsState()
    val activeConvoId by container.chatRepository.activeConversationId.collectAsState()

    val activeProfile = profiles.firstOrNull { it.id == settings.activeProfileId }
        ?: profiles.firstOrNull { it.isDefault }
        ?: profiles.firstOrNull()
    val activeMessages = conversations.firstOrNull { it.id == activeConvoId }?.messages.orEmpty()

    var inputText by remember { mutableStateOf("") }
    var pendingAttachments by remember { mutableStateOf<List<ChatAttachment>>(emptyList()) }
    var showModelSheet by remember { mutableStateOf(false) }
    var viewerAttachment by remember { mutableStateOf<ChatAttachment?>(null) }
    var isListening by remember { mutableStateOf(false) }
    var streamingMessageId by remember { mutableStateOf<String?>(null) }
    var toolStatus by remember { mutableStateOf<String?>(null) }
    var activeJob by remember { mutableStateOf<Job?>(null) }

    val speechHelper = remember {
        SpeechInputHelper(
            context = context,
            onPartialText = { inputText = it },
            onFinalText = { inputText = it },
            onListeningChanged = { isListening = it },
            onError = { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
        )
    }
    DisposableEffect(Unit) { onDispose { speechHelper.destroy() } }

    val micPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) speechHelper.startListening()
        else Toast.makeText(context, "Sesli giris icin mikrofon izni gerekli.", Toast.LENGTH_SHORT).show()
    }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val saved = container.storage.copyUriToInternalImage(uri)
            if (saved != null) pendingAttachments = pendingAttachments + saved
            else Toast.makeText(context, "Gorsel eklenemedi.", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(activeMessages.size, activeMessages.lastOrNull()?.text?.length) {
        if (activeMessages.isNotEmpty()) listState.animateScrollToItem(activeMessages.lastIndex)
    }

    fun sendCurrentMessage() {
        val text = inputText.trim()
        val atts = pendingAttachments
        if (text.isEmpty() && atts.isEmpty()) return
        val profile = activeProfile ?: run {
            showModelSheet = true
            return
        }
        val convoId = activeConvoId
        inputText = ""
        pendingAttachments = emptyList()
        container.chatRepository.appendMessage(
            convoId,
            ChatMessage(UUID.randomUUID().toString(), MessageRole.USER, text, attachments = atts)
        )
        val historySnapshot = container.chatRepository.messagesFor(convoId)
        val assistantId = UUID.randomUUID().toString()
        container.chatRepository.appendMessage(
            convoId,
            ChatMessage(assistantId, MessageRole.ASSISTANT, "")
        )
        streamingMessageId = assistantId
        toolStatus = null

        activeJob = scope.launch {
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
                            toolStatus = null
                            txtBuf.append(ev.text)
                            container.chatRepository.updateMessage(convoId, assistantId, persistToDisk = false) {
                                it.copy(text = txtBuf.toString())
                            }
                        }
                        is AgentEvent.ToolProgress -> toolStatus = ev.status
                        is AgentEvent.ImageAttached -> {
                            genAtts.add(ev.attachment)
                            container.chatRepository.updateMessage(convoId, assistantId, persistToDisk = true) {
                                it.copy(attachments = genAtts.toList())
                            }
                        }
                        is AgentEvent.Done -> container.chatRepository.updateMessage(convoId, assistantId, persistToDisk = true) {
                            it.copy(text = ev.finalText, thinkingText = ev.finalThinking, attachments = ev.attachments)
                        }
                        is AgentEvent.Error -> container.chatRepository.updateMessage(convoId, assistantId, persistToDisk = true) {
                            it.copy(text = ev.message, isError = true)
                        }
                    }
                }
            } catch (_: CancellationException) {
                container.chatRepository.flush()
            } finally {
                streamingMessageId = null
                toolStatus = null
                activeJob = null
            }
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        modifier = modifier,
        drawerContent = {
            ChatDrawerContent(
                conversations = conversations,
                activeConvoId = activeConvoId,
                onNewChat = {
                    container.chatRepository.createConversation()
                    scope.launch { drawerState.close() }
                },
                onSelect = { id ->
                    container.chatRepository.selectConversation(id)
                    scope.launch { drawerState.close() }
                },
                onDelete = { id -> container.chatRepository.deleteConversation(id) }
            )
        }
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            ChatTopBar(
                activeProfile = activeProfile,
                onOpenDrawer = { scope.launch { drawerState.open() } },
                onOpenModelPicker = { showModelSheet = true },
                onNewChat = { container.chatRepository.createConversation() }
            )
            HorizontalDivider(color = Color(0xFF1E2331))

            if (activeMessages.isEmpty()) {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Lityum AI", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text(
                            text = if (activeProfile == null) {
                                "Baslamak icin API sekmesinden bir saglayici anahtari ekleyin."
                            } else {
                                "Mesaj yazin, gorsel ekleyin veya sesli konusun."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF98A2B8)
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(activeMessages, key = { it.id }) { msg ->
                        ChatMessageBubble(
                            message = msg,
                            isStreaming = msg.id == streamingMessageId,
                            onImageClick = { viewerAttachment = it }
                        )
                    }
                }
            }

            toolStatus?.let { status ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFF1B2438),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = status,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF9BC2FF),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            ChatComposer(
                inputText = inputText,
                pendingAttachments = pendingAttachments,
                isListening = isListening,
                isStreaming = streamingMessageId != null,
                onInputChange = { inputText = it },
                onPickImage = {
                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onRemoveAttachment = { att -> pendingAttachments = pendingAttachments.filterNot { it == att } },
                onMicClick = {
                    if (isListening) {
                        speechHelper.stopListening()
                    } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        speechHelper.startListening()
                    } else {
                        micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                },
                onPrimaryAction = {
                    if (streamingMessageId != null) activeJob?.cancel() else sendCurrentMessage()
                }
            )
        }
    }

    if (showModelSheet) {
        ModelPickerSheet(
            profiles = profiles,
            activeProfileId = activeProfile?.id,
            onSelect = { container.storage.selectActiveProfile(it.id) },
            onGoToApiSettings = onGoToApiTab,
            onDismiss = { showModelSheet = false }
        )
    }
    viewerAttachment?.let { att ->
        ImageViewerDialog(attachment = att) { viewerAttachment = null }
    }
}
