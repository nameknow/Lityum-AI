package com.lityum.ai.overlay

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.lityum.ai.R
import com.lityum.ai.components.BrandIcon
import com.lityum.ai.components.ClaudeColors
import com.lityum.ai.components.ThinkingCard
import java.io.File

@Composable
fun OverlayUi(
    controller: OverlayController,
    onDragDelta: (Float, Float) -> Unit,
    onContinueInApp: (String?) -> Unit,
    onClose: () -> Unit
) {
    val state by controller.state.collectAsState()
    val profiles by controller.profiles.collectAsState()
    val activeProfile = controller.activeProfile() ?: profiles.firstOrNull()

    if (state.isMinimized) {
        Box(
            modifier = Modifier
                .padding(6.dp)
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        onDragDelta(dragAmount.x, dragAmount.y)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = CircleShape,
                color = ClaudeColors.Background.copy(alpha = 0.96f),
                border = BorderStroke(1.5.dp, ClaudeColors.Accent.copy(alpha = 0.75f)),
                shadowElevation = 10.dp,
                onClick = { controller.setMinimized(false) },
                modifier = Modifier.size(52.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_lityum_logo),
                        contentDescription = "Lityum AI'yi aç",
                        modifier = Modifier.size(28.dp)
                    )
                    if (state.isStreaming) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(48.dp),
                            strokeWidth = 2.dp,
                            color = ClaudeColors.Accent
                        )
                    }
                }
            }
        }
        return
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(4.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = ClaudeColors.Background.copy(alpha = 0.96f),
            border = BorderStroke(1.dp, ClaudeColors.BorderSubtle),
            shadowElevation = 14.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Draggable handle + compact header row
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(Unit) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                onDragDelta(dragAmount.x, dragAmount.y)
                            }
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(34.dp)
                            .height(3.5.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(ClaudeColors.BorderSubtle)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = ClaudeColors.SurfaceElevated,
                            border = BorderStroke(1.dp, ClaudeColors.BorderSubtle),
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .clickable { controller.cycleProfile() }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (activeProfile != null) {
                                    BrandIcon(provider = activeProfile.provider, size = 16.dp)
                                    Text(
                                        text = activeProfile.label.ifBlank { activeProfile.modelId },
                                        color = ClaudeColors.TextPrimary,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                } else {
                                    Image(
                                        painter = painterResource(id = R.drawable.ic_lityum_logo),
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Lityum AI",
                                        color = ClaudeColors.TextPrimary,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.weight(1f))

                        OverlayIconBtn(
                            icon = Icons.Default.Remove,
                            contentDescription = "Küçült",
                            tint = ClaudeColors.TextSecondary,
                            onClick = { controller.setMinimized(true) }
                        )
                        OverlayIconBtn(
                            icon = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = "Uygulamada aç",
                            tint = ClaudeColors.AccentText,
                            onClick = { onContinueInApp(state.conversationId) }
                        )
                        OverlayIconBtn(
                            icon = Icons.Default.Close,
                            contentDescription = "Kapat",
                            tint = ClaudeColors.Danger,
                            onClick = onClose
                        )
                    }
                }

                val hasBody = state.streamingText.isNotBlank() ||
                    state.streamingThinking.isNotBlank() ||
                    state.isStreaming ||
                    state.toolStatus != null ||
                    state.errorText != null ||
                    state.generatedImagePath != null

                if (hasBody) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 190.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (state.streamingThinking.isNotBlank() || (state.isStreaming && state.thinkingEnabled && state.streamingText.isBlank())) {
                            ThinkingCard(
                                thinkingText = state.streamingThinking,
                                isStreaming = state.isStreaming && state.streamingText.isBlank()
                            )
                        } else if (state.isStreaming && !state.thinkingEnabled && state.streamingText.isBlank() && state.errorText == null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(13.dp),
                                    strokeWidth = 2.dp,
                                    color = ClaudeColors.Accent
                                )
                                Text(
                                    text = "Yanıtlanıyor...",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ClaudeColors.TextSecondary
                                )
                            }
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
                                    .heightIn(max = 150.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                        }
                        if (state.streamingText.isNotBlank()) {
                            Text(
                                text = state.streamingText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = ClaudeColors.TextPrimary
                            )
                        }
                        if (!state.isStreaming && state.streamingText.isNotBlank()) {
                            val totalTok = state.lastInputTokens + state.lastOutputTokens
                            val metaText = buildString {
                                state.lastModelLabel?.let { append(it) }
                                if (totalTok > 0) {
                                    if (isNotEmpty()) append(" · ")
                                    append("$totalTok token")
                                }
                            }
                            if (metaText.isNotEmpty()) {
                                Text(
                                    text = metaText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ClaudeColors.TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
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

                // Compact input row
                val canSend = state.inputText.isNotBlank()
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = ClaudeColors.SurfaceElevated,
                    border = BorderStroke(1.dp, if (state.isListening) ClaudeColors.Accent else ClaudeColors.BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                            modifier = Modifier.size(32.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Mic,
                                    contentDescription = "Sesli giriş",
                                    tint = if (state.isListening) ClaudeColors.Danger else ClaudeColors.TextSecondary,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                        Surface(
                            shape = CircleShape,
                            color = when {
                                state.isStreaming -> ClaudeColors.DangerBg
                                canSend -> ClaudeColors.Accent
                                else -> ClaudeColors.SurfaceActive
                            },
                            onClick = { if (state.isStreaming) controller.stopStreaming() else controller.sendPrompt() },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (state.isStreaming) Icons.Default.Stop else Icons.Default.ArrowUpward,
                                    contentDescription = if (state.isStreaming) "Durdur" else "Gönder",
                                    tint = when {
                                        state.isStreaming -> ClaudeColors.Danger
                                        canSend -> Color(0xFF1A110D)
                                        else -> ClaudeColors.TextMuted
                                    },
                                    modifier = Modifier.size(17.dp)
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
private fun OverlayIconBtn(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = ClaudeColors.SurfaceElevated,
        border = BorderStroke(1.dp, ClaudeColors.BorderSubtle),
        onClick = onClick,
        modifier = Modifier.size(30.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
