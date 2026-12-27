package com.lityum.ai.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lityum.ai.components.BrandIcon
import com.lityum.ai.data.ModelCatalog

@Composable
fun ModelsScreen(modifier: Modifier = Modifier) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text(
                text = "Modeller (USD / 1M Token)",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Gemini, Anthropic, OpenAI, DeepSeek ve Groq guncel bilgi tablosu",
                style = MaterialTheme.typography.bodySmall
            )
        }
        items(ModelCatalog.entries) { item ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    BrandIcon(provider = item.provider, size = 28.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.displayName, fontWeight = FontWeight.SemiBold)
                        Text(item.modelId, style = MaterialTheme.typography.labelSmall)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("In: ${item.inputPerMillionUsd}", style = MaterialTheme.typography.labelMedium)
                        Text("Out: ${item.outputPerMillionUsd}", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}
