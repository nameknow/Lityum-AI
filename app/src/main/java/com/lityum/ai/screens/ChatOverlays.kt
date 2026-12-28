package com.lityum.ai.screens

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.core.content.FileProvider
import com.lityum.ai.AppContainer
import com.lityum.ai.ai.ContextBreakdown
import com.lityum.ai.components.ArtifactPreviewRequest
import com.lityum.ai.components.ArtifactPreviewSheet
import com.lityum.ai.components.AttachmentRef
import com.lityum.ai.components.ComposerMenuSheet
import com.lityum.ai.components.ContextInspectorSheet
import com.lityum.ai.components.ImageViewerDialog
import com.lityum.ai.components.ModelPickerSheet
import com.lityum.ai.components.WorkspaceSheet
import com.lityum.ai.data.ApiProfile
import com.lityum.ai.data.AppSettings
import com.lityum.ai.data.ChatAttachment
import com.lityum.ai.data.ChatMessage
import com.lityum.ai.data.WorkspaceInfo
import java.io.File

@Composable
internal fun ChatOverlays(
    context: Context,
    container: AppContainer,
    convoId: String,
    activeWorkspaceId: String,
    workspaces: List<WorkspaceInfo>,
    profiles: List<ApiProfile>,
    activeProfile: ApiProfile?,
    settings: AppSettings,
    breakdown: ContextBreakdown,
    anchorSummary: String?,
    sessionSpentUsd: Double,
    attachmentRefs: List<AttachmentRef>,
    showComposerMenu: Boolean,
    showModelSheet: Boolean,
    showInspectorSheet: Boolean,
    showWorkspaceSheet: Boolean,
    previewRequest: ArtifactPreviewRequest?,
    retryWithModelTarget: ChatMessage?,
    editingMessage: ChatMessage?,
    editDraftText: String,
    viewerAttachment: ChatAttachment?,
    onDismissComposerMenu: () -> Unit,
    onDismissModelSheet: () -> Unit,
    onDismissInspectorSheet: () -> Unit,
    onDismissWorkspaceSheet: () -> Unit,
    onSetPreviewRequest: (ArtifactPreviewRequest?) -> Unit,
    onDismissRetryModel: () -> Unit,
    onEditDraftChange: (String) -> Unit,
    onDismissEdit: () -> Unit,
    onConfirmEdit: (ChatMessage) -> Unit,
    onDismissViewer: () -> Unit,
    onPickPhoto: () -> Unit,
    onPickDocument: () -> Unit,
    onImportWorkspaceZip: () -> Unit,
    onGoToApiTab: () -> Unit,
    onCompactNow: () -> Unit,
    onRegenerateWithModel: (ChatMessage, ApiProfile) -> Unit
) {
    if (showComposerMenu) {
        ComposerMenuSheet(
            thinkingEffort = settings.thinkingEffort,
            webSearchEnabled = settings.webSearchEnabled,
            onPickPhoto = onPickPhoto,
            onPickDocument = onPickDocument,
            onSelectThinkingEffort = { effort -> container.storage.updateSettings { it.copy(thinkingEffort = effort) } },
            onToggleWebSearch = { enabled -> container.storage.updateSettings { it.copy(webSearchEnabled = enabled) } },
            onDismiss = onDismissComposerMenu
        )
    }

    if (showModelSheet) {
        ModelPickerSheet(profiles, activeProfile?.id, { container.storage.selectActiveProfile(it.id) }, onGoToApiTab, onDismissModelSheet)
    }

    if (showInspectorSheet) {
        ContextInspectorSheet(
            breakdown = breakdown,
            anchorSummary = anchorSummary,
            sessionSpentUsd = sessionSpentUsd,
            sessionBudgetUsd = settings.sessionBudgetUsd,
            attachments = attachmentRefs,
            onCompactNow = onCompactNow,
            onTogglePin = { msgId, path -> container.chatRepository.toggleAttachmentPin(convoId, msgId, path) },
            onDismiss = onDismissInspectorSheet
        )
    }

    if (showWorkspaceSheet) {
        val files = container.workspaceManager.listFiles(activeWorkspaceId)
        val snapshots = container.workspaceManager.listSnapshots(activeWorkspaceId)
        WorkspaceSheet(
            workspaces = workspaces,
            activeWorkspaceId = activeWorkspaceId,
            files = files,
            snapshots = snapshots,
            onSelectWorkspace = { wsId ->
                container.chatRepository.updateConversationAgentConfig(convoId, workspaceId = wsId)
                container.agentTaskStore.setWorkspace(convoId, wsId)
            },
            onCreateWorkspace = { name ->
                val created = container.workspaceManager.createWorkspace(name)
                container.chatRepository.updateConversationAgentConfig(convoId, workspaceId = created.id)
                container.agentTaskStore.setWorkspace(convoId, created.id)
            },
            onOpenFile = { entry ->
                val text = container.workspaceManager.readFile(activeWorkspaceId, entry.relativePath).getOrDefault("")
                val latestSnap = snapshots.firstOrNull()
                val diff = latestSnap?.let { container.workspaceManager.diffAgainstSnapshot(activeWorkspaceId, it.id, entry.relativePath) }
                    ?.takeIf { it != "Fark yok." }
                onDismissWorkspaceSheet()
                onSetPreviewRequest(
                    ArtifactPreviewRequest(
                        title = entry.relativePath.substringAfterLast('/'),
                        language = entry.relativePath.substringAfterLast('.', "txt"),
                        content = text,
                        workspaceId = activeWorkspaceId,
                        relativePath = entry.relativePath,
                        diffText = diff,
                        rollbackSnapshotId = if (diff != null) latestSnap.id else null
                    )
                )
            },
            onDiffSnapshot = { snap ->
                val diff = container.workspaceManager.diffAgainstSnapshot(activeWorkspaceId, snap.id)
                onDismissWorkspaceSheet()
                onSetPreviewRequest(
                    ArtifactPreviewRequest(
                        title = "Snapshot: ${snap.label}",
                        language = "diff",
                        content = diff,
                        workspaceId = activeWorkspaceId,
                        diffText = diff,
                        rollbackSnapshotId = snap.id
                    )
                )
            },
            onRollbackSnapshot = { snap ->
                container.workspaceManager.rollbackSnapshot(activeWorkspaceId, snap.id).fold(
                    onSuccess = { n -> Toast.makeText(context, "$n dosya geri yüklendi", Toast.LENGTH_SHORT).show() },
                    onFailure = { e -> Toast.makeText(context, e.message ?: "Geri alma hatası", Toast.LENGTH_SHORT).show() }
                )
            },
            onExportZip = { shareWorkspaceZip(context, container, activeWorkspaceId) },
            onImportZip = { onDismissWorkspaceSheet(); onImportWorkspaceZip() },
            onDismiss = onDismissWorkspaceSheet
        )
    }

    previewRequest?.let { req ->
        ArtifactPreviewSheet(
            request = req,
            onRollback = req.workspaceId?.let { wsId ->
                { snapId ->
                    container.workspaceManager.rollbackSnapshot(wsId, snapId).fold(
                        onSuccess = { n -> Toast.makeText(context, "$n dosya geri yüklendi", Toast.LENGTH_SHORT).show() },
                        onFailure = { e -> Toast.makeText(context, e.message ?: "Geri alma hatası", Toast.LENGTH_SHORT).show() }
                    )
                }
            },
            onDismiss = { onSetPreviewRequest(null) }
        )
    }

    retryWithModelTarget?.let { target ->
        ModelPickerSheet(
            profiles = profiles,
            activeProfileId = activeProfile?.id,
            onSelect = { chosen -> onDismissRetryModel(); onRegenerateWithModel(target, chosen) },
            onGoToApiSettings = { onDismissRetryModel(); onGoToApiTab() },
            onDismiss = onDismissRetryModel
        )
    }

    editingMessage?.let { target ->
        EditMessageDialog(
            draftText = editDraftText,
            onDraftChange = onEditDraftChange,
            onDismiss = onDismissEdit,
            onConfirm = { onConfirmEdit(target) }
        )
    }

    viewerAttachment?.let { att -> ImageViewerDialog(attachment = att, onDismiss = onDismissViewer) }
}

private fun shareWorkspaceZip(context: Context, container: AppContainer, workspaceId: String) {
    val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
    val zipFile = File(exportDir, "lityum_${workspaceId}_${System.currentTimeMillis()}.zip")
    container.workspaceManager.exportZip(workspaceId, zipFile).fold(
        onSuccess = { file ->
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/zip"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Çalışma Alanını Paylaş"))
        },
        onFailure = { err ->
            Toast.makeText(context, "ZIP oluşturulamadı: ${err.message}", Toast.LENGTH_SHORT).show()
        }
    )
}
