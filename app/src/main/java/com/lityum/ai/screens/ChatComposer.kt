package com.lityum.ai.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lityum.ai.components.ClaudeColors
import com.lityum.ai.components.LityumMotion
import com.lityum.ai.data.AgentProfile
import com.lityum.ai.data.ChatAttachment
import com.lityum.ai.data.ThinkingEffort

@Composable
fun ChatComposer(
    inputText: String,
    pendingAttachments: List<ChatAttachment>,
    thinkingEffort: ThinkingEffort,
    webSearchEnabled: Boolean,
    agentModeEnabled: Boolean,
    agentProfile: AgentProfile,
    isListening: Boolean,
    isStreaming: Boolean,
    onInputChange: (String) -> Unit,
    onOpenPlusMenu: () -> Unit,
    onToggleAgentMode: () -> Unit,
    onSelectAgentProfile: (AgentProfile) -> Unit,
    onRemoveAttachment: (ChatAttachment) -> Unit,
    onMicClick: () -> Unit,
    onPrimaryAction: () -> Unit
) {
    val canSend = inputText.isNotBlank() || pendingAttachments.isNotEmpty()
    val haptic = LocalHapticFeedback.current

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = ClaudeColors.SurfaceElevated,
        border = BorderStroke(
            width = 1.dp,
            color = when {
                isListening || agentModeEnabled -> ClaudeColors.Accent.copy(alpha = 0.7f)
                else -> ClaudeColors.BorderSubtle
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (pendingAttachments.isNotEmpty()) {
                ComposerAttachmentsBar(pendingAttachments, onRemoveAttachment)
            }

            AnimatedVisibility(visible = agentModeEnabled) {
                AgentProfileSelectorRow(agentProfile, onSelectAgentProfile)
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 40.dp, max = 140.dp)
                    .padding(horizontal = 2.dp, vertical = 2.dp),
                contentAlignment = Alignment.TopStart
            ) {
                if (inputText.isEmpty()) {
                    Text(
                        text = when {
                            isListening -> "Dinleniyor..."
                            agentModeEnabled -> "Ajan görevini tanımlayın (önce PLAN oluşturulur)..."
                            else -> "Lityum'a mesaj yazın..."
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (isListening) ClaudeColors.AccentText else ClaudeColors.TextMuted
                    )
                }
                BasicTextField(
                    value = inputText,
                    onValueChange = onInputChange,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = ClaudeColors.TextPrimary),
                    cursorBrush = SolidColor(ClaudeColors.Accent),
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = ClaudeColors.SurfaceActive,
                    onClick = onOpenPlusMenu,
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Add, contentDescription = "Sohbete ekle", tint = ClaudeColors.TextPrimary, modifier = Modifier.size(19.dp))
                    }
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (agentModeEnabled) ClaudeColors.AccentSoft else ClaudeColors.SurfaceActive,
                    border = BorderStroke(1.dp, if (agentModeEnabled) ClaudeColors.Accent else ClaudeColors.BorderSubtle),
                    onClick = { LityumMotion.tapHaptic(haptic); onToggleAgentMode() },
                    modifier = Modifier.height(32.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Default.AutoAwesome,
                            contentDescription = "Ajan modu",
                            tint = if (agentModeEnabled) ClaudeColors.AccentText else ClaudeColors.TextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Ajan",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (agentModeEnabled) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (agentModeEnabled) ClaudeColors.AccentText else ClaudeColors.TextSecondary
                        )
                    }
                }

                if (thinkingEffort != ThinkingEffort.OFF) {
                    Surface(
                        shape = CircleShape,
                        color = ClaudeColors.AccentSoft,
                        border = BorderStroke(1.dp, ClaudeColors.Accent.copy(alpha = 0.45f)),
                        onClick = onOpenPlusMenu,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Psychology, contentDescription = "Düşünme eforu", tint = ClaudeColors.AccentText, modifier = Modifier.size(16.dp))
                        }
                    }
                }

                if (webSearchEnabled) {
                    Surface(
                        shape = CircleShape,
                        color = ClaudeColors.SurfaceActive,
                        onClick = onOpenPlusMenu,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Language, contentDescription = "Web araması açık", tint = ClaudeColors.AccentText, modifier = Modifier.size(15.dp))
                        }
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                Surface(
                    shape = CircleShape,
                    color = if (isListening) ClaudeColors.DangerBg else ClaudeColors.SurfaceActive,
                    onClick = onMicClick,
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = "Sesli giriş",
                            tint = if (isListening) ClaudeColors.Danger else ClaudeColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                val primaryBg = when {
                    isStreaming -> ClaudeColors.DangerBg
                    canSend -> ClaudeColors.Accent
                    else -> ClaudeColors.SurfaceActive
                }
                val primaryFg = when {
                    isStreaming -> ClaudeColors.Danger
                    canSend -> ClaudeColors.OnAccent
                    else -> ClaudeColors.TextMuted
                }
                Surface(
                    shape = CircleShape,
                    color = primaryBg,
                    onClick = onPrimaryAction,
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isStreaming) Icons.Default.Stop else Icons.Default.ArrowUpward,
                            contentDescription = if (isStreaming) "Durdur" else "Gönder",
                            tint = primaryFg,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
        }
    }
}
