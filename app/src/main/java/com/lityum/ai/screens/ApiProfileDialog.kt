package com.lityum.ai.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.lityum.ai.components.BrandIcon
import com.lityum.ai.components.ClaudeColors
import com.lityum.ai.data.ApiProfile
import com.lityum.ai.data.ProviderId

@Composable
fun ApiProfileDialog(
    initial: ApiProfile?,
    onSave: (label: String, provider: ProviderId, modelId: String, apiKey: String?) -> Unit,
    onDismiss: () -> Unit
) {
    val chatProviders = remember { ProviderId.entries.filterNot { it == ProviderId.CLOUDFLARE } }
    var provider by remember { mutableStateOf(initial?.provider ?: ProviderId.GEMINI) }
    var label by remember { mutableStateOf(initial?.label.orEmpty()) }
    var modelId by remember { mutableStateOf(initial?.modelId ?: defaultModelFor(provider)) }
    var apiKey by remember { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }

    val canSave = modelId.isNotBlank() && (initial != null || apiKey.isNotBlank())

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ClaudeColors.Surface,
        titleContentColor = ClaudeColors.TextPrimary,
        textContentColor = ClaudeColors.TextPrimary,
        shape = RoundedCornerShape(20.dp),
        title = {
            Text(
                text = if (initial == null) "Yeni API Profili" else "API Profilini Düzenle",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Sağlayıcı Seç (${chatProviders.size} Sağlayıcı)",
                    style = MaterialTheme.typography.labelMedium,
                    color = ClaudeColors.TextSecondary
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    chatProviders.forEach { item ->
                        FilterChip(
                            selected = provider == item,
                            onClick = {
                                val prevDefault = defaultModelFor(provider)
                                provider = item
                                if (initial == null && (modelId.isBlank() || modelId == prevDefault)) {
                                    modelId = defaultModelFor(item)
                                }
                            },
                            leadingIcon = { BrandIcon(provider = item, size = 18.dp) },
                            label = { Text(item.displayName) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ClaudeColors.SurfaceElevated,
                                labelColor = ClaudeColors.TextSecondary,
                                selectedContainerColor = ClaudeColors.AccentSoft,
                                selectedLabelColor = ClaudeColors.AccentText
                            )
                        )
                    }
                }
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Profil Adı (isteğe bağlı)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = modelId,
                    onValueChange = { modelId = it },
                    label = { Text("Model ID") },
                    placeholder = { Text(defaultModelFor(provider)) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = {
                        Text(if (initial == null) "API Anahtarı" else "Yeni API Anahtarı (boş bırakılırsa korunur)")
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showKey = !showKey }) {
                            Icon(
                                imageVector = if (showKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showKey) "Gizle" else "Göster"
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = canSave,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ClaudeColors.Accent,
                    contentColor = Color(0xFF1A110D)
                ),
                onClick = {
                    val cleanLabel = label.trim().ifBlank { "${provider.displayName} ${modelId.trim()}" }
                    onSave(cleanLabel, provider, modelId.trim(), apiKey.trim().ifBlank { null })
                }
            ) {
                Text("Kaydet")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("İptal", color = ClaudeColors.TextSecondary) }
        }
    )
}

fun defaultModelFor(provider: ProviderId): String = when (provider) {
    ProviderId.GEMINI -> "gemini-3.5-flash-lite"
    ProviderId.ANTHROPIC -> "claude-sonnet-5-6"
    ProviderId.DEEPSEEK -> "deepseek-flash"
    ProviderId.OPENAI -> "gpt-6.1-terra"
    ProviderId.GROQ -> "openai/gpt-oss-120b"
    ProviderId.OPENROUTER -> "openrouter/auto"
    ProviderId.HUGGINGFACE -> "meta-llama/Llama-3.3-70B-Instruct"
    ProviderId.CLOUDFLARE -> "@cf/black-forest-labs/flux-1-schnell"
}
