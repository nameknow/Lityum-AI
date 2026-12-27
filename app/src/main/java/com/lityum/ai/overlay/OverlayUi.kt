package com.lityum.ai.overlay

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Minimize
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.lityum.ai.components.BrandIcon
import com.lityum.ai.components.ClaudeColors
import com.lityum.ai.components.ThinkingCard
import java.io.File

@Composable
fun OverlayUi(
    controller: OverlayController,
    onContinueInApp: (String?) -> Unit,
    onClose: () -> Unit
) {
    val state by controller.state.collectAsState()
    val profiles by controller.profiles.collectAsState()
    val activeProfile = controller.activeProfile() ?: profiles.firstOrNull()

    if (state.isMinimized) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = ClaudeColors.Surface.copy(alpha = 0.96f),
            border = BorderStroke(1.dp, ClaudeColors.Accent.copy(alpha = 0.55f)),
            shadowElevation = 10.dp,
            modifier = Modifier
                .padding(12.dp)
                .clickable { controller.setMinimized(false) }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (activeProfile != null) {
                    BrandIcon(provider = activeProfile.provider, size = 20.dp)
                } else {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = ClaudeColors.Accent, modifier = Modifier.size(18.dp))
                }
                Text("Lityum AI", color = ClaudeColors.TextPrimary, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
                if (state.isStreaming) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = ClaudeColors.Accent)
                }
            }
        }
        return
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = ClaudeColors.Background.copy(alpha = 0.97f),
            border = BorderStroke(1.dp, ClaudeColors.BorderSubtle),
            shadowElevation = 14.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = ClaudeColors.SurfaceElevated,
                        border = BorderStroke(1.dp, ClaudeColors.BorderSubtle),
                        modifier = Modifier
                            .widthIn(max = 155.dp)
                            .clickable { controller.cycleProfile() }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (activeProfile != null) {
                                BrandIcon(provider = activeProfile.provider, size = 18.dp)
                                Text(
                                    text = activeProfile.label.ifBlank { activeProfile.modelId },
                                    color = ClaudeColors.TextPrimary,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            } else {
                                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = ClaudeColors.Accent, modifier = Modifier.size(16.dp))
                                Text("Lityum AI", color = ClaudeColors.TextPrimary, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    OverlayPill(
                        label = "Küçült",
                        icon = Icons.Default.Minimize,
                        onClick = { controller.setMinimized(true) }
                    )
                    OverlayPill(
                        label = "Uygulamada devam et",
                        icon = Icons.AutoMirrored.Filled.OpenInNew,
                        onClick = { onContinueInApp(state.conversationId) }
                    )
                    IconButton(onClick = onClose, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Kapat", tint = ClaudeColors.TextSecondary, modifier = Modifier.size(18.dp))
                    }
                }

                val hasBody = state.streamingText.isNotBlank() ||
                    state.streamingThinking.isNotBlank() ||
                    state.toolStatus != null ||
                    state.errorText != null ||
                    state.generatedImagePath != null

                if (hasBody) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (state.streamingThinking.isNotBlank() || (state.isStreaming && state.streamingText.isBlank())) {
                            ThinkingCard(
                                thinkingText = state.streamingThinking,
                                isStreaming = state.isStreaming && state.streamingText.isBlank()
                            )
                        }
                        state.toolStatus?.let { status ->
                            Text(status, style = MaterialTheme.typography.labelSmall, color = ClaudeColors.AccentText)
                        }
                        state.generatedImagePath?.let { imgPath ->
                            AsyncImage(
                                model = File(imgPath),
                                contentDescription = "Üretilen görsel",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 180.dp)
                                    .clip(RoundedCornerShape(14.dp))
                            )
                        }
                        if (state.streamingText.isNotBlank()) {
                            Text(
                                text = state.streamingText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = ClaudeColors.TextPrimary
                            )
                        }
                        state.errorText?.let { err ->
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodySmall,
                                color = ClaudeColors.Danger
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = ClaudeColors.SurfaceElevated,
                    border = BorderStroke(1.dp, if (state.isListening) ClaudeColors.Accent else ClaudeColors.BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            if (state.inputText.isEmpty()) {
                                Text(
                                    text = if (state.isListening) "Dinleniyor..." else "Lityum'a sor...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = ClaudeColors.TextMuted
                                )
                            }
                            BasicTextField(
                                value = state.inputText,
                                onValueChange = controller::updateInput,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(color = ClaudeColors.TextPrimary),
                                cursorBrush = SolidColor(ClaudeColors.Accent),
                                maxLines = 3,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = if (state.isListening) ClaudeColors.DangerBg else ClaudeColors.SurfaceActive,
                            onClick = controller::toggleVoiceInput,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Mic,
                                    contentDescription = "Sesli giriş",
                                    tint = if (state.isListening) ClaudeColors.Danger else ClaudeColors.TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Surface(
                            shape = CircleShape,
                            color = if (state.isStreaming) ClaudeColors.DangerBg else ClaudeColors.Accent,
                            onClick = { if (state.isStreaming) controller.stopStreaming() else controller.sendPrompt() },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (state.isStreaming) Icons.Default.Stop else Icons.Default.ArrowUpward,
                                    contentDescription = if (state.isStreaming) "Durdur" else "Gönder",
                                    tint = if (state.isStreaming) ClaudeColors.Danger else Color(0xFF1A110D),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OverlayPill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ClaudeColors.SurfaceElevated,
        border = BorderStroke(1.dp, ClaudeColors.BorderSubtle),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, contentDescription = null, tint = ClaudeColors.AccentText, modifier = Modifier.size(13.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = ClaudeColors.TextPrimary,
                maxLines = 1
            )
        }
    }
}
