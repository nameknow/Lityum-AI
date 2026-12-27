package com.lityum.ai.screens

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.lityum.ai.AppContainer
import com.lityum.ai.components.ClaudeColors
import com.lityum.ai.components.ComposerMenuSheet
import com.lityum.ai.components.ImageViewerDialog
import com.lityum.ai.components.McpApprovalCard
import com.lityum.ai.components.ModelPickerSheet
import com.lityum.ai.components.SpeechInputHelper
import com.lityum.ai.data.ApiProfile
import com.lityum.ai.data.ChatAttachment
import com.lityum.ai.data.ChatMessage
import com.lityum.ai.data.DocumentExtractor
import com.lityum.ai.data.LityumSkill
import com.lityum.ai.data.MessageRole
import com.lityum.ai.data.SlashSkillParser
import com.lityum.ai.data.ThinkingEffort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

@Composable
fun ChatScreen(
    container: AppContainer,
    onOpenDrawer: () -> Unit,
    onGoToApiTab: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val profiles by container.storage.profiles.collectAsState()
    val settings by container.storage.settings.collectAsState()
    val conversations by container.chatRepository.conversations.collectAsState()
    val activeConvoId by container.chatRepository.activeConversationId.collectAsState()
    val allSkills by container.skillRepository.skills.collectAsState()
    val pendingApproval by container.pendingMcpApproval.collectAsState()

    val enabledSkills = remember(allSkills) { allSkills.filter { it.enabled } }
    val activeProfile = profiles.firstOrNull { it.id == settings.activeProfileId }
        ?: profiles.firstOrNull { it.isDefault }
        ?: profiles.firstOrNull()
    val activeMessages = conversations.firstOrNull { it.id == activeConvoId }?.messages.orEmpty()

    var inputText by remember { mutableStateOf("") }
    var pendingAttachments by remember { mutableStateOf<List<ChatAttachment>>(emptyList()) }
    var showModelSheet by remember { mutableStateOf(false) }
    var showComposerMenu by remember { mutableStateOf(false) }
    var viewerAttachment by remember { mutableStateOf<ChatAttachment?>(null) }
    var editingMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var editDraftText by remember { mutableStateOf("") }
    var retryWithModelTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var isListening by remember { mutableStateOf(false) }
    var streamingMessageId by remember { mutableStateOf<String?>(null) }
    var toolStatus by remember { mutableStateOf<String?>(null) }
    var activeJob by remember { mutableStateOf<Job?>(null) }

    val slashSuggestions = remember(inputText, enabledSkills) {
        SlashSkillParser.suggest(inputText, enabledSkills)
    }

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
        else Toast.makeText(context, "Sesli giriş için mikrofon izni gerekli.", Toast.LENGTH_SHORT).show()
    }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val saved = container.storage.copyUriToInternalImage(uri)
            if (saved != null) pendingAttachments = pendingAttachments + saved
            else Toast.makeText(context, "Görsel eklenemedi.", Toast.LENGTH_SHORT).show()
        }
    }
    val documentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val extracted = withContext(Dispatchers.IO) { DocumentExtractor.extract(context, uri) }
                if (extracted == null) {
                    Toast.makeText(context, "Dosya eklenemedi (maks. 15 MB).", Toast.LENGTH_SHORT).show()
                } else {
                    val additions = buildList {
                        add(ChatAttachment(extracted.savedPath, extracted.mimeType, false, extracted.displayName, extracted.extractedText))
                        extracted.fallbackPreviewImagePath?.let { previewPath ->
                            add(ChatAttachment(previewPath, "image/jpeg", false, "${extracted.displayName} (Sayfa 1)"))
                        }
                    }
                    pendingAttachments = pendingAttachments + additions
                }
            }
        }
    }

    LaunchedEffect(activeMessages.size, activeMessages.lastOrNull()?.text?.length) {
        if (activeMessages.isNotEmpty()) listState.animateScrollToItem(activeMessages.lastIndex)
    }

    fun runAssistantTurn(
        convoId: String,
        profile: ApiProfile,
        historySnapshot: List<ChatMessage>,
        activeSlashSkill: LityumSkill? = null
    ) {
        activeJob?.cancel()
        activeJob = launchAssistantTurn(
            scope = scope,
            container = container,
            convoId = convoId,
            profile = profile,
            historySnapshot = historySnapshot,
            activeSlashSkill = activeSlashSkill,
            onStreamingChanged = { streamingMessageId = it },
            onToolStatus = { toolStatus = it },
            onFinished = { activeJob = null }
        )
    }

    fun sendCurrentMessage() {
        val text = inputText.trim()
        val atts = pendingAttachments
        if (text.isEmpty() && atts.isEmpty()) return
        val profile = activeProfile ?: run { showModelSheet = true; return }
        val convoId = activeConvoId
        val matchedSlash = SlashSkillParser.parse(text, enabledSkills)
        inputText = ""
        pendingAttachments = emptyList()
        container.chatRepository.appendMessage(
            convoId,
            ChatMessage(UUID.randomUUID().toString(), MessageRole.USER, text, attachments = atts)
        )
        runAssistantTurn(convoId, profile, container.chatRepository.messagesFor(convoId), matchedSlash?.skill)
    }

    fun regenerateMessage(target: ChatMessage, overrideProfile: ApiProfile? = null) {
        val profile = overrideProfile ?: activeProfile ?: run { showModelSheet = true; return }
        val convoId = activeConvoId
        val remaining = container.chatRepository.truncateFromMessage(convoId, target.id, includeTarget = true)
        if (remaining.isEmpty()) return
        val matchedSlash = remaining.lastOrNull { it.role == MessageRole.USER }?.let {
            SlashSkillParser.parse(it.text, enabledSkills)
        }
        runAssistantTurn(convoId, profile, remaining, matchedSlash?.skill)
    }

    Column(modifier = modifier.fillMaxSize().imePadding()) {
        ChatTopBar(
            activeProfile = activeProfile,
            onOpenDrawer = onOpenDrawer,
            onOpenModelPicker = { showModelSheet = true },
            onNewChat = { container.chatRepository.createConversation() }
        )
        HorizontalDivider(color = ClaudeColors.BorderSubtle)

        if (activeMessages.isEmpty()) {
            ChatEmptyState(hasActiveProfile = activeProfile != null, onGoToApiTab = onGoToApiTab, modifier = Modifier.weight(1f))
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(activeMessages, key = { it.id }) { msg ->
                    ChatMessageBubble(
                        message = msg,
                        isStreaming = msg.id == streamingMessageId,
                        thinkingEnabled = settings.thinkingEffort != ThinkingEffort.OFF,
                        isBusy = streamingMessageId != null,
                        onImageClick = { viewerAttachment = it },
                        onEditUserMessage = { target -> editingMessage = target; editDraftText = target.text },
                        onRegenerate = { target -> regenerateMessage(target) },
                        onTryOtherModel = { target -> retryWithModelTarget = target }
                    )
                }
            }
        }

        pendingApproval?.let { req ->
            McpApprovalCard(
                request = req,
                onApprove = { container.resolveMcpApproval(true) },
                onDeny = { container.resolveMcpApproval(false) }
            )
        }

        toolStatus?.let { status ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = ClaudeColors.AccentSoft,
                border = BorderStroke(1.dp, ClaudeColors.Accent.copy(alpha = 0.35f)),
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
            ) {
                Text(
                    text = status,
                    style = MaterialTheme.typography.labelMedium,
                    color = ClaudeColors.AccentText,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        if (slashSuggestions.isNotEmpty()) {
            LazyRow(
                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(slashSuggestions, key = { it.id }) { skill ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = ClaudeColors.SurfaceElevated,
                        border = BorderStroke(1.dp, ClaudeColors.Accent.copy(alpha = 0.45f)),
                        modifier = Modifier.clickable { inputText = "/${skill.id} " }
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                            Text("/${skill.id}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = ClaudeColors.AccentText)
                            Text(skill.name, style = MaterialTheme.typography.labelSmall, color = ClaudeColors.TextSecondary)
                        }
                    }
                }
            }
        }

        ChatComposer(
            inputText = inputText,
            pendingAttachments = pendingAttachments,
            thinkingEffort = settings.thinkingEffort,
            webSearchEnabled = settings.webSearchEnabled,
            isListening = isListening,
            isStreaming = streamingMessageId != null,
            onInputChange = { inputText = it },
            onOpenPlusMenu = { showComposerMenu = true },
            onRemoveAttachment = { att -> pendingAttachments = pendingAttachments.filterNot { it == att } },
            onMicClick = {
                if (isListening) speechHelper.stopListening()
                else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) speechHelper.startListening()
                else micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
            },
            onPrimaryAction = {
                if (streamingMessageId != null) activeJob?.cancel() else sendCurrentMessage()
            }
        )
    }

    if (showComposerMenu) {
        ComposerMenuSheet(
            thinkingEffort = settings.thinkingEffort,
            webSearchEnabled = settings.webSearchEnabled,
            onPickPhoto = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            onPickDocument = { documentPicker.launch(arrayOf("application/pdf", "text/*", "application/json", "application/xml", "*/*")) },
            onSelectThinkingEffort = { effort -> container.storage.updateSettings { it.copy(thinkingEffort = effort) } },
            onToggleWebSearch = { enabled -> container.storage.updateSettings { it.copy(webSearchEnabled = enabled) } },
            onDismiss = { showComposerMenu = false }
        )
    }

    if (showModelSheet) {
        ModelPickerSheet(profiles, activeProfile?.id, { container.storage.selectActiveProfile(it.id) }, onGoToApiTab) { showModelSheet = false }
    }

    retryWithModelTarget?.let { target ->
        ModelPickerSheet(
            profiles = profiles,
            activeProfileId = activeProfile?.id,
            onSelect = { chosen -> retryWithModelTarget = null; regenerateMessage(target, overrideProfile = chosen) },
            onGoToApiSettings = { retryWithModelTarget = null; onGoToApiTab() },
            onDismiss = { retryWithModelTarget = null }
        )
    }

    editingMessage?.let { target ->
        EditMessageDialog(
            draftText = editDraftText,
            onDraftChange = { editDraftText = it },
            onDismiss = { editingMessage = null },
            onConfirm = {
                val trimmed = editDraftText.trim()
                editingMessage = null
                if (trimmed.isNotEmpty() && activeProfile != null) {
                    val updatedHistory = container.chatRepository.replaceMessageAndTruncateAfter(activeConvoId, target.id, trimmed)
                    val matchedSlash = SlashSkillParser.parse(trimmed, enabledSkills)
                    runAssistantTurn(activeConvoId, activeProfile, updatedHistory, matchedSlash?.skill)
                }
            }
        )
    }

    viewerAttachment?.let { att -> ImageViewerDialog(attachment = att) { viewerAttachment = null } }
}
