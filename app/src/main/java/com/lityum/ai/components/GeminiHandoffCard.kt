package com.lityum.ai.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lityum.ai.data.GeminiHandoffDraft
import com.lityum.ai.data.ProviderId

@Composable
fun GeminiHandoffCard(
    draft: GeminiHandoffDraft,
    isSending: Boolean,
    onApprove: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val borderColor = when (draft.status) {
        "SENT" -> ClaudeColors.Success.copy(alpha = 0.5f)
        "FAILED" -> ClaudeColors.Warning.copy(alpha = 0.5f)
        else -> ClaudeColors.Accent.copy(alpha = 0.55f)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ClaudeColors.Surface,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    BrandIcon(provider = ProviderId.GEMINI, size = 18.dp)
                    Column {
                        Text(
                            text = "Gemini Gönderim Onayı",
                            style = MaterialTheme.typography.titleSmall,
                            color = ClaudeColors.TextPrimary
                        )
                        val meta = listOfNotNull(
                            draft.targetMode.takeIf { it.isNotBlank() },
                            draft.targetModel.takeIf { it.isNotBlank() }
                        ).joinToString(" · ")
                        if (meta.isNotEmpty()) {
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.labelSmall,
                                color = ClaudeColors.AccentText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                IconButton(
                    onClick = {
                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cb?.setPrimaryClip(ClipData.newPlainText("Gemini Prompt", draft.prompt))
                        Toast.makeText(context, "Prompt kopyalandı", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = "Promptu kopyala",
                        tint = ClaudeColors.TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = ClaudeColors.Background,
                border = BorderStroke(1.dp, ClaudeColors.BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = draft.prompt,
                    style = MaterialTheme.typography.bodySmall,
                    color = ClaudeColors.TextPrimary,
                    modifier = Modifier.padding(10.dp)
                )
            }

            when (draft.status) {
                "PENDING" -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onCancel,
                            enabled = !isSending,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, ClaudeColors.BorderStrong),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.size(4.dp))
                            Text("İptal")
                        }
                        Button(
                            onClick = onApprove,
                            enabled = !isSending,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ClaudeColors.Accent,
                                contentColor = Color(0xFF1A110D)
                            ),
                            modifier = Modifier.weight(1.6f)
                        ) {
                            Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(
                                text = if (isSending) "Açılıyor..." else "Onayla ve Gönder",
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                "SENT" -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = ClaudeColors.Success,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = draft.resultNote ?: "Gemini'ye gönderildi.",
                            style = MaterialTheme.typography.labelSmall,
                            color = ClaudeColors.Success
                        )
                    }
                }
                "CANCELLED" -> {
                    Text(
                        text = "Gönderim iptal edildi.",
                        style = MaterialTheme.typography.labelSmall,
                        color = ClaudeColors.TextMuted
                    )
                }
                else -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.WarningAmber,
                                contentDescription = null,
                                tint = ClaudeColors.Warning,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = draft.resultNote ?: "Tamamlanamadı.",
                                style = MaterialTheme.typography.labelSmall,
                                color = ClaudeColors.Warning
                            )
                        }
                        OutlinedButton(
                            onClick = onApprove,
                            enabled = !isSending,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, ClaudeColors.BorderStrong)
                        ) {
                            Text("Tekrar Dene", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}
