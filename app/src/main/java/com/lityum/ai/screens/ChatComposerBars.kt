package com.lityum.ai.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.lityum.ai.components.ClaudeColors
import com.lityum.ai.data.AgentProfile
import com.lityum.ai.data.ChatAttachment
import java.io.File

@Composable
internal fun ComposerAttachmentsBar(
    attachments: List<ChatAttachment>,
    onRemoveAttachment: (ChatAttachment) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        attachments.forEach { att ->
            if (att.isImage) {
                Box(modifier = Modifier.size(60.dp)) {
                    AsyncImage(
                        model = File(att.localPath),
                        contentDescription = "Eklenen görsel",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp))
                    )
                    Surface(
                        shape = CircleShape,
                        color = Color(0xCC141310),
                        modifier = Modifier.align(Alignment.TopEnd).padding(2.dp).size(20.dp).clickable { onRemoveAttachment(att) }
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Kaldır", tint = Color.White, modifier = Modifier.padding(3.dp))
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ClaudeColors.Surface,
                    border = BorderStroke(1.dp, ClaudeColors.BorderSubtle),
                    modifier = Modifier.height(48.dp).widthIn(max = 220.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Outlined.Description, contentDescription = "Ekli belge", tint = ClaudeColors.AccentText, modifier = Modifier.size(18.dp))
                        Text(
                            text = att.displayName?.ifBlank { "Belge" } ?: "Belge",
                            style = MaterialTheme.typography.labelMedium,
                            color = ClaudeColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (att.indexedDocId != null) {
                            Text("FTS5", style = MaterialTheme.typography.labelSmall, color = ClaudeColors.Success)
                        }
                        if (att.isPinned) {
                            Icon(Icons.Default.PushPin, contentDescription = null, tint = ClaudeColors.Accent, modifier = Modifier.size(12.dp))
                        }
                        Surface(
                            shape = CircleShape,
                            color = ClaudeColors.SurfaceActive,
                            modifier = Modifier.size(20.dp).clickable { onRemoveAttachment(att) }
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Kaldır", tint = ClaudeColors.TextPrimary, modifier = Modifier.padding(3.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun AgentProfileSelectorRow(
    selectedProfile: AgentProfile,
    onSelectProfile: (AgentProfile) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AgentProfile.entries.forEach { profile ->
            val selected = profile == selectedProfile
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (selected) ClaudeColors.AccentSoft else ClaudeColors.Surface,
                border = BorderStroke(1.dp, if (selected) ClaudeColors.Accent else ClaudeColors.BorderSubtle),
                onClick = { onSelectProfile(profile) }
            ) {
                Text(
                    text = profile.label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) ClaudeColors.AccentText else ClaudeColors.TextSecondary,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}

@Composable
internal fun ToolStatusPill(status: String) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ClaudeColors.AccentSoft,
        border = BorderStroke(1.dp, ClaudeColors.Accent.copy(alpha = 0.35f)),
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 3.dp)
    ) {
        Text(
            text = status,
            style = MaterialTheme.typography.labelMedium,
            color = ClaudeColors.AccentText,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
        )
    }
}

@Composable
internal fun SlashSuggestionsRow(
    suggestions: List<com.lityum.ai.data.LityumSkill>,
    onSelect: (com.lityum.ai.data.LityumSkill) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        suggestions.forEach { skill ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = ClaudeColors.SurfaceElevated,
                border = BorderStroke(1.dp, ClaudeColors.Accent.copy(alpha = 0.45f)),
                modifier = Modifier.clickable { onSelect(skill) }
            ) {
                androidx.compose.foundation.layout.Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)) {
                    Text("/${skill.id}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = ClaudeColors.AccentText)
                    Text(skill.name, style = MaterialTheme.typography.labelSmall, color = ClaudeColors.TextSecondary)
                }
            }
        }
    }
}

internal fun computeSessionStats(messages: List<com.lityum.ai.data.ChatMessage>): Pair<Int, Double> {
    var totalIn = 0L
    var totalCached = 0L
    var spent = 0.0
    for (m in messages) {
        if (m.role != com.lityum.ai.data.MessageRole.ASSISTANT || m.isError) continue
        totalIn += (m.inputTokens ?: 0).toLong()
        totalCached += (m.cachedTokens ?: 0).toLong()
        spent += com.lityum.ai.data.ModelCatalog.estimateCostUsd(
            m.modelId, m.modelLabel, m.provider, m.inputTokens, m.outputTokens, m.cachedTokens
        ) ?: 0.0
    }
    val pct = if (totalIn > 0L) ((totalCached * 100L) / totalIn).toInt().coerceIn(0, 100) else 0
    return pct to spent
}
