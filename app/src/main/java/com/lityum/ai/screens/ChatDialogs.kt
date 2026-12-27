package com.lityum.ai.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.lityum.ai.R
import com.lityum.ai.components.ClaudeColors

@Composable
internal fun ChatEmptyState(
    hasActiveProfile: Boolean,
    onGoToApiTab: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_lityum_logo),
                contentDescription = "Lityum AI",
                modifier = Modifier.size(58.dp)
            )
            Text(
                text = "Lityum AI",
                style = MaterialTheme.typography.headlineMedium,
                color = ClaudeColors.TextPrimary
            )
            Text(
                text = if (!hasActiveProfile) {
                    "Başlamak için sol menüdeki API bölümünden bir sağlayıcı anahtarı ekleyin."
                } else {
                    "Bugün nasıl yardımcı olabilirim?"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = ClaudeColors.TextSecondary,
                textAlign = TextAlign.Center
            )
            if (!hasActiveProfile) {
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = onGoToApiTab,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ClaudeColors.Accent,
                        contentColor = Color(0xFF1A110D)
                    )
                ) {
                    Text("API Anahtarı Ekle", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
internal fun EditMessageDialog(
    draftText: String,
    onDraftChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ClaudeColors.Surface,
        title = { Text("Mesajı Düzenle", color = ClaudeColors.TextPrimary) },
        text = {
            OutlinedTextField(
                value = draftText,
                onValueChange = onDraftChange,
                minLines = 3,
                maxLines = 8,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ClaudeColors.Accent,
                    contentColor = Color(0xFF1A110D)
                )
            ) {
                Text("Kaydet ve Gönder")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("İptal", color = ClaudeColors.TextSecondary)
            }
        }
    )
}
