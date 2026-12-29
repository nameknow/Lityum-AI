package com.lityum.ai.screens

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.lityum.ai.AppContainer
import com.lityum.ai.ai.AgentHistoryBuilder
import com.lityum.ai.ai.AgentRunConfig
import com.lityum.ai.ai.CompactionSurvivalState
import com.lityum.ai.ai.ContextCompactor
import com.lityum.ai.ai.PromptCacheBuilder
import com.lityum.ai.ai.resolveNextAgentPhase
import com.lityum.ai.components.AgentTaskCard
import com.lityum.ai.components.ArtifactPreviewRequest
import com.lityum.ai.components.AttachmentRef
import com.lityum.ai.components.ClaudeColors
import com.lityum.ai.components.ContextPillBar
import com.lityum.ai.components.LityumMotion
import com.lityum.ai.components.McpApprovalCard
import com.lityum.ai.components.SpeechInputHelper
import com.lityum.ai.data.AgentPhase
import com.lityum.ai.data.AgentProfile
import com.lityum.ai.data.ApiProfile
import com.lityum.ai.data.ChatAttachment
import com.lityum.ai.data.ChatMessage
import com.lityum.ai.data.DocFtsChunker
import com.lityum.ai.data.DocumentExtractor
import com.lityum.ai.data.LityumSkill
import com.lityum.ai.data.MessageRole
import com.lityum.ai.data.SlashSkillParser
import com.lityum.ai.data.ThinkingEffort
import com.lityum.ai.data.WorkspaceManager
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
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val profiles by container.storage.profiles.collectAsState()
    val settings by container.storage.settings.collectAsState()
    val conversations by container.chatRepository.conversations.collectAsState()
    val activeConvoId by container.chatRepository.activeConversationId.collectAsState()
    val allSkills by container.skillRepository.skills.collectAsState()
    val allModules by container.moduleRepository.modules.collectAsState()
    val workspaces by container.workspaceManager.workspaces.collectAsState()
    val wsFileCounts by container.workspaceManager.fileCounts.collectAsState()
    val agentSnap by container.agentTaskStore.activeState.collectAsState()
    val pendingApproval by container.pendingMcpApproval.collectAsState()
    val pendingLoopGuard by container.pendingLoopGuard.collectAsState()
    val pendingBudget by container.pendingBudgetApproval.collectAsState()

    LaunchedEffect(activeConvoId) { container.agentTaskStore.selectConversation(activeConvoId) }

    val activeConvo = conversations.firstOrNull { it.id == activeConvoId }
    val activeMessages = activeConvo?.messages.orEmpty()
    val activeWorkspaceId = container.activeWorkspaceId()
    val enabledSkills = remember(allSkills) { allSkills.filter { it.enabled } }
    val enabledModules = remember(allModules) { allModules.filter { it.enabled } }
    val activeProfile = profiles.firstOrNull { it.id == settings.activeProfileId }
        ?: profiles.firstOrNull { it.isDefault } ?: profiles.firstOrNull()

    var inputText by remember { mutableStateOf("") }
    var pendingAttachments by remember { mutableStateOf<List<ChatAttachment>>(emptyList()) }
    var showModelSheet by remember { mutableStateOf(false) }
    var showComposerMenu by remember { mutableStateOf(false) }
    var showInspectorSheet by remember { mutableStateOf(false) }
    var showWorkspaceSheet by remember { mutableStateOf(false) }
    var previewRequest by remember { mutableStateOf<ArtifactPreviewRequest?>(null) }
    var viewerAttachment by remember { mutableStateOf<ChatAttachment?>(null) }
    var editingMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var editDraftText by remember { mutableStateOf("") }
    var retryWithModelTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var isListening by remember { mutableStateOf(false) }
    var streamingMessageId by remember { mutableStateOf<String?>(null) }
    var toolStatus by remember { mutableStateOf<String?>(null) }
    var lastMaskedSaved by remember { mutableIntStateOf(0) }
    var activeJob by remember { mutableStateOf<Job?>(null) }

    val slashSuggestions = remember(inputText, enabledSkills) { SlashSkillParser.suggest(inputText, enabledSkills) }
    val wsFileCount = wsFileCounts[activeWorkspaceId] ?: 0
    val sessionStats = remember(activeMessages) { computeSessionStats(activeMessages) }
    val contextBreakdown = remember(activeMessages, activeConvo?.anchorSummary, activeConvo?.agentModeEnabled, lastMaskedSaved) {
        val previewMsgs = AgentHistoryBuilder.convertHistory(activeMessages, activeConvo?.anchorSummary, activeConvo?.compactedUpToMessageId, imageEncoder = { _, _ -> null })
        val specs = PromptCacheBuilder.buildCompactToolSpecs(settings.webSearchEnabled, agentModeEnabled = activeConvo?.agentModeEnabled == true, agentPhase = agentSnap.phase)
        ContextCompactor.estimateBreakdown(PromptCacheBuilder.buildStaticSystemPrefix(), settings.customMemory, specs, previewMsgs, activeConvo?.anchorSummary, maskedSavedChars = lastMaskedSaved * 4)
    }
    val attachmentRefs = remember(activeMessages) {
        activeMessages.flatMap { m -> m.attachments.map { AttachmentRef(m.id, it) } }
    }
    val lastAssistantIdx = activeMessages.indexOfLast { it.role == MessageRole.ASSISTANT && !it.isError }

    val speechHelper = remember {
        SpeechInputHelper(context, { inputText = it }, { inputText = it }, { isListening = it }) {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
        }
    }
    DisposableEffect(Unit) { onDispose { speechHelper.destroy() } }

    val micPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) speechHelper.startListening() else Toast.makeText(context, "Sesli giriş için mikrofon izni gerekli.", Toast.LENGTH_SHORT).show()
    }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) container.storage.copyUriToInternalImage(uri)?.let { pendingAttachments = pendingAttachments + it }
            ?: Toast.makeText(context, "Görsel eklenemedi.", Toast.LENGTH_SHORT).show()
    }
    val documentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val extracted = withContext(Dispatchers.IO) { DocumentExtractor.extract(context, uri) }
            if (extracted == null) {
                Toast.makeText(context, "Dosya eklenemedi (maks. 15 MB).", Toast.LENGTH_SHORT).show()
            } else {
                val indexedId = if (DocFtsChunker.shouldIndex(extracted.extractedText)) {
                    withContext(Dispatchers.IO) {
                        container.docFtsIndex.indexDocument(extracted.displayName, extracted.mimeType, extracted.extractedText.orEmpty()).docId
                    }
                } else null
                val additions = buildList {
                    add(ChatAttachment(extracted.savedPath, extracted.mimeType, false, extracted.displayName, extracted.extractedText, indexedDocId = indexedId, charCount = extracted.extractedText?.length ?: 0))
                    extracted.fallbackPreviewImagePath?.let { add(ChatAttachment(it, "image/jpeg", false, "${extracted.displayName} (Sayfa 1)")) }
                }
                pendingAttachments = pendingAttachments + additions
                if (indexedId != null) Toast.makeText(context, "Büyük belge FTS5 indeksine eklendi", Toast.LENGTH_SHORT).show()
            }
        }
    }
    val zipImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)?.use { container.workspaceManager.importZip(activeWorkspaceId, it) } }.getOrNull()
            }
            val msg = res?.fold({ "$it dosya içe aktarıldı" }, { it.message ?: "ZIP hatası" }) ?: "ZIP okunamadı"
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(activeMessages.size, activeMessages.lastOrNull()?.text?.length) {
        if (activeMessages.isNotEmpty()) listState.animateScrollToItem(activeMessages.lastIndex)
    }

    fun runTurn(convoId: String, profile: ApiProfile, history: List<ChatMessage>, slash: LityumSkill?, phaseOverride: AgentPhase? = null) {
        activeJob?.cancel()
        val convo = container.chatRepository.getConversation(convoId)
        val agentOn = convo?.agentModeEnabled == true
        val convoSnap = container.agentTaskStore.get(convoId)
        val resolvedPhase = resolveNextAgentPhase(agentOn, convoSnap, phaseOverride)
        val pinnedWsId = convo?.workspaceId?.takeIf { it.isNotBlank() } ?: WorkspaceManager.DEFAULT_WORKSPACE_ID
        val cfg = AgentRunConfig(
            conversationId = convoId,
            activeSlashSkill = slash,
            agentModeEnabled = agentOn,
            requestedProfile = convo?.agentProfile ?: AgentProfile.AUTO,
            phase = resolvedPhase,
            workspaceId = pinnedWsId,
            anchorSummary = convo?.anchorSummary,
            compactedUpToMessageId = convo?.compactedUpToMessageId,
            sessionSpentUsd = sessionStats.second,
            sessionBudgetUsd = settings.sessionBudgetUsd
        )
        activeJob = launchAssistantTurn(
            scope, container, convoId, profile, history, cfg,
            onStreamingChanged = { streamingMessageId = it },
            onToolStatus = { toolStatus = it },
            onMaskedSavedTokens = { lastMaskedSaved = it },
            onPhaseOrVerifyHaptic = { LityumMotion.tapHaptic(haptic) },
            onFinished = { activeJob = null }
        )
    }

    fun sendText(textRaw: String, atts: List<ChatAttachment> = pendingAttachments) {
        val text = textRaw.trim()
        if (text.isEmpty() && atts.isEmpty()) return
        val profile = activeProfile ?: run { showModelSheet = true; return }
        val matched = SlashSkillParser.parse(text, enabledSkills)
        inputText = ""; pendingAttachments = emptyList()
        container.chatRepository.appendMessage(activeConvoId, ChatMessage(UUID.randomUUID().toString(), MessageRole.USER, text, attachments = atts))
        runTurn(activeConvoId, profile, container.chatRepository.messagesFor(activeConvoId), matched?.skill)
    }

    fun compactConversation() {
        val snap = agentSnap
        val survival = CompactionSurvivalState(snap.planSummary, snap.tasks, container.workspaceManager.recentFilePaths(activeWorkspaceId))
        val res = ContextCompactor.compactHistory(activeMessages, activeConvo?.anchorSummary, activeConvo?.compactedUpToMessageId, survival)
        if (res != null) {
            container.chatRepository.applyCompaction(activeConvoId, res.anchorSummary, res.compactedUpToMessageId)
            Toast.makeText(context, "Sıkıştırıldı: ${res.beforeTokens} -> ${res.afterTokens} tok", Toast.LENGTH_SHORT).show()
        } else Toast.makeText(context, "Sıkıştırılacak yeterli eski tur yok.", Toast.LENGTH_SHORT).show()
    }

    fun regenerate(target: ChatMessage, override: ApiProfile? = null) {
        val profile = override ?: activeProfile ?: run { showModelSheet = true; return }
        val remaining = container.chatRepository.truncateFromMessage(activeConvoId, target.id, true)
        if (remaining.isEmpty()) return
        runTurn(activeConvoId, profile, remaining, remaining.lastOrNull { it.role == MessageRole.USER }?.let { SlashSkillParser.parse(it.text, enabledSkills)?.skill })
    }

    Column(modifier = modifier.fillMaxSize().imePadding()) {
        ChatTopBar(activeProfile, onOpenDrawer, { showModelSheet = true }) { container.chatRepository.createConversation() }
        HorizontalDivider(color = ClaudeColors.BorderSubtle)
        ContextPillBar(contextBreakdown, sessionStats.first, sessionStats.second, wsFileCount, { showInspectorSheet = true }, { showWorkspaceSheet = true })

        AgentTaskCard(
            snapshot = agentSnap,
            pendingLoopGuard = pendingLoopGuard,
            pendingBudgetApproval = pendingBudget,
            onApprovePlan = {
                val profile = activeProfile ?: run { showModelSheet = true; return@AgentTaskCard }
                container.agentTaskStore.setPhase(activeConvoId, AgentPhase.EXECUTE, false)
                container.chatRepository.appendMessage(activeConvoId, ChatMessage(UUID.randomUUID().toString(), MessageRole.USER, "Plan onaylandı. EXECUTE fazında görevleri sırayla uygula ve sonunda doğrula."))
                runTurn(activeConvoId, profile, container.chatRepository.messagesFor(activeConvoId), null, AgentPhase.EXECUTE)
            },
            onDismissPlan = { container.agentTaskStore.clearSession(activeConvoId) },
            onResetToPlan = {
                container.agentTaskStore.clearSession(activeConvoId)
                if (activeConvo?.agentModeEnabled == true) {
                    container.agentTaskStore.setPhase(activeConvoId, AgentPhase.PLAN, awaitingApproval = false)
                }
            },
            onResolveLoop = { container.resolveLoopApproval(it) },
            onResolveBudget = { container.resolveBudgetApproval(it) }
        )

        if (activeMessages.isEmpty()) {
            ChatHeroEmptyState(
                hasActiveProfile = activeProfile != null,
                enabledModules = enabledModules,
                enabledSkills = enabledSkills,
                onGoToApiTab = onGoToApiTab,
                onQuickLaunchAgent = { p, prompt ->
                    container.chatRepository.updateConversationAgentConfig(activeConvoId, agentModeEnabled = true, agentProfile = p)
                    inputText = prompt
                },
                onSelectSkillChip = { inputText = "/${it.id} " },
                onSelectModuleChip = { inputText = "${it.manifest.name} modülünü kullanarak " },
                modifier = Modifier.weight(1f)
            )
        } else {
            LazyColumn(
                state = listState, modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                itemsIndexed(activeMessages, key = { _, m -> m.id }) { idx, msg ->
                    ChatMessageBubble(
                        message = msg, isStreaming = msg.id == streamingMessageId,
                        thinkingEnabled = settings.thinkingEffort != ThinkingEffort.OFF,
                        isBusy = streamingMessageId != null, isLastAssistantMessage = idx == lastAssistantIdx,
                        onImageClick = { viewerAttachment = it },
                        onEditUserMessage = { t -> editingMessage = t; editDraftText = t.text },
                        onRegenerate = { regenerate(it) },
                        onTryOtherModel = { retryWithModelTarget = it },
                        onPreviewCode = { lang, code -> previewRequest = ArtifactPreviewRequest("Kod Önizleme ($lang)", lang, code, activeWorkspaceId) }
                    )
                }
            }
        }

        pendingApproval?.let { McpApprovalCard(it, { container.resolveMcpApproval(true) }, { container.resolveMcpApproval(false) }) }
        toolStatus?.let { ToolStatusPill(it) }
        if (slashSuggestions.isNotEmpty()) {
            SlashSuggestionsRow(slashSuggestions) { inputText = "/${it.id} " }
        }

        ChatComposer(
            inputText, pendingAttachments, settings.thinkingEffort, settings.webSearchEnabled,
            activeConvo?.agentModeEnabled == true, activeConvo?.agentProfile ?: AgentProfile.AUTO,
            isListening, streamingMessageId != null, { inputText = it }, { showComposerMenu = true },
            { container.chatRepository.updateConversationAgentConfig(activeConvoId, agentModeEnabled = !(activeConvo?.agentModeEnabled == true)) },
            { container.chatRepository.updateConversationAgentConfig(activeConvoId, agentProfile = it) },
            { att -> pendingAttachments = pendingAttachments.filterNot { it == att } },
            { if (isListening) speechHelper.stopListening() else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) speechHelper.startListening() else micPermLauncher.launch(Manifest.permission.RECORD_AUDIO) },
            { if (streamingMessageId != null) activeJob?.cancel() else sendText(inputText) }
        )
    }

    ChatOverlays(
        context, container, activeConvoId, activeWorkspaceId, workspaces, profiles, activeProfile, settings,
        contextBreakdown, activeConvo?.anchorSummary, sessionStats.second, attachmentRefs,
        showComposerMenu, showModelSheet, showInspectorSheet, showWorkspaceSheet, previewRequest,
        retryWithModelTarget, editingMessage, editDraftText, viewerAttachment,
        { showComposerMenu = false }, { showModelSheet = false }, { showInspectorSheet = false }, { showWorkspaceSheet = false },
        { previewRequest = it }, { retryWithModelTarget = null }, { editDraftText = it }, { editingMessage = null },
        { t -> val tr = editDraftText.trim(); editingMessage = null; if (tr.isNotEmpty() && activeProfile != null) runTurn(activeConvoId, activeProfile, container.chatRepository.replaceMessageAndTruncateAfter(activeConvoId, t.id, tr), SlashSkillParser.parse(tr, enabledSkills)?.skill) },
        { viewerAttachment = null },
        { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        { documentPicker.launch(arrayOf("application/pdf", "text/*", "application/json", "application/xml", "*/*")) },
        { zipImportLauncher.launch(arrayOf("application/zip", "application/octet-stream")) },
        onGoToApiTab, ::compactConversation, { msg, prof -> regenerate(msg, prof) }
    )
}
