package com.lityum.ai.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lityum.ai.ai.ContextBreakdown
import com.lityum.ai.data.ModelCatalog
import java.util.Locale

@Composable
fun ContextPillBar(
    breakdown: ContextBreakdown,
    cacheHitPercent: Int,
    sessionCostUsd: Double,
    workspaceFileCount: Int,
    onOpenInspector: () -> Unit,
    onOpenWorkspace: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokLabel = if (breakdown.totalEstimatedTokens >= 1000) {
        String.format(Locale.US, "%.1fk", breakdown.totalEstimatedTokens / 1000f)
    } else {
        "${breakdown.totalEstimatedTokens}"
    }
    val costPart = if (sessionCostUsd > 0.0) " · ${ModelCatalog.formatUsdCost(sessionCostUsd)}" else ""
    val pillText = "$tokLabel · %$cacheHitPercent önbellek$costPart"
    val progressColor = when {
        breakdown.usageRatio >= 0.80f -> ClaudeColors.Danger
        breakdown.usageRatio >= 0.60f -> ClaudeColors.Warning
        else -> ClaudeColors.Accent
    }
    val animatedFill by animateFloatAsState(
        targetValue = breakdown.usageRatio.coerceIn(0.03f, 1f),
        animationSpec = LityumMotion.FloatSpringSpec,
        label = "ctx_ratio"
    )

    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = ClaudeColors.SurfaceLow,
            border = BorderStroke(1.dp, if (breakdown.shouldCompact) ClaudeColors.Warning.copy(alpha = 0.55f) else ClaudeColors.BorderSubtle),
            onClick = onOpenInspector,
            modifier = Modifier.weight(1f, fill = false)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Default.Bolt, contentDescription = null, tint = progressColor, modifier = Modifier.size(13.dp))
                Text(
                    text = pillText,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = ClaudeColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                LinearProgressIndicator(
                    progress = { animatedFill },
                    color = progressColor,
                    trackColor = ClaudeColors.BorderSubtle,
                    modifier = Modifier.width(34.dp).height(4.dp).clip(RoundedCornerShape(2.dp))
                )
            }
        }
        Spacer(modifier = Modifier.weight(1f))
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = ClaudeColors.SurfaceLow,
            border = BorderStroke(1.dp, ClaudeColors.BorderSubtle),
            onClick = onOpenWorkspace
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(Icons.Default.FolderOpen, contentDescription = "Çalışma alanı", tint = ClaudeColors.AccentText, modifier = Modifier.size(13.dp))
                Text("$workspaceFileCount", style = MaterialTheme.typography.labelSmall, color = ClaudeColors.TextSecondary)
            }
        }
    }
}
