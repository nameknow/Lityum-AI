package com.lityum.ai.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lityum.ai.data.Conversation
import com.lityum.ai.data.MessageRole
import com.lityum.ai.data.ModelCatalog
import com.lityum.ai.data.ProviderId
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

private data class PeriodUsage(
    val tokens: Long = 0L,
    val cachedTokens: Long = 0L,
    val costUsd: Double = 0.0,
    val hasCost: Boolean = false
)

private data class ModelUsageRow(
    val provider: ProviderId?,
    val label: String,
    val tokens: Long,
    val costUsd: Double,
    val hasCost: Boolean,
    val replies: Int
)

private data class UsageSummary(
    val today: PeriodUsage,
    val month: PeriodUsage,
    val total: PeriodUsage,
    val byModel: List<ModelUsageRow>
)

@Composable
fun UsageStatsCard(
    conversations: List<Conversation>,
    modifier: Modifier = Modifier
) {
    val summary = remember(conversations) { computeUsageSummary(conversations) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ClaudeColors.Surface,
        border = BorderStroke(1.dp, ClaudeColors.BorderSubtle),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.BarChart,
                    contentDescription = null,
                    tint = ClaudeColors.Accent,
                    modifier = Modifier.size(18.dp)
                )
                Column {
                    Text(
                        text = "Kullanım ve Maliyet Özeti",
                        style = MaterialTheme.typography.titleSmall,
                        color = ClaudeColors.TextPrimary
                    )
                    Text(
                        text = "Kayıtlı sohbetlerdeki tahmini token ve USD kullanımı",
                        style = MaterialTheme.typography.labelSmall,
                        color = ClaudeColors.TextSecondary
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricTile("Bugün", summary.today, Modifier.weight(1f))
                MetricTile("Bu Ay", summary.month, Modifier.weight(1f))
                MetricTile("Toplam", summary.total, Modifier.weight(1f))
            }

            if (summary.byModel.isNotEmpty()) {
                HorizontalDivider(color = ClaudeColors.BorderSubtle)
                Text(
                    text = "Model Bazlı Döküm",
                    style = MaterialTheme.typography.labelMedium,
                    color = ClaudeColors.TextSecondary
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    summary.byModel.take(6).forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            row.provider?.let { BrandIcon(provider = it, size = 15.dp) }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = row.label,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = ClaudeColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${formatCompactTokens(row.tokens)} token · ${row.replies} yanıt",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ClaudeColors.TextMuted
                                )
                            }
                            Text(
                                text = if (row.hasCost) ModelCatalog.formatUsdCost(row.costUsd) else "—",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = ClaudeColors.AccentText
                            )
                        }
                    }
                }
            } else {
                Text(
                    text = "Henüz kayıtlı token kullanımı yok.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ClaudeColors.TextMuted
                )
            }
        }
    }
}

@Composable
private fun MetricTile(
    title: String,
    usage: PeriodUsage,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ClaudeColors.Background,
        border = BorderStroke(1.dp, ClaudeColors.BorderSubtle),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(title, style = MaterialTheme.typography.labelSmall, color = ClaudeColors.TextSecondary)
            Text(
                text = if (usage.hasCost) ModelCatalog.formatUsdCost(usage.costUsd) else "\$0",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = ClaudeColors.TextPrimary,
                maxLines = 1
            )
            Text(
                text = "${formatCompactTokens(usage.tokens)} tok",
                style = MaterialTheme.typography.labelSmall,
                color = ClaudeColors.TextMuted,
                maxLines = 1
            )
        }
    }
}

private fun computeUsageSummary(conversations: List<Conversation>): UsageSummary {
    val zone = ZoneId.systemDefault()
    val todayStart = LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli()
    val monthStart = LocalDate.now(zone).withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()

    var todayTok = 0L; var todayCache = 0L; var todayUsd = 0.0; var todayHasCost = false
    var monthTok = 0L; var monthCache = 0L; var monthUsd = 0.0; var monthHasCost = false
    var totalTok = 0L; var totalCache = 0L; var totalUsd = 0.0; var totalHasCost = false

    val modelMap = LinkedHashMap<String, ModelUsageRow>()

    for (convo in conversations) {
        for (msg in convo.messages) {
            if (msg.role != MessageRole.ASSISTANT || msg.isError) continue
            val tokens = ((msg.inputTokens ?: 0) + (msg.outputTokens ?: 0)).toLong()
            if (tokens <= 0L) continue
            val cached = (msg.cachedTokens ?: 0).toLong()
            val cost = ModelCatalog.estimateCostUsd(
                modelId = msg.modelId,
                modelLabel = msg.modelLabel,
                provider = msg.provider,
                inputTokens = msg.inputTokens,
                outputTokens = msg.outputTokens,
                cachedTokens = msg.cachedTokens
            )

            totalTok += tokens; totalCache += cached
            if (cost != null) { totalUsd += cost; totalHasCost = true }
            if (msg.timestampMs >= monthStart) {
                monthTok += tokens; monthCache += cached
                if (cost != null) { monthUsd += cost; monthHasCost = true }
            }
            if (msg.timestampMs >= todayStart) {
                todayTok += tokens; todayCache += cached
                if (cost != null) { todayUsd += cost; todayHasCost = true }
            }

            val label = msg.modelLabel?.takeIf { it.isNotBlank() } ?: msg.modelId ?: "Bilinmeyen Model"
            val key = "${msg.provider?.name.orEmpty()}|$label"
            val prev = modelMap[key]
            modelMap[key] = if (prev == null) {
                ModelUsageRow(msg.provider, label, tokens, cost ?: 0.0, cost != null, 1)
            } else {
                prev.copy(
                    tokens = prev.tokens + tokens,
                    costUsd = prev.costUsd + (cost ?: 0.0),
                    hasCost = prev.hasCost || cost != null,
                    replies = prev.replies + 1
                )
            }
        }
    }

    val sortedModels = modelMap.values.sortedWith(
        compareByDescending<ModelUsageRow> { it.costUsd }.thenByDescending { it.tokens }
    )
    return UsageSummary(
        today = PeriodUsage(todayTok, todayCache, todayUsd, todayHasCost),
        month = PeriodUsage(monthTok, monthCache, monthUsd, monthHasCost),
        total = PeriodUsage(totalTok, totalCache, totalUsd, totalHasCost),
        byModel = sortedModels
    )
}

private fun formatCompactTokens(tokens: Long): String = when {
    tokens >= 1_000_000L -> String.format(Locale.US, "%.2fM", tokens / 1_000_000.0)
    tokens >= 1_000L -> String.format(Locale.US, "%.1fK", tokens / 1_000.0)
    else -> tokens.toString()
}
