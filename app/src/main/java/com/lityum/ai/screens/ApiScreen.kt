package com.lityum.ai.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lityum.ai.AppContainer
import com.lityum.ai.components.BrandIcon
import com.lityum.ai.components.ClaudeColors
import com.lityum.ai.data.ApiProfile
import com.lityum.ai.data.ProviderId

@Composable
fun ApiScreen(
    container: AppContainer,
    onOpenDrawer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val profiles by container.storage.profiles.collectAsState()
    val imageConfig by container.storage.imageConfig.collectAsState()

    var showDialog by remember { mutableStateOf(false) }
    var editingProfile by remember { mutableStateOf<ApiProfile?>(null) }

    val imageProviders = remember {
        listOf(ProviderId.GEMINI, ProviderId.OPENAI, ProviderId.HUGGINGFACE, ProviderId.OPENROUTER)
    }
    var imgProvider by remember(imageConfig.provider) { mutableStateOf(imageConfig.provider) }
    var imgModelId by remember(imageConfig.modelId) { mutableStateOf(imageConfig.modelId) }
    var imgApiKey by remember { mutableStateOf("") }
    var showImgKey by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        ScreenTopBar(
            title = "API Profilleri",
            onOpenDrawer = onOpenDrawer,
            trailing = {
                Button(
                    onClick = { editingProfile = null; showDialog = true },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ClaudeColors.Accent,
                        contentColor = Color(0xFF1A110D)
                    ),
                    modifier = Modifier.padding(end = 6.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.size(4.dp))
                    Text("Ekle", style = MaterialTheme.typography.labelLarge)
                }
            }
        )

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    text = "Anahtarlar Android Keystore AES-256-GCM ile cihazınızda şifrelenir.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ClaudeColors.TextSecondary
                )
            }

            if (profiles.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = ClaudeColors.Surface,
                        border = BorderStroke(1.dp, ClaudeColors.BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Default.Key, contentDescription = null, tint = ClaudeColors.Accent)
                            Text(
                                text = "Henüz kayıtlı API profili yok. Gemini, Anthropic, DeepSeek, OpenAI, Groq, OpenRouter veya Hugging Face ekleyin.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ClaudeColors.TextSecondary
                            )
                        }
                    }
                }
            } else {
                items(profiles, key = { it.id }) { profile ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = ClaudeColors.Surface,
                        border = BorderStroke(
                            1.dp,
                            if (profile.isDefault) ClaudeColors.Accent.copy(alpha = 0.6f) else ClaudeColors.BorderSubtle
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            BrandIcon(provider = profile.provider, size = 32.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = profile.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = ClaudeColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${profile.provider.displayName} • ${profile.modelId}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = ClaudeColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = {
                                container.storage.setDefaultProfile(profile.id)
                                Toast.makeText(context, "Varsayılan yapıldı: ${profile.label}", Toast.LENGTH_SHORT).show()
                            }) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = "Varsayılan yap",
                                    tint = if (profile.isDefault) ClaudeColors.Accent else ClaudeColors.TextMuted
                                )
                            }
                            IconButton(onClick = { editingProfile = profile; showDialog = true }) {
                                Icon(
                                    Icons.Default.Edit,
                                    contentDescription = "Düzenle",
                                    tint = ClaudeColors.TextSecondary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            IconButton(onClick = { container.storage.deleteApiProfile(profile.id) }) {
                                Icon(
                                    Icons.Default.DeleteOutline,
                                    contentDescription = "Sil",
                                    tint = ClaudeColors.Danger,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                }
            }

            item {
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = ClaudeColors.BorderSubtle)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Image, contentDescription = null, tint = ClaudeColors.Accent)
                    Text(
                        text = "Görsel Oluşturma API",
                        style = MaterialTheme.typography.titleMedium,
                        color = ClaudeColors.TextPrimary
                    )
                }
                Spacer(modifier = Modifier.size(4.dp))
                Text(
                    text = if (imageConfig.hasKey) "Durum: API anahtarı kayıtlı" else "Durum: Anahtar eklenmedi",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (imageConfig.hasKey) ClaudeColors.Success else ClaudeColors.Warning
                )
            }

            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = ClaudeColors.Surface,
                    border = BorderStroke(1.dp, ClaudeColors.BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            imageProviders.forEach { p ->
                                val isSel = imgProvider == p
                                FilterChip(
                                    selected = isSel,
                                    onClick = {
                                        imgProvider = p
                                        imgModelId = defaultImageModelFor(p)
                                    },
                                    leadingIcon = { BrandIcon(provider = p, size = 18.dp) },
                                    label = { Text(p.displayName, style = MaterialTheme.typography.labelLarge) },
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
                            value = imgModelId,
                            onValueChange = { imgModelId = it },
                            label = { Text("Görsel Model ID") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = imgApiKey,
                            onValueChange = { imgApiKey = it },
                            label = { Text(if (imageConfig.hasKey) "Yeni API Anahtarı (boş = mevcut korunur)" else "Görsel API Anahtarı") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            visualTransformation = if (showImgKey) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showImgKey = !showImgKey }) {
                                    Icon(
                                        imageVector = if (showImgKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = if (showImgKey) "Gizle" else "Göster"
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ClaudeColors.Accent,
                                    contentColor = Color(0xFF1A110D)
                                ),
                                onClick = {
                                    container.storage.saveImageConfig(imgProvider, imgModelId, imgApiKey.ifBlank { null })
                                    imgApiKey = ""
                                    Toast.makeText(context, "Görsel API ayarları kaydedildi", Toast.LENGTH_SHORT).show()
                                }
                            ) {
                                Text("Kaydet", fontWeight = FontWeight.SemiBold)
                            }
                            if (imageConfig.hasKey) {
                                OutlinedButton(
                                    shape = RoundedCornerShape(12.dp),
                                    onClick = {
                                        container.storage.deleteImageApiKey()
                                        Toast.makeText(context, "Görsel API anahtarı silindi", Toast.LENGTH_SHORT).show()
                                    }
                                ) {
                                    Text("Anahtarı Sil")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDialog) {
        ApiProfileDialog(
            initial = editingProfile,
            onSave = { label, provider, modelId, apiKey ->
                val target = editingProfile?.copy(label = label, provider = provider, modelId = modelId)
                    ?: ApiProfile(id = "", label = label, provider = provider, modelId = modelId)
                container.storage.saveApiProfile(target, apiKey)
                showDialog = false
                Toast.makeText(context, "Kaydedildi: $label", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showDialog = false }
        )
    }
}

private fun defaultImageModelFor(provider: ProviderId): String = when (provider) {
    ProviderId.GEMINI -> "imagen-4.0-generate-001"
    ProviderId.OPENAI -> "gpt-image-1"
    ProviderId.HUGGINGFACE -> "black-forest-labs/FLUX.1-schnell"
    ProviderId.OPENROUTER -> "google/gemini-2.5-flash-image-preview"
    else -> "imagen-4.0-generate-001"
}
