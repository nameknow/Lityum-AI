package com.lityum.ai.screens

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.lityum.ai.AppContainer
import com.lityum.ai.components.ClaudeColors
import com.lityum.ai.components.UsageStatsCard
import com.lityum.ai.data.MemoryItem

@Composable
fun SettingsScreen(
    container: AppContainer,
    onOpenDrawer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val settings by container.storage.settings.collectAsState()
    val conversations by container.chatRepository.conversations.collectAsState()
    val activeMemories by container.memoryDatabase.activeMemories.collectAsState()

    var hasMic by remember { mutableStateOf(checkPerm(context, Manifest.permission.RECORD_AUDIO)) }
    var memoryDraft by remember(settings.customMemory) { mutableStateOf(settings.customMemory) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasMic = checkPerm(context, Manifest.permission.RECORD_AUDIO)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasMic = granted
        if (!granted) Toast.makeText(context, "Mikrofon izni verilmedi.", Toast.LENGTH_SHORT).show()
    }

    Column(modifier = modifier.fillMaxSize()) {
        ScreenTopBar(title = "Ayarlar ve İzinler", onOpenDrawer = onOpenDrawer)

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                PermissionRow(
                    icon = Icons.Default.Mic,
                    title = "Mikrofon (Sesli Yazma)",
                    granted = hasMic,
                    actionLabel = "İzin Ver",
                    onAction = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                )
            }

            item {
                UsageStatsCard(conversations = conversations)
            }

            item {
                SettingsThemeAndBudgetSection(
                    selectedPalette = settings.themePalette,
                    sessionBudgetUsd = settings.sessionBudgetUsd,
                    onSelectPalette = { palette ->
                        container.storage.updateSettings { it.copy(themePalette = palette) }
                    },
                    onSelectBudget = { budget ->
                        container.storage.updateSettings { it.copy(sessionBudgetUsd = budget) }
                    }
                )
            }

            item {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = ClaudeColors.BorderSubtle)
                Text("Kişisel Talimat ve Hafıza", style = MaterialTheme.typography.titleMedium, color = ClaudeColors.TextPrimary)
                Text(
                    text = "Dinamik bağlam bloğuna eklenir (önbellek prefix'ini bozmaz).",
                    style = MaterialTheme.typography.labelSmall,
                    color = ClaudeColors.TextSecondary
                )
                Spacer(modifier = Modifier.size(8.dp))
                OutlinedTextField(
                    value = memoryDraft,
                    onValueChange = { memoryDraft = it },
                    placeholder = { Text("Örnek: Yanıtlarını kısa, net ve Türkçe tut...") },
                    minLines = 4,
                    maxLines = 8,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.size(8.dp))
                Button(
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ClaudeColors.Accent,
                        contentColor = ClaudeColors.OnAccent
                    ),
                    onClick = {
                        container.storage.updateSettings { it.copy(customMemory = memoryDraft.trim()) }
                        Toast.makeText(context, "Kişisel hafıza kaydedildi", Toast.LENGTH_SHORT).show()
                    }
                ) {
                    Text("Hafızayı Kaydet", fontWeight = FontWeight.SemiBold)
                }
            }

            item {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = ClaudeColors.BorderSubtle)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Yapılandırılmış Hafıza (L0/L1/L2)", style = MaterialTheme.typography.titleMedium, color = ClaudeColors.TextPrimary)
                    Text("${activeMemories.size} kayıt", style = MaterialTheme.typography.labelSmall, color = ClaudeColors.TextMuted)
                }
                Text(
                    text = "Sohbetlerden öğrenilen kalıcı bilgiler SQLite FTS5 ile indekslenir. Yalnızca L0 özeti bağlama eklenir.",
                    style = MaterialTheme.typography.labelSmall,
                    color = ClaudeColors.TextSecondary
                )
            }

            if (activeMemories.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ClaudeColors.Surface,
                        border = BorderStroke(1.dp, ClaudeColors.BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Henüz yapılandırılmış hafıza kaydı yok. Sohbette Lityum'dan bir tercihi veya bilgiyi hatırlamasını isteyebilirsin.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ClaudeColors.TextMuted,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            } else {
                items(activeMemories, key = { it.id }) { memory ->
                    MemoryItemRow(
                        item = memory,
                        onDelete = { container.memoryDatabase.deleteMemory(memory.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun MemoryItemRow(item: MemoryItem, onDelete: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ClaudeColors.Surface,
        border = BorderStroke(1.dp, ClaudeColors.BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Surface(shape = RoundedCornerShape(6.dp), color = ClaudeColors.AccentSoft) {
                    Text(
                        text = item.topicKey,
                        style = MaterialTheme.typography.labelSmall,
                        color = ClaudeColors.AccentText,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Text(
                    text = item.l0Summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = ClaudeColors.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.DeleteOutline, contentDescription = "Hafızayı sil", tint = ClaudeColors.TextMuted, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    title: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ClaudeColors.Surface,
        border = BorderStroke(
            1.dp,
            if (granted) ClaudeColors.Success.copy(alpha = 0.4f) else ClaudeColors.Warning.copy(alpha = 0.4f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 13.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            Icon(icon, contentDescription = null, tint = ClaudeColors.TextSecondary, modifier = Modifier.size(20.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = ClaudeColors.TextPrimary)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(
                        imageVector = if (granted) Icons.Default.CheckCircle else Icons.Default.WarningAmber,
                        contentDescription = null,
                        tint = if (granted) ClaudeColors.Success else ClaudeColors.Warning,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (granted) "Etkin" else "İzin gerekli",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (granted) ClaudeColors.Success else ClaudeColors.Warning
                    )
                }
            }
            if (!granted) {
                OutlinedButton(shape = RoundedCornerShape(10.dp), onClick = onAction) {
                    Text(actionLabel)
                }
            }
        }
    }
}

private fun checkPerm(context: android.content.Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
