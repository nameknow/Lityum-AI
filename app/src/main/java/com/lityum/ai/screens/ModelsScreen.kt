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
import com.lityum.ai.data.ModelCatalog
import com.lityum.ai.data.ModelCatalogItem
import com.lityum.ai.data.ProviderId

@Composable
fun ModelsScreen(modifier: Modifier = Modifier) {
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

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Modeller ve Fiyatlandirma",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "1M token basina USD ucretleri (Gemini, Anthropic, DeepSeek, OpenAI, Groq)",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF9EA7BA)
                )
            }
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
                    label = { Text("Tumu") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Color(0xFF213152),
                        selectedLabelColor = Color(0xFFD6E4FF)
                    )
                )
                allowedProviders.forEach { provider ->
                    FilterChip(
                        selected = selectedProvider == provider,
                        onClick = {
                            selectedProvider = if (selectedProvider == provider) null else provider
                        },
                        leadingIcon = { BrandIcon(provider = provider, size = 18.dp) },
                        label = { Text(provider.displayName) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Color(0xFF213152),
                            selectedLabelColor = Color(0xFFD6E4FF)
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
                    Toast.makeText(context, "Kopyalandi: $modelId", Toast.LENGTH_SHORT).show()
                }
            )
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
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF151822),
        border = BorderStroke(1.dp, Color(0xFF252B3B))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                BrandIcon(provider = item.provider, size = 30.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = item.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color(0xFF1F2B47)
                        ) {
                            Text(
                                text = item.tierTag,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF9AC0FF),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = item.modelId,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = Color(0xFF8C96AC)
                    )
                }
                IconButton(
                    onClick = { onCopyId(item.modelId) },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = "Model ID kopyala",
                        tint = Color(0xFFAAB4CA),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RatePill("Giris", item.inputPerMillionUsd, Color(0xFF1A2232), Modifier.weight(1f))
                RatePill("Cikis", item.outputPerMillionUsd, Color(0xFF1A2232), Modifier.weight(1f))
                RatePill("Onbellek", item.cachedInputUsd, Color(0xFF162722), Modifier.weight(1f))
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
        shape = RoundedCornerShape(8.dp),
        color = containerColor
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF96A0B5)
            )
            Spacer(modifier = Modifier.size(1.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFFE7ECF5)
            )
        }
    }
}
