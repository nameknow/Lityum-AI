package com.lityum.ai.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.lityum.ai.components.BrandIcon
import com.lityum.ai.components.ClaudeColors
import com.lityum.ai.components.LityumMotion
import com.lityum.ai.components.MarkdownContent
import com.lityum.ai.components.StreamingCursor
import com.lityum.ai.components.ThinkingCard
import com.lityum.ai.components.ToolTraceCard
import com.lityum.ai.components.WebSourcesBar
import com.lityum.ai.data.ChatAttachment
import com.lityum.ai.data.ChatMessage
import com.lityum.ai.data.MessageRole
import com.lityum.ai.data.ModelCatalog
import java.io.File

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatMessageBubble(
    message: ChatMessage,
    isStreaming: Boolean = false,
    thinkingEnabled: Boolean = false,
    isBusy: Boolean = false,
    isLastAssistantMessage: Boolean = true,
    onImageClick: (ChatAttachment) -> Unit,
    onEditUserMessage: (ChatMessage) -> Unit = {},
    onRegenerate: (ChatMessage) -> Unit = {},
    onTryOtherModel: (ChatMessage) -> Unit = {},
    onPreviewCode: ((language: String, code: String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val isUser = message.role == MessageRole.USER
    var showUserActions by remember(message.id) { mutableStateOf(false) }
    var showOldAssistantActions by remember(message.id) { mutableStateOf(false) }

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Column(
            modifier = if (isUser) Modifier.widthIn(max = 310.dp) else Modifier.fillMaxWidth(),
            horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (!isUser && !message.thinkingText.isNullOrBlank()) {
                ThinkingCard(thinkingText = message.thinkingText, isStreaming = isStreaming && message.text.isEmpty())
            } else if (!isUser && isStreaming && message.text.isEmpty() && !message.isError) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 2.dp, vertical = 4.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = ClaudeColors.Accent)
                    Text(
                        text = if (thinkingEnabled) "Düşünüyor..." else "Yanıtlanıyor...",
                        style = MaterialTheme.typography.bodySmall,
                        color = ClaudeColors.TextSecondary
                    )
                }
            }

            if (!isUser && message.toolTraces.isNotEmpty()) {
                ToolTraceCard(traces = message.toolTraces)
            }

            if (message.attachments.isNotEmpty()) {
                val images = message.attachments.filter { it.isImage }
                val docs = message.attachments.filterNot { it.isImage }
                if (docs.isNotEmpty()) {
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        docs.forEach { doc ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = ClaudeColors.SurfaceLow,
                                border = BorderStroke(1.dp, if (doc.isPinned) ClaudeColors.Accent.copy(alpha = 0.55f) else ClaudeColors.BorderSubtle),
                                modifier = Modifier.widthIn(max = 240.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Outlined.Description, contentDescription = "Belge", tint = ClaudeColors.AccentText, modifier = Modifier.size(17.dp))
                                    Text(
                                        text = doc.displayName?.ifBlank { "Ekli Belge" } ?: "Ekli Belge",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = ClaudeColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (doc.isPinned) {
                                        Icon(Icons.Default.PushPin, contentDescription = "Sabitli", tint = ClaudeColors.Accent, modifier = Modifier.size(13.dp))
                                    }
                                }
                            }
                        }
                    }
                }
                if (images.isNotEmpty()) {
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        images.forEach { attachment ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, if (attachment.isAiGenerated || attachment.isPinned) ClaudeColors.Accent.copy(alpha = 0.5f) else ClaudeColors.BorderSubtle),
                                color = ClaudeColors.Surface,
                                modifier = Modifier
                                    .size(if (images.size == 1) 220.dp else 148.dp)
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
            }

            if (message.text.isNotEmpty() || message.isError) {
                if (isUser || message.isError) {
                    val containerColor = if (message.isError) ClaudeColors.DangerBg else ClaudeColors.SurfaceHigh
                    val borderColor = if (message.isError) ClaudeColors.Danger.copy(alpha = 0.5f) else ClaudeColors.BorderSubtle
                    val bubbleShape = RoundedCornerShape(
                        topStart = 20.dp, topEnd = 20.dp,
                        bottomStart = if (isUser) 20.dp else 6.dp,
                        bottomEnd = if (isUser) 6.dp else 20.dp
                    )
                    Surface(
                        shape = bubbleShape,
                        color = containerColor,
                        border = BorderStroke(1.dp, borderColor),
                        modifier = if (isUser && !isBusy) Modifier.clip(bubbleShape).clickable {
                            LityumMotion.tapHaptic(haptic); showUserActions = !showUserActions
                        } else Modifier
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 15.dp, vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (message.isError) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Default.ErrorOutline, contentDescription = "Hata", tint = ClaudeColors.Danger, modifier = Modifier.size(16.dp))
                                    Text("Hata", style = MaterialTheme.typography.labelMedium, color = ClaudeColors.Danger)
                                }
                            }
                            Text(message.text, style = MaterialTheme.typography.bodyLarge, color = ClaudeColors.TextPrimary)
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .combinedClickable(
                                onClick = {
                                    if (!isLastAssistantMessage && !isStreaming) {
                                        showOldAssistantActions = !showOldAssistantActions
                                    }
                                },
                                onLongClick = {
                                    if (!isStreaming) {
                                        LityumMotion.tapHaptic(haptic)
                                        showOldAssistantActions = true
                                    }
                                }
                            )
                            .padding(horizontal = 2.dp, vertical = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        MarkdownContent(markdown = message.text, onPreviewCode = onPreviewCode)
                        if (isStreaming) StreamingCursor()
                    }
                }
            }

            if (!isUser && message.webSources.isNotEmpty()) {
                WebSourcesBar(sources = message.webSources)
            }

            if (isUser && !isBusy && message.text.isNotBlank()) {
                AnimatedVisibility(visible = showUserActions) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        IconButton(onClick = { copyText(context, message.text); showUserActions = false }, modifier = Modifier.size(26.dp)) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Kopyala", tint = ClaudeColors.TextMuted, modifier = Modifier.size(14.dp))
                        }
                        IconButton(onClick = { showUserActions = false; onEditUserMessage(message) }, modifier = Modifier.size(26.dp)) {
                            Icon(Icons.Default.Edit, contentDescription = "Düzenle", tint = ClaudeColors.TextMuted, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }

            val showAssistantActions = !isUser && !isStreaming &&
                (message.text.isNotBlank() || message.isError) &&
                (isLastAssistantMessage || message.isError || showOldAssistantActions)

            AnimatedVisibility(visible = showAssistantActions) {
                val usageLine = formatTokenAndCost(message)
                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (!message.isError && message.text.isNotBlank()) {
                            IconButton(onClick = { copyText(context, message.text) }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.ContentCopy, contentDescription = "Kopyala", tint = ClaudeColors.TextMuted, modifier = Modifier.size(15.dp))
                            }
                        }
                        IconButton(onClick = { onRegenerate(message) }, enabled = !isBusy, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.Refresh, contentDescription = "Yeniden oluştur", tint = ClaudeColors.TextMuted, modifier = Modifier.size(16.dp))
                        }
                        IconButton(onClick = { onTryOtherModel(message) }, enabled = !isBusy, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.SwapHoriz, contentDescription = "Başka modelle dene", tint = ClaudeColors.TextMuted, modifier = Modifier.size(16.dp))
                        }
                        if (message.provider != null || !message.modelLabel.isNullOrBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.weight(1f).padding(start = 4.dp)
                            ) {
                                message.provider?.let { BrandIcon(provider = it, size = 13.dp) }
                                message.modelLabel?.takeIf { it.isNotBlank() }?.let { label ->
                                    Text(label, style = MaterialTheme.typography.labelSmall, color = ClaudeColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                    if (!message.isError && usageLine != null) {
                        Text(
                            text = usageLine,
                            style = MaterialTheme.typography.labelSmall,
                            color = ClaudeColors.TextMuted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun copyText(context: Context, text: String) {
    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    cb?.setPrimaryClip(ClipData.newPlainText("Lityum AI", text))
    Toast.makeText(context, "Mesaj kopyalandı", Toast.LENGTH_SHORT).show()
}

private fun formatTokenAndCost(message: ChatMessage): String? {
    val inVal = message.inputTokens ?: 0
    val outVal = message.outputTokens ?: 0
    val total = inVal + outVal
    if (total <= 0) return null
    val base = "$total token ($inVal giriş · $outVal çıkış)"
    val withCache = if (message.cachedTokens != null && message.cachedTokens > 0) "$base · ${message.cachedTokens} önbellek" else base
    val costUsd = ModelCatalog.estimateCostUsd(
        modelId = message.modelId,
        modelLabel = message.modelLabel,
        provider = message.provider,
        inputTokens = message.inputTokens,
        outputTokens = message.outputTokens,
        cachedTokens = message.cachedTokens
    )
    return if (costUsd != null) "$withCache · ${ModelCatalog.formatUsdCost(costUsd)}" else withCache
}
