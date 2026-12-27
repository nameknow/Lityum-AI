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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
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
import com.lityum.ai.data.ApiProfile
import com.lityum.ai.data.ProviderId

@Composable
fun ApiScreen(
    container: AppContainer,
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

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "API Profilleri",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Anahtarlar Android Keystore AES-256-GCM ile sifrelenir",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF9EA7BA)
                    )
                }
                Button(onClick = { editingProfile = null; showDialog = true }) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.size(4.dp))
                    Text("Ekle")
                }
            }
        }

        if (profiles.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF151822),
                    border = BorderStroke(1.dp, Color(0xFF252B3B)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.Key, contentDescription = null, tint = Color(0xFF7B879E))
                        Text(
                            text = "Henuz kayitli API profili yok. Gemini, Anthropic, DeepSeek, OpenAI, Groq, OpenRouter veya Hugging Face ekleyin.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFA3ACC0)
                        )
                    }
                }
            }
        } else {
            items(profiles, key = { it.id }) { profile ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF151822),
                    border = BorderStroke(1.dp, if (profile.isDefault) Color(0xFF3E65B0) else Color(0xFF252B3B)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        BrandIcon(provider = profile.provider, size = 30.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = profile.label,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${profile.provider.displayName} • ${profile.modelId}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = Color(0xFF8F99B0),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = {
                            container.storage.setDefaultProfile(profile.id)
                            Toast.makeText(context, "Varsayilan yapildi: ${profile.label}", Toast.LENGTH_SHORT).show()
                        }) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = "Varsayilan yap",
                                tint = if (profile.isDefault) Color(0xFF6EA8FE) else Color(0xFF495266)
                            )
                        }
                        IconButton(onClick = { editingProfile = profile; showDialog = true }) {
                            Icon(Icons.Default.Edit, contentDescription = "Duzenle", tint = Color(0xFFAEB7CC), modifier = Modifier.size(19.dp))
                        }
                        IconButton(onClick = { container.storage.deleteApiProfile(profile.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Sil", tint = Color(0xFFE07A85), modifier = Modifier.size(19.dp))
                        }
                    }
                }
            }
        }

        item {
            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = Color(0xFF23293A))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Image, contentDescription = null, tint = Color(0xFF8AB4F8))
                Text(
                    text = "Gorsel Olusturma API (Image Gen)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.size(4.dp))
            Text(
                text = if (imageConfig.hasKey) "Durum: API anahtari kayitli" else "Durum: Anahtar eklenmedi",
                style = MaterialTheme.typography.labelSmall,
                color = if (imageConfig.hasKey) Color(0xFF6FD3A4) else Color(0xFFE8A86C)
            )
        }

        item {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFF151822),
                border = BorderStroke(1.dp, Color(0xFF252B3B)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        imageProviders.forEach { p ->
                            FilterChip(
                                selected = imgProvider == p,
                                onClick = {
                                    imgProvider = p
                                    imgModelId = defaultImageModelFor(p)
                                },
                                leadingIcon = { BrandIcon(provider = p, size = 18.dp) },
                                label = { Text(p.displayName) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = Color(0xFF213152),
                                    selectedLabelColor = Color(0xFFD6E4FF)
                                )
                            )
                        }
                    }

                    OutlinedTextField(
                        value = imgModelId,
                        onValueChange = { imgModelId = it },
                        label = { Text("Gorsel Model ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = imgApiKey,
                        onValueChange = { imgApiKey = it },
                        label = { Text(if (imageConfig.hasKey) "Yeni API Anahtari (bos = mevcut korunur)" else "Gorsel API Anahtari") },
                        singleLine = true,
                        visualTransformation = if (showImgKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showImgKey = !showImgKey }) {
                                Icon(
                                    imageVector = if (showImgKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (showImgKey) "Gizle" else "Goster"
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                container.storage.saveImageConfig(imgProvider, imgModelId, imgApiKey.ifBlank { null })
                                imgApiKey = ""
                                Toast.makeText(context, "Gorsel API ayarlari kaydedildi", Toast.LENGTH_SHORT).show()
                            }
                        ) {
                            Text("Kaydet")
                        }
                        if (imageConfig.hasKey) {
                            OutlinedButton(onClick = {
                                container.storage.deleteImageApiKey()
                                Toast.makeText(context, "Gorsel API anahtari silindi", Toast.LENGTH_SHORT).show()
                            }) {
                                Text("Anahtari Sil")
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
