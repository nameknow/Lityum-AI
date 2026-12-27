package com.lityum.ai.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.lityum.ai.components.BrandIcon
import com.lityum.ai.components.ClaudeColors
import com.lityum.ai.data.ApiProfile
import com.lityum.ai.data.ChatAttachment
import com.lityum.ai.data.ThinkingEffort
import java.io.File

@Composable
fun ScreenTopBar(
    title: String,
    onOpenDrawer: () -> Unit,
    trailing: @Composable RowScope.() -> Unit = {}
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onOpenDrawer) {
                Icon(
                    imageVector = Icons.Default.Menu,
                    contentDescription = "Menüyü aç",
                    tint = ClaudeColors.TextPrimary
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = ClaudeColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 4.dp)
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                content = trailing
            )
        }
        HorizontalDivider(color = ClaudeColors.BorderSubtle)
    }
}

@Composable
fun ChatTopBar(
    activeProfile: ApiProfile?,
    onOpenDrawer: () -> Unit,
    onOpenModelPicker: () -> Unit,
    onNewChat: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onOpenDrawer) {
            Icon(
                imageVector = Icons.Default.Menu,
                contentDescription = "Menüyü aç",
                tint = ClaudeColors.TextPrimary
            )
        }
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = ClaudeColors.Surface,
                border = BorderStroke(1.dp, ClaudeColors.BorderSubtle),
                onClick = onOpenModelPicker
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (activeProfile != null) {
                        BrandIcon(provider = activeProfile.provider, size = 20.dp)
                        Text(
                            text = activeProfile.label.ifBlank { activeProfile.modelId },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelLarge,
                            color = ClaudeColors.TextPrimary,
                            modifier = Modifier.widthIn(max = 165.dp)
                        )
                    } else {
                        Text(
                            text = "Model Seç",
                            style = MaterialTheme.typography.labelLarge,
                            color = ClaudeColors.TextPrimary
                        )
                    }
                    Icon(
                        imageVector = Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = ClaudeColors.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        IconButton(onClick = onNewChat) {
            Icon(
                imageVector = Icons.Default.EditNote,
                contentDescription = "Yeni sohbet",
                tint = ClaudeColors.TextPrimary
            )
        }
    }
}

@Composable
fun ChatComposer(
    inputText: String,
    pendingAttachments: List<ChatAttachment>,
    thinkingEffort: ThinkingEffort,
    webSearchEnabled: Boolean,
    isListening: Boolean,
    isStreaming: Boolean,
    onInputChange: (String) -> Unit,
    onOpenPlusMenu: () -> Unit,
    onRemoveAttachment: (ChatAttachment) -> Unit,
    onMicClick: () -> Unit,
    onPrimaryAction: () -> Unit
) {
    val canSend = inputText.isNotBlank() || pendingAttachments.isNotEmpty()

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = ClaudeColors.SurfaceElevated,
        border = BorderStroke(
            width = 1.dp,
            color = if (isListening) ClaudeColors.Accent else ClaudeColors.BorderSubtle
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (pendingAttachments.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    pendingAttachments.forEach { att ->
                        Box(modifier = Modifier.size(60.dp)) {
                            AsyncImage(
                                model = File(att.localPath),
                                contentDescription = "Eklenen görsel",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(12.dp))
                            )
                            Surface(
                                shape = CircleShape,
                                color = Color(0xCC141310),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(2.dp)
                                    .size(20.dp)
                                    .clickable { onRemoveAttachment(att) }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Kaldır",
                                    tint = ClaudeColors.TextPrimary,
                                    modifier = Modifier.padding(3.dp)
                                )
                            }
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 42.dp, max = 140.dp)
                    .padding(horizontal = 2.dp, vertical = 2.dp),
                contentAlignment = Alignment.TopStart
            ) {
                if (inputText.isEmpty()) {
                    Text(
                        text = if (isListening) "Dinleniyor..." else "Lityum'a mesaj yazın...",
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
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = ClaudeColors.SurfaceActive,
                    onClick = onOpenPlusMenu,
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Sohbete ekle",
                            tint = ClaudeColors.TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                if (thinkingEffort != ThinkingEffort.OFF) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = ClaudeColors.AccentSoft,
                        border = BorderStroke(1.dp, ClaudeColors.Accent.copy(alpha = 0.45f)),
                        onClick = onOpenPlusMenu,
                        modifier = Modifier.height(32.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Psychology,
                                contentDescription = "Düşünme eforu",
                                tint = ClaudeColors.AccentText,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = thinkingEffort.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = ClaudeColors.AccentText
                            )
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
                            Icon(
                                imageVector = Icons.Default.Language,
                                contentDescription = "Web araması açık",
                                tint = ClaudeColors.AccentText,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                Surface(
                    shape = CircleShape,
                    color = if (isListening) ClaudeColors.DangerBg else ClaudeColors.SurfaceActive,
                    onClick = onMicClick,
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = "Sesli giriş",
                            tint = if (isListening) ClaudeColors.Danger else ClaudeColors.TextSecondary,
                            modifier = Modifier.size(19.dp)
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
                    canSend -> Color(0xFF1A110D)
                    else -> ClaudeColors.TextMuted
                }
                Surface(
                    shape = CircleShape,
                    color = primaryBg,
                    onClick = onPrimaryAction,
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isStreaming) Icons.Default.Stop else Icons.Default.ArrowUpward,
                            contentDescription = if (isStreaming) "Durdur" else "Gönder",
                            tint = primaryFg,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}
