package com.lityum.ai.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lityum.ai.components.ClaudeColors
import com.lityum.ai.components.LityumMotion
import com.lityum.ai.components.LityumPalette
import com.lityum.ai.components.LityumPalettes
import com.lityum.ai.data.ThemePaletteId

@Composable
internal fun SettingsThemeAndBudgetSection(
    selectedPalette: ThemePaletteId,
    sessionBudgetUsd: Double,
    onSelectPalette: (ThemePaletteId) -> Unit,
    onSelectBudget: (Double) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val rows = LityumPalettes.all.chunked(2)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Default.Palette, contentDescription = null, tint = ClaudeColors.Accent, modifier = Modifier.size(18.dp))
            Column {
                Text("Görünüm Teması", style = MaterialTheme.typography.titleMedium, color = ClaudeColors.TextPrimary)
                Text("4 küratörlü yüzey hiyerarşisi paleti", style = MaterialTheme.typography.labelSmall, color = ClaudeColors.TextSecondary)
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rows.forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    pair.forEach { palette ->
                        PaletteCard(
                            palette = palette,
                            selected = palette.id == selectedPalette,
                            onClick = {
                                LityumMotion.tapHaptic(haptic)
                                onSelectPalette(palette.id)
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = ClaudeColors.Surface,
            border = BorderStroke(1.dp, ClaudeColors.BorderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(13.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Default.AccountBalanceWallet,
                        contentDescription = null,
                        tint = ClaudeColors.Accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Column {
                        Text(
                            "Oturum Bütçe Koruyucusu",
                            style = MaterialTheme.typography.titleSmall,
                            color = ClaudeColors.TextPrimary
                        )
                        Text(
                            "Ajan döngüsü seçili USD eşiğine ulaşınca onay ister.",
                            style = MaterialTheme.typography.labelSmall,
                            color = ClaudeColors.TextSecondary
                        )
                    }
                }
                val presets = listOf(0.0 to "Sınırsız", 0.05 to "\$0.05", 0.25 to "\$0.25", 1.00 to "\$1.00")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presets.forEach { (value, label) ->
                        val active = kotlin.math.abs(sessionBudgetUsd - value) < 0.0001
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (active) ClaudeColors.AccentSoft else ClaudeColors.SurfaceLow,
                            border = BorderStroke(1.dp, if (active) ClaudeColors.Accent else ClaudeColors.BorderSubtle),
                            onClick = {
                                LityumMotion.tapHaptic(haptic)
                                onSelectBudget(value)
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(vertical = 8.dp)
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (active) ClaudeColors.AccentText else ClaudeColors.TextSecondary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PaletteCard(
    palette: LityumPalette,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) ClaudeColors.AccentSoft else ClaudeColors.Surface,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) ClaudeColors.Accent else ClaudeColors.BorderSubtle),
        onClick = onClick,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(11.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.size(16.dp).clip(CircleShape).background(palette.background))
                    Box(Modifier.size(16.dp).clip(CircleShape).background(palette.surfaceElevated))
                    Box(Modifier.size(16.dp).clip(CircleShape).background(palette.accent))
                }
                if (selected) {
                    Icon(
                        Icons.Default.CheckCircle,
                        contentDescription = "Seçili",
                        tint = ClaudeColors.Accent,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Text(
                text = palette.id.label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = ClaudeColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = palette.id.subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = ClaudeColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
