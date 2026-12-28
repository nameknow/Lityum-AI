package com.lityum.ai.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lityum.ai.ai.ContextBreakdown
import com.lityum.ai.data.ChatAttachment
import com.lityum.ai.data.ModelCatalog
import java.util.Locale

data class AttachmentRef(
    val messageId: String,
    val attachment: ChatAttachment
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContextInspectorSheet(
    breakdown: ContextBreakdown,
    anchorSummary: String?,
    sessionSpentUsd: Double,
    sessionBudgetUsd: Double,
    attachments: List<AttachmentRef>,
    onCompactNow: () -> Unit,
    onTogglePin: (messageId: String, localPath: String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Bağlam & Önbellek Denetçisi", style = MaterialTheme.typography.titleMedium, color = ClaudeColors.TextPrimary)
                    Text("${breakdown.totalEstimatedTokens} / ${breakdown.budgetTokens} tahmini token", style = MaterialTheme.typography.labelSmall, color = ClaudeColors.TextSecondary)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Kapat", tint = ClaudeColors.TextPrimary)
                }
            }

            Surface(shape = RoundedCornerShape(14.dp), color = ClaudeColors.Surface, border = BorderStroke(1.dp, ClaudeColors.BorderSubtle), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BreakdownRow("Sistem & Sabit Araç Şeması", breakdown.systemAndToolsTokens, breakdown.budgetTokens, ClaudeColors.Accent)
                    BreakdownRow("Anchor Özeti (Survival)", breakdown.anchorTokens, breakdown.budgetTokens, ClaudeColors.Success)
                    BreakdownRow("Sohbet Geçmişi", breakdown.historyTextTokens, breakdown.budgetTokens, ClaudeColors.TextSecondary)
                    BreakdownRow("Aktif Görseller", breakdown.imagesTokens, breakdown.budgetTokens, ClaudeColors.Warning)
                    BreakdownRow("Araç Gözlemleri", breakdown.toolObsTokens, breakdown.budgetTokens, ClaudeColors.AccentText)
                    if (breakdown.maskedSavedTokens > 0) {
                        Text(
                            text = "Observation Masking tasarrufu: ~${breakdown.maskedSavedTokens} token",
                            style = MaterialTheme.typography.labelSmall,
                            color = ClaudeColors.Success
                        )
                    }
                    if (sessionBudgetUsd > 0.0) {
                        HorizontalDivider(color = ClaudeColors.BorderSubtle)
                        Text(
                            text = String.format(Locale.US, "Oturum Bütçesi: %s / $%.2f", ModelCatalog.formatUsdCost(sessionSpentUsd), sessionBudgetUsd),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (sessionSpentUsd >= sessionBudgetUsd) ClaudeColors.Danger else ClaudeColors.TextSecondary
                        )
                    }
                }
            }

            Button(
                onClick = { onCompactNow(); onDismiss() },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ClaudeColors.Accent, contentColor = ClaudeColors.OnAccent),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Compress, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("  Bağlamı Sıkıştır (Survival Policy)", fontWeight = FontWeight.SemiBold)
            }

            if (!anchorSummary.isNullOrBlank()) {
                Surface(shape = RoundedCornerShape(12.dp), color = ClaudeColors.SurfaceLow, border = BorderStroke(1.dp, ClaudeColors.BorderSubtle), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Aktif Anchor Özeti", style = MaterialTheme.typography.labelMedium, color = ClaudeColors.AccentText)
                        Text(anchorSummary, style = MaterialTheme.typography.bodySmall, color = ClaudeColors.TextSecondary, maxLines = 6, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            if (attachments.isNotEmpty()) {
                Text("Medya ve Belgeler (Sabitleme)", style = MaterialTheme.typography.labelLarge, color = ClaudeColors.TextPrimary)
                Text("Sabitlenmeyen görseller 2 tur sonra bağlamdan çıkarılır.", style = MaterialTheme.typography.labelSmall, color = ClaudeColors.TextMuted)
                attachments.take(12).forEach { ref ->
                    val name = ref.attachment.displayName?.ifBlank { null } ?: ref.attachment.localPath.substringAfterLast('/')
                    Surface(shape = RoundedCornerShape(12.dp), color = ClaudeColors.SurfaceLow, border = BorderStroke(1.dp, ClaudeColors.BorderSubtle), modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.PushPin, contentDescription = null, tint = if (ref.attachment.isPinned) ClaudeColors.Accent else ClaudeColors.TextMuted, modifier = Modifier.size(16.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(name, style = MaterialTheme.typography.bodySmall, color = ClaudeColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val kind = if (ref.attachment.isImage) "Görsel" else if (ref.attachment.indexedDocId != null) "FTS5 Belge" else "Belge"
                                Text(kind, style = MaterialTheme.typography.labelSmall, color = ClaudeColors.TextMuted)
                            }
                            Switch(
                                checked = ref.attachment.isPinned,
                                onCheckedChange = { onTogglePin(ref.messageId, ref.attachment.localPath) },
                                colors = SwitchDefaults.colors(checkedThumbColor = ClaudeColors.OnAccent, checkedTrackColor = ClaudeColors.Accent)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BreakdownRow(label: String, tokens: Int, budget: Int, tint: androidx.compose.ui.graphics.Color) {
    val ratio = (tokens.toFloat() / budget.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = ClaudeColors.TextSecondary)
            Text("$tokens tok", style = MaterialTheme.typography.labelSmall, color = ClaudeColors.TextPrimary)
        }
        LinearProgressIndicator(
            progress = { ratio },
            color = tint,
            trackColor = ClaudeColors.BorderSubtle,
            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp))
        )
    }
}
