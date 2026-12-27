package com.lityum.ai.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.lityum.ai.data.ThinkingEffort

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComposerMenuSheet(
    thinkingEffort: ThinkingEffort,
    webSearchEnabled: Boolean,
    onPickPhoto: () -> Unit,
    onPickDocument: () -> Unit,
    onSelectThinkingEffort: (ThinkingEffort) -> Unit,
    onToggleWebSearch: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ClaudeColors.Background,
        contentColor = ClaudeColors.TextPrimary,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = { BottomSheetDefaults.DragHandle(color = ClaudeColors.BorderSubtle) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Kapat", tint = ClaudeColors.TextPrimary)
                }
                Text(
                    text = "Sohbete ekle",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = ClaudeColors.TextPrimary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.size(48.dp))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                UploadTile(
                    icon = Icons.Default.PhotoLibrary,
                    title = "Fotoğraflar",
                    subtitle = "Görsel ekle",
                    onClick = { onDismiss(); onPickPhoto() },
                    modifier = Modifier.weight(1f)
                )
                UploadTile(
                    icon = Icons.Outlined.Description,
                    title = "Dosya",
                    subtitle = "PDF, TXT, kod",
                    onClick = { onDismiss(); onPickDocument() },
                    modifier = Modifier.weight(1f)
                )
            }

            val thinkingActive = thinkingEffort != ThinkingEffort.OFF
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = ClaudeColors.Surface,
                border = BorderStroke(1.dp, if (thinkingActive) ClaudeColors.Accent.copy(alpha = 0.45f) else ClaudeColors.BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (thinkingActive) ClaudeColors.AccentSoft else ClaudeColors.SurfaceElevated,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Psychology,
                                    contentDescription = "Düşünme modu",
                                    tint = if (thinkingActive) ClaudeColors.AccentText else ClaudeColors.TextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Düşünme eforu", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = ClaudeColors.TextPrimary)
                            Text(
                                text = thinkingEffort.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (thinkingActive) ClaudeColors.AccentText else ClaudeColors.TextSecondary
                            )
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ThinkingEffort.entries.forEach { effort ->
                            val selected = effort == thinkingEffort
                            val isAccent = selected && effort != ThinkingEffort.OFF
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = when {
                                    isAccent -> ClaudeColors.AccentSoft
                                    selected -> ClaudeColors.SurfaceActive
                                    else -> ClaudeColors.SurfaceElevated
                                },
                                border = BorderStroke(
                                    1.dp,
                                    when {
                                        isAccent -> ClaudeColors.Accent
                                        selected -> ClaudeColors.TextSecondary.copy(alpha = 0.5f)
                                        else -> ClaudeColors.BorderSubtle
                                    }
                                ),
                                onClick = { onSelectThinkingEffort(effort) },
                                modifier = Modifier.weight(1f).height(38.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = effort.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = when {
                                            isAccent -> ClaudeColors.AccentText
                                            selected -> ClaudeColors.TextPrimary
                                            else -> ClaudeColors.TextSecondary
                                        },
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = ClaudeColors.Surface,
                border = BorderStroke(1.dp, ClaudeColors.BorderSubtle),
                onClick = { onToggleWebSearch(!webSearchEnabled) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (webSearchEnabled) ClaudeColors.AccentSoft else ClaudeColors.SurfaceElevated,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Language,
                                contentDescription = "Web araması",
                                tint = if (webSearchEnabled) ClaudeColors.AccentText else ClaudeColors.TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Web araması", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = ClaudeColors.TextPrimary)
                        Text(
                            text = if (webSearchEnabled) "Gerektiğinde canlı bilgi arayabilir" else "Kapalı",
                            style = MaterialTheme.typography.bodySmall,
                            color = ClaudeColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = webSearchEnabled,
                        onCheckedChange = onToggleWebSearch,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color(0xFF1A110D),
                            checkedTrackColor = ClaudeColors.Accent,
                            uncheckedThumbColor = ClaudeColors.TextSecondary,
                            uncheckedTrackColor = ClaudeColors.SurfaceElevated,
                            uncheckedBorderColor = ClaudeColors.BorderSubtle
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun UploadTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = ClaudeColors.Surface,
        border = BorderStroke(1.dp, ClaudeColors.BorderSubtle),
        onClick = onClick,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(shape = CircleShape, color = ClaudeColors.SurfaceElevated, modifier = Modifier.size(42.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = title, tint = ClaudeColors.TextPrimary, modifier = Modifier.size(20.dp))
                }
            }
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = ClaudeColors.TextPrimary, maxLines = 1)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = ClaudeColors.TextSecondary, maxLines = 1)
        }
    }
}
