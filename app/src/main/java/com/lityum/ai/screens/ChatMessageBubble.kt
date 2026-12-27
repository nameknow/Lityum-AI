package com.lityum.ai.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.lityum.ai.components.BrandIcon
import com.lityum.ai.components.ClaudeColors
import com.lityum.ai.components.ThinkingCard
import com.lityum.ai.data.ChatAttachment
import com.lityum.ai.data.ChatMessage
import com.lityum.ai.data.MessageRole
import java.io.File

@Composable
fun ChatMessageBubble(
    message: ChatMessage,
    isStreaming: Boolean = false,
    thinkingEnabled: Boolean = false,
    onImageClick: (ChatAttachment) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isUser = message.role == MessageRole.USER

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Column(
            modifier = if (isUser) Modifier.widthIn(max = 310.dp) else Modifier.fillMaxWidth(),
            horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!isUser && (!message.thinkingText.isNullOrBlank() || (isStreaming && thinkingEnabled && message.text.isEmpty()))) {
                ThinkingCard(
                    thinkingText = message.thinkingText.orEmpty(),
                    isStreaming = isStreaming && message.text.isEmpty()
                )
            } else if (!isUser && isStreaming && !thinkingEnabled && message.text.isEmpty() && !message.isError) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 2.dp, vertical = 4.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = ClaudeColors.Accent
                    )
                    Text(
                        text = "Yanıtlanıyor...",
                        style = MaterialTheme.typography.bodySmall,
                        color = ClaudeColors.TextSecondary
                    )
                }
            }

            if (message.attachments.isNotEmpty()) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    message.attachments.forEach { attachment ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(
                                1.dp,
                                if (attachment.isAiGenerated) ClaudeColors.Accent.copy(alpha = 0.5f) else ClaudeColors.BorderSubtle
                            ),
                            color = ClaudeColors.Surface,
                            modifier = Modifier
                                .size(if (message.attachments.size == 1) 220.dp else 148.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onImageClick(attachment) }
                        ) {
                            AsyncImage(
                                model = File(attachment.localPath),
                                contentDescription = if (attachment.isAiGenerated) "Üretilen görsel" else "Eklenen görsel",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            if (message.text.isNotEmpty() || message.isError) {
                if (isUser || message.isError) {
                    val containerColor = if (message.isError) ClaudeColors.DangerBg else ClaudeColors.SurfaceElevated
                    val borderColor = if (message.isError) ClaudeColors.Danger.copy(alpha = 0.5f) else ClaudeColors.BorderSubtle
                    Surface(
                        shape = RoundedCornerShape(
                            topStart = 20.dp,
                            topEnd = 20.dp,
                            bottomStart = if (isUser) 20.dp else 6.dp,
                            bottomEnd = if (isUser) 6.dp else 20.dp
                        ),
                        color = containerColor,
                        border = BorderStroke(1.dp, borderColor)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 15.dp, vertical = 11.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (message.isError) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ErrorOutline,
                                        contentDescription = "Hata",
                                        tint = ClaudeColors.Danger,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Hata",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = ClaudeColors.Danger
                                    )
                                }
                            }
                            Text(
                                text = message.text,
                                style = MaterialTheme.typography.bodyLarge,
                                color = ClaudeColors.TextPrimary
                            )
                        }
                    }
                } else {
                    Text(
                        text = message.text,
                        style = MaterialTheme.typography.bodyLarge,
                        color = ClaudeColors.TextPrimary,
                        modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp)
                    )
                }
            }

            if (!isUser && !isStreaming && message.text.isNotBlank() && !message.isError) {
                val tokenSummary = formatTokenUsage(message.inputTokens, message.outputTokens, message.cachedTokens)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        onClick = {
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cb?.setPrimaryClip(ClipData.newPlainText("Lityum AI", message.text))
                            Toast.makeText(context, "Mesaj kopyalandı", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = "Kopyala",
                            tint = ClaudeColors.TextMuted,
                            modifier = Modifier.size(15.dp)
                        )
                    }

                    if (message.provider != null || !message.modelLabel.isNullOrBlank() || tokenSummary != null) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(1.dp)
                        ) {
                            if (message.provider != null || !message.modelLabel.isNullOrBlank()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    message.provider?.let { prov ->
                                        BrandIcon(provider = prov, size = 13.dp)
                                    }
                                    message.modelLabel?.takeIf { it.isNotBlank() }?.let { label ->
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ClaudeColors.TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            if (tokenSummary != null) {
                                Text(
                                    text = tokenSummary,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ClaudeColors.TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatTokenUsage(input: Int?, output: Int?, cached: Int?): String? {
    val inVal = input ?: 0
    val outVal = output ?: 0
    val total = inVal + outVal
    if (total <= 0) return null
    val base = "$total token ($inVal giriş · $outVal çıkış)"
    return if (cached != null && cached > 0) "$base · $cached önbellek" else base
}
