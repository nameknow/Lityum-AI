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
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun ThinkingCard(
    thinkingText: String,
    isStreaming: Boolean = false,
    modifier: Modifier = Modifier
) {
    val hasContent = thinkingText.isNotBlank()
    if (!hasContent && !isStreaming) return
    var expanded by rememberSaveable { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = ClaudeColors.SurfaceLow,
        border = BorderStroke(1.dp, ClaudeColors.BorderSubtle)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (hasContent) {
                            Modifier.clickable {
                                LityumMotion.tapHaptic(haptic)
                                expanded = !expanded
                            }
                        } else Modifier
                    )
                    .padding(horizontal = 13.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Psychology,
                    contentDescription = "Düşünme süreci",
                    tint = ClaudeColors.Accent,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = if (isStreaming) "Düşünüyor..." else "Düşünme süreci",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    color = ClaudeColors.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                if (isStreaming) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = ClaudeColors.Accent
                    )
                }
                if (hasContent) {
                    Icon(
                        imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (expanded) "Daralt" else "Genişlet",
                        tint = ClaudeColors.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            AnimatedVisibility(
                visible = expanded && hasContent,
                enter = expandVertically(animationSpec = LityumMotion.CardExpandSpec),
                exit = shrinkVertically(animationSpec = LityumMotion.CardShrinkSpec)
            ) {
                Column {
                    HorizontalDivider(color = ClaudeColors.BorderSubtle)
                    Text(
                        text = thinkingText.trim(),
                        style = MaterialTheme.typography.bodySmall,
                        color = ClaudeColors.TextSecondary,
                        modifier = Modifier.padding(13.dp)
                    )
                }
            }
        }
    }
}
