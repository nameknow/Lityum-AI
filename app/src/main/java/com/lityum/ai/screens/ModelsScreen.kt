package com.lityum.ai.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lityum.ai.components.BrandIcon
import com.lityum.ai.components.ClaudeColors
import com.lityum.ai.data.ModelCatalog
import com.lityum.ai.data.ModelCatalogItem
import com.lityum.ai.data.ProviderId

@Composable
fun ModelsScreen(
    onOpenDrawer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    // Strictly show only catalog-enabled providers (never Hugging Face or OpenRouter).
    val allowedProviders = remember { ProviderId.entries.filter { it.showInModelCatalog } }
    var selectedProvider by remember { mutableStateOf<ProviderId?>(null) }

    val filteredModels = remember(selectedProvider) {
        ModelCatalog.entries.filter { item ->
            item.provider.showInModelCatalog &&
                (selectedProvider == null || item.provider == selectedProvider)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        ScreenTopBar(title = "Modeller", onOpenDrawer = onOpenDrawer)

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    text = "1M token başına USD ücretleri (Gemini, Anthropic, DeepSeek, OpenAI, Groq)",
                    style = MaterialTheme.typography.bodySmall,
                    color = ClaudeColors.TextSecondary
                )
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedProvider == null,
                        onClick = { selectedProvider = null },
                        label = { Text("Tümü", style = MaterialTheme.typography.labelLarge) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = ClaudeColors.Surface,
                            labelColor = ClaudeColors.TextSecondary,
                            selectedContainerColor = ClaudeColors.AccentSoft,
                            selectedLabelColor = ClaudeColors.AccentText
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selectedProvider == null,
                            borderColor = ClaudeColors.BorderSubtle,
                            selectedBorderColor = ClaudeColors.Accent.copy(alpha = 0.5f)
                        )
                    )
                    allowedProviders.forEach { provider ->
                        val isSelected = selectedProvider == provider
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                selectedProvider = if (isSelected) null else provider
                            },
                            leadingIcon = { BrandIcon(provider = provider, size = 19.dp) },
                            label = { Text(provider.displayName, style = MaterialTheme.typography.labelLarge) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ClaudeColors.Surface,
                                labelColor = ClaudeColors.TextSecondary,
                                selectedContainerColor = ClaudeColors.AccentSoft,
                                selectedLabelColor = ClaudeColors.AccentText
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isSelected,
                                borderColor = ClaudeColors.BorderSubtle,
                                selectedBorderColor = ClaudeColors.Accent.copy(alpha = 0.5f)
                            )
                        )
                    }
                }
            }

            items(filteredModels, key = { "${it.provider.name}:${it.modelId}" }) { item ->
                ModelPricingCard(
                    item = item,
                    onCopyId = { modelId ->
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(ClipData.newPlainText("Model ID", modelId))
                        Toast.makeText(context, "Kopyalandı: $modelId", Toast.LENGTH_SHORT).show()
                    }
                )
            }
        }
    }
}

@Composable
private fun ModelPricingCard(
    item: ModelCatalogItem,
    onCopyId: (String) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = ClaudeColors.Surface,
        border = BorderStroke(1.dp, ClaudeColors.BorderSubtle)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                BrandIcon(provider = item.provider, size = 32.dp)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = item.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            color = ClaudeColors.TextPrimary
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = ClaudeColors.AccentSoft
                        ) {
                            Text(
                                text = item.tierTag,
                                style = MaterialTheme.typography.labelSmall,
                                color = ClaudeColors.AccentText,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = item.modelId,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = ClaudeColors.TextMuted
                    )
                }
                IconButton(
                    onClick = { onCopyId(item.modelId) },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = "Model ID kopyala",
                        tint = ClaudeColors.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RatePill("Giriş", item.inputPerMillionUsd, ClaudeColors.SurfaceElevated, Modifier.weight(1f))
                RatePill("Çıkış", item.outputPerMillionUsd, ClaudeColors.SurfaceElevated, Modifier.weight(1f))
                RatePill("Önbellek", item.cachedInputUsd, ClaudeColors.SuccessBg, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun RatePill(
    label: String,
    value: String,
    containerColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = containerColor
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = ClaudeColors.TextSecondary
            )
            Spacer(modifier = Modifier.size(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = ClaudeColors.TextPrimary
            )
        }
    }
}
