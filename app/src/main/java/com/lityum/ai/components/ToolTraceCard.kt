package com.lityum.ai.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lityum.ai.data.ToolTraceItem

@Composable
fun ToolTraceCard(
    traces: List<ToolTraceItem>,
    modifier: Modifier = Modifier
) {
    if (traces.isEmpty()) return
    var expanded by rememberSaveable { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val errorCount = traces.count { it.isError }
    val headerText = buildString {
        append("${traces.size} araç adımı")
        if (errorCount > 0) append(" · $errorCount hata")
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = ClaudeColors.SurfaceLow,
        border = BorderStroke(
            1.dp,
            if (errorCount > 0) ClaudeColors.Danger.copy(alpha = 0.45f) else ClaudeColors.BorderSubtle
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        LityumMotion.tapHaptic(haptic)
                        expanded = !expanded
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (errorCount > 0) Icons.Default.ErrorOutline else Icons.Default.Build,
                    contentDescription = "Araç izi",
                    tint = if (errorCount > 0) ClaudeColors.Danger else ClaudeColors.AccentText,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = headerText,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = ClaudeColors.TextPrimary,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Daralt" else "Genişlet",
                    tint = ClaudeColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(animationSpec = LityumMotion.CardExpandSpec),
                exit = shrinkVertically(animationSpec = LityumMotion.CardShrinkSpec)
            ) {
                Column {
                    HorizontalDivider(color = ClaudeColors.BorderSubtle)
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        traces.forEachIndexed { idx, item ->
                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (item.isError) Icons.Default.ErrorOutline else Icons.Default.CheckCircle,
                                    contentDescription = if (item.isError) "Hata" else "Başarılı",
                                    tint = if (item.isError) ClaudeColors.Danger else ClaudeColors.Accent,
                                    modifier = Modifier.padding(top = 2.dp).size(13.dp)
                                )
                                Text(
                                    text = "${idx + 1}. ${item.summary}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = if (item.isError) ClaudeColors.Danger else ClaudeColors.TextSecondary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
