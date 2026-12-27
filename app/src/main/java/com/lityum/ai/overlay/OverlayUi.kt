package com.lityum.ai.overlay

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Minimize
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.lityum.ai.components.BrandIcon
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
            color = Color(0xF012151E),
            border = BorderStroke(1.dp, Color(0xFF33446B)),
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
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = Color(0xFF7CA7FF), modifier = Modifier.size(18.dp))
                }
                Text("Lityum AI", color = Color(0xFFEAF0FB), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
                if (state.isStreaming) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = Color(0xFF7CA7FF))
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
            color = Color(0xF511141D),
            border = BorderStroke(1.dp, Color(0xFF2B354D)),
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
                        color = Color(0xFF1A2030),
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
                                    color = Color(0xFFE7EDF8),
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            } else {
                                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = Color(0xFF7CA7FF), modifier = Modifier.size(16.dp))
                                Text("Lityum AI", color = Color(0xFFE7EDF8), style = MaterialTheme.typography.labelMedium)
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
                        Icon(Icons.Default.Close, contentDescription = "Kapat", tint = Color(0xFFA0A9BE), modifier = Modifier.size(18.dp))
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
                            Text(status, style = MaterialTheme.typography.labelSmall, color = Color(0xFF8FB8FF))
                        }
                        state.generatedImagePath?.let { imgPath ->
                            AsyncImage(
                                model = File(imgPath),
                                contentDescription = "Uretilen gorsel",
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
                                color = Color(0xFFECF1FA)
                            )
                        }
                        state.errorText?.let { err ->
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFFF8F9A)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = state.inputText,
                        onValueChange = controller::updateInput,
                        placeholder = { Text("Lityum'a sor...") },
                        maxLines = 3,
                        shape = RoundedCornerShape(20.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color(0xFF4B7CF5),
                            unfocusedBorderColor = Color(0xFF2B344A),
                            focusedContainerColor = Color(0xFF171B26),
                            unfocusedContainerColor = Color(0xFF171B26)
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = controller::toggleVoiceInput,
                        modifier = Modifier
                            .size(42.dp)
                            .background(if (state.isListening) Color(0xFF4A1F26) else Color(0xFF1C2230), CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = "Sesli giris",
                            tint = if (state.isListening) Color(0xFFFF7A85) else Color(0xFFC3CCDF)
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = if (state.isStreaming) Color(0xFF7D2E38) else Color(0xFF2B62D6),
                        onClick = { if (state.isStreaming) controller.stopStreaming() else controller.sendPrompt() },
                        modifier = Modifier.size(42.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (state.isStreaming) Icons.Default.Stop else Icons.AutoMirrored.Filled.Send,
                                contentDescription = if (state.isStreaming) "Durdur" else "Gonder",
                                tint = Color.White,
                                modifier = Modifier.size(19.dp)
                            )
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
        color = Color(0xFF1C2436),
        border = BorderStroke(1.dp, Color(0xFF2F3E5E)),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, contentDescription = null, tint = Color(0xFFBBD2FF), modifier = Modifier.size(13.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFD6E3FA),
                maxLines = 1
            )
        }
    }
}
