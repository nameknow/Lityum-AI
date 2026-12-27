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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.lityum.ai.components.ThinkingCard
import com.lityum.ai.data.ChatAttachment
import com.lityum.ai.data.ChatMessage
import com.lityum.ai.data.MessageRole
import java.io.File

@Composable
fun ChatMessageBubble(
    message: ChatMessage,
    isStreaming: Boolean = false,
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
            modifier = Modifier.widthIn(max = 310.dp),
            horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (!isUser && (!message.thinkingText.isNullOrBlank() || isStreaming)) {
                ThinkingCard(
                    thinkingText = message.thinkingText.orEmpty(),
                    isStreaming = isStreaming && message.text.isEmpty()
                )
            }

            if (message.attachments.isNotEmpty()) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    message.attachments.forEach { attachment ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(
                                1.dp,
                                if (attachment.isAiGenerated) Color(0xFF3A5284) else Color(0xFF2B3242)
                            ),
                            color = Color(0xFF141720),
                            modifier = Modifier
                                .size(if (message.attachments.size == 1) 210.dp else 140.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onImageClick(attachment) }
                        ) {
                            AsyncImage(
                                model = File(attachment.localPath),
                                contentDescription = if (attachment.isAiGenerated) "Uretilen gorsel" else "Eklenen gorsel",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            if (message.text.isNotEmpty() || message.isError) {
                val containerColor = when {
                    message.isError -> Color(0xFF32181C)
                    isUser -> Color(0xFF203457)
                    else -> Color(0xFF161923)
                }
                val borderColor = when {
                    message.isError -> Color(0xFF7D2E38)
                    isUser -> Color(0xFF2F4B7E)
                    else -> Color(0xFF252B3B)
                }
                Surface(
                    shape = RoundedCornerShape(
                        topStart = 16.dp,
                        topEnd = 16.dp,
                        bottomStart = if (isUser) 16.dp else 4.dp,
                        bottomEnd = if (isUser) 4.dp else 16.dp
                    ),
                    color = containerColor,
                    border = BorderStroke(1.dp, borderColor)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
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
                                    tint = Color(0xFFFF8A95),
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Hata",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color(0xFFFF8A95)
                                )
                            }
                        }
                        Text(
                            text = message.text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (message.isError) Color(0xFFFFD6DA) else Color(0xFFEAF0FB)
                        )
                    }
                }
            }

            if (!isUser && !isStreaming && message.text.isNotBlank()) {
                IconButton(
                    onClick = {
                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cb?.setPrimaryClip(ClipData.newPlainText("Lityum AI", message.text))
                        Toast.makeText(context, "Mesaj kopyalandi", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = "Kopyala",
                        tint = Color(0xFF7D879C),
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}
