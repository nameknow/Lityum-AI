package com.lityum.ai.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Image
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.lityum.ai.AppContainer
import com.lityum.ai.components.BrandIcon
import com.lityum.ai.components.ClaudeColors
import com.lityum.ai.data.ImageApiConfig
import com.lityum.ai.data.ProviderId

private data class ImageModelPreset(val label: String, val modelId: String)

@Composable
internal fun ImageApiSection(
    container: AppContainer,
    imageConfig: ImageApiConfig
) {
    val context = LocalContext.current
    val imageProviders = remember {
        listOf(
            ProviderId.CLOUDFLARE,
            ProviderId.GEMINI,
            ProviderId.OPENAI,
            ProviderId.HUGGINGFACE,
            ProviderId.OPENROUTER
        )
    }

    var imgProvider by remember(imageConfig.provider) { mutableStateOf(imageConfig.provider) }
    var imgModelId by remember(imageConfig.modelId) { mutableStateOf(imageConfig.modelId) }
    var imgAccountId by remember(imageConfig.accountId) { mutableStateOf(imageConfig.accountId) }
    var imgApiKey by remember { mutableStateOf("") }
    var showImgKey by remember { mutableStateOf(false) }

    val presets = remember(imgProvider) { imageModelPresetsFor(imgProvider) }
    val isCloudflare = imgProvider == ProviderId.CLOUDFLARE
    val statusText = when {
        !imageConfig.hasKey -> "Durum: Anahtar eklenmedi"
        imageConfig.provider == ProviderId.CLOUDFLARE && imageConfig.accountId.isBlank() ->
            "Durum: Cloudflare Account ID eksik"
        else -> "Durum: ${imageConfig.provider.displayName} hazır (${imageConfig.modelId})"
    }
    val statusReady = imageConfig.hasKey &&
        (imageConfig.provider != ProviderId.CLOUDFLARE || imageConfig.accountId.isNotBlank())

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = ClaudeColors.BorderSubtle)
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
        Text(
            text = statusText,
            style = MaterialTheme.typography.labelMedium,
            color = if (statusReady) ClaudeColors.Success else ClaudeColors.Warning
        )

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
                        FilterChip(
                            selected = imgProvider == p,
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

                if (presets.isNotEmpty()) {
                    Text(
                        text = "Hazır Modeller",
                        style = MaterialTheme.typography.labelSmall,
                        color = ClaudeColors.TextSecondary
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        presets.forEach { preset ->
                            FilterChip(
                                selected = imgModelId.trim().equals(preset.modelId, ignoreCase = true),
                                onClick = { imgModelId = preset.modelId },
                                label = { Text(preset.label, style = MaterialTheme.typography.labelMedium) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = ClaudeColors.SurfaceElevated,
                                    labelColor = ClaudeColors.TextSecondary,
                                    selectedContainerColor = ClaudeColors.AccentSoft,
                                    selectedLabelColor = ClaudeColors.AccentText
                                )
                            )
                        }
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

                if (isCloudflare) {
                    OutlinedTextField(
                        value = imgAccountId,
                        onValueChange = { imgAccountId = it },
                        label = { Text("Cloudflare Account ID") },
                        placeholder = { Text("Dashboard > Workers AI > Account ID") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                OutlinedTextField(
                    value = imgApiKey,
                    onValueChange = { imgApiKey = it },
                    label = {
                        Text(
                            if (imageConfig.hasKey) "Yeni API Anahtarı (boş = mevcut korunur)"
                            else if (isCloudflare) "Cloudflare Workers AI API Token"
                            else "Görsel API Anahtarı"
                        )
                    },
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

                Spacer(modifier = Modifier.size(2.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ClaudeColors.Accent,
                            contentColor = Color(0xFF1A110D)
                        ),
                        onClick = {
                            if (isCloudflare && imgAccountId.isBlank()) {
                                Toast.makeText(context, "Cloudflare için Account ID girin.", Toast.LENGTH_SHORT).show()
                                return@Button
                            }
                            container.storage.saveImageConfig(
                                provider = imgProvider,
                                modelId = imgModelId,
                                apiKeyPlaintext = imgApiKey.ifBlank { null },
                                accountId = if (isCloudflare) imgAccountId else ""
                            )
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

private fun defaultImageModelFor(provider: ProviderId): String = when (provider) {
    ProviderId.CLOUDFLARE -> "@cf/black-forest-labs/flux-1-schnell"
    ProviderId.GEMINI -> "imagen-4.0-generate-001"
    ProviderId.OPENAI -> "gpt-image-1"
    ProviderId.HUGGINGFACE -> "black-forest-labs/FLUX.1-schnell"
    ProviderId.OPENROUTER -> "google/gemini-2.5-flash-image-preview"
    else -> "imagen-4.0-generate-001"
}

private fun imageModelPresetsFor(provider: ProviderId): List<ImageModelPreset> = when (provider) {
    ProviderId.CLOUDFLARE -> listOf(
        ImageModelPreset("FLUX.1 Schnell", "@cf/black-forest-labs/flux-1-schnell"),
        ImageModelPreset("FLUX.2 Dev", "@cf/black-forest-labs/flux-2-dev"),
        ImageModelPreset("FLUX.2 Klein 4B", "@cf/black-forest-labs/flux-2-klein-4b"),
        ImageModelPreset("Lucid Origin", "@cf/leonardo/lucid-origin"),
        ImageModelPreset("Phoenix 1.0", "@cf/leonardo/phoenix-1.0"),
        ImageModelPreset("SDXL Lightning", "@cf/bytedance/stable-diffusion-xl-lightning")
    )
    ProviderId.GEMINI -> listOf(
        ImageModelPreset("Imagen 4", "imagen-4.0-generate-001"),
        ImageModelPreset("Imagen 4 Fast", "imagen-4.0-fast-generate-001"),
        ImageModelPreset("Gemini 2.5 Flash Image", "gemini-2.5-flash-image-preview")
    )
    ProviderId.OPENAI -> listOf(
        ImageModelPreset("GPT Image 1", "gpt-image-1"),
        ImageModelPreset("DALL-E 3", "dall-e-3")
    )
    ProviderId.HUGGINGFACE -> listOf(
        ImageModelPreset("FLUX.1 Schnell", "black-forest-labs/FLUX.1-schnell"),
        ImageModelPreset("FLUX.1 Dev", "black-forest-labs/FLUX.1-dev")
    )
    ProviderId.OPENROUTER -> listOf(
        ImageModelPreset("Gemini 2.5 Flash Image", "google/gemini-2.5-flash-image-preview"),
        ImageModelPreset("GPT-5 Image Mini", "openai/gpt-5-image-mini")
    )
    else -> emptyList()
}
