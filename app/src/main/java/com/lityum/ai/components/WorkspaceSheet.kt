package com.lityum.ai.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lityum.ai.data.WorkspaceFileEntry
import com.lityum.ai.data.WorkspaceInfo
import com.lityum.ai.data.WorkspaceSnapshot
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceSheet(
    workspaces: List<WorkspaceInfo>,
    activeWorkspaceId: String,
    files: List<WorkspaceFileEntry>,
    snapshots: List<WorkspaceSnapshot>,
    onSelectWorkspace: (String) -> Unit,
    onCreateWorkspace: (String) -> Unit,
    onOpenFile: (WorkspaceFileEntry) -> Unit,
    onDiffSnapshot: (WorkspaceSnapshot) -> Unit,
    onRollbackSnapshot: (WorkspaceSnapshot) -> Unit,
    onExportZip: () -> Unit,
    onImportZip: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember { mutableIntStateOf(0) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ClaudeColors.Background,
        contentColor = ClaudeColors.TextPrimary,
        dragHandle = { BottomSheetDefaults.DragHandle(color = ClaudeColors.BorderSubtle) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.84f)
                .navigationBarsPadding()
                .padding(horizontal = 14.dp)
                .padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.FolderOpen, contentDescription = null, tint = ClaudeColors.Accent, modifier = Modifier.size(20.dp))
                Text(
                    text = " Yerel Çalışma Alanı",
                    style = MaterialTheme.typography.titleMedium,
                    color = ClaudeColors.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { newName = ""; showCreateDialog = true }) {
                    Icon(Icons.Default.CreateNewFolder, contentDescription = "Yeni proje", tint = ClaudeColors.AccentText)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Kapat", tint = ClaudeColors.TextPrimary)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                workspaces.forEach { ws ->
                    val selected = ws.id == activeWorkspaceId
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) ClaudeColors.AccentSoft else ClaudeColors.Surface,
                        border = BorderStroke(1.dp, if (selected) ClaudeColors.Accent else ClaudeColors.BorderSubtle),
                        onClick = { onSelectWorkspace(ws.id) }
                    ) {
                        Text(
                            text = ws.name,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) ClaudeColors.AccentText else ClaudeColors.TextSecondary,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WsTabChip("Dosyalar (${files.count { !it.isDirectory }})", selectedTab == 0, { selectedTab = 0 }, Modifier.weight(1f))
                WsTabChip("Zaman Tüneli (${snapshots.size})", selectedTab == 1, { selectedTab = 1 }, Modifier.weight(1f))
            }

            if (selectedTab == 0) {
                if (files.isEmpty()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text("Bu proje boş. Ajan Modu ile dosya oluştur veya ZIP içe aktar.", style = MaterialTheme.typography.bodySmall, color = ClaudeColors.TextMuted)
                    }
                } else {
                    LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(files, key = { it.relativePath }) { entry ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = ClaudeColors.SurfaceLow,
                                border = BorderStroke(1.dp, ClaudeColors.BorderSubtle),
                                modifier = Modifier.fillMaxWidth().let {
                                    if (!entry.isDirectory) it.clickable { onOpenFile(entry) } else it
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = if (entry.isDirectory) Icons.Default.FolderOpen else Icons.Default.InsertDriveFile,
                                        contentDescription = null,
                                        tint = if (entry.isDirectory) ClaudeColors.AccentText else ClaudeColors.TextSecondary,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Text(
                                        text = entry.relativePath,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        color = ClaudeColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (!entry.isDirectory) {
                                        Text(
                                            text = if (entry.lineCount >= 0) "${entry.lineCount} sat · ${entry.sizeBytes}B" else "${entry.sizeBytes}B",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ClaudeColors.TextMuted
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                if (snapshots.isEmpty()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text("Henüz snapshot yok. Her yazma/patch öncesi otomatik alınır.", style = MaterialTheme.typography.bodySmall, color = ClaudeColors.TextMuted)
                    }
                } else {
                    val fmt = remember { SimpleDateFormat("dd MMM HH:mm:ss", Locale.getDefault()) }
                    LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(snapshots, key = { it.id }) { snap ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = ClaudeColors.SurfaceLow,
                                border = BorderStroke(1.dp, ClaudeColors.BorderSubtle),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Default.History, contentDescription = null, tint = ClaudeColors.Accent, modifier = Modifier.size(18.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(snap.label, style = MaterialTheme.typography.labelMedium, color = ClaudeColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${fmt.format(Date(snap.createdAtMs))} · ${snap.fileCount} dosya", style = MaterialTheme.typography.labelSmall, color = ClaudeColors.TextMuted)
                                    }
                                    IconButton(onClick = { onDiffSnapshot(snap) }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.Default.CompareArrows, contentDescription = "Diff", tint = ClaudeColors.AccentText, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { onRollbackSnapshot(snap) }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.Default.Restore, contentDescription = "Geri al", tint = ClaudeColors.Success, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onImportZip, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(" ZIP İçe Aktar", maxLines = 1)
                }
                Button(
                    onClick = onExportZip,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ClaudeColors.Accent, contentColor = ClaudeColors.OnAccent),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(" ZIP Paylaş", fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = ClaudeColors.Surface,
            title = { Text("Yeni Proje", color = ClaudeColors.TextPrimary) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    placeholder = { Text("Örnek: Portföy Sayfası") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newName.isNotBlank()) onCreateWorkspace(newName.trim())
                        showCreateDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ClaudeColors.Accent, contentColor = ClaudeColors.OnAccent)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(" Oluştur")
                }
            },
            dismissButton = { TextButton(onClick = { showCreateDialog = false }) { Text("İptal", color = ClaudeColors.TextSecondary) } }
        )
    }
}

@Composable
private fun WsTabChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) ClaudeColors.AccentSoft else ClaudeColors.Surface,
        border = BorderStroke(1.dp, if (selected) ClaudeColors.Accent else ClaudeColors.BorderSubtle),
        onClick = onClick,
        modifier = modifier
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 7.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = if (selected) ClaudeColors.AccentText else ClaudeColors.TextSecondary, maxLines = 1)
        }
    }
}
