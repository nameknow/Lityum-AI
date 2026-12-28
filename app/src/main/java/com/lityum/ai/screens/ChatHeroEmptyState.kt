package com.lityum.ai.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Functions
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lityum.ai.R
import com.lityum.ai.components.ClaudeColors
import com.lityum.ai.components.LityumMotion
import com.lityum.ai.data.AgentProfile
import com.lityum.ai.data.InstalledModule
import com.lityum.ai.data.LityumSkill

@Composable
internal fun ChatHeroEmptyState(
    hasActiveProfile: Boolean,
    enabledModules: List<InstalledModule>,
    enabledSkills: List<LityumSkill>,
    onGoToApiTab: () -> Unit,
    onQuickLaunchAgent: (AgentProfile, String) -> Unit,
    onSelectSkillChip: (LityumSkill) -> Unit,
    onSelectModuleChip: (InstalledModule) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_lityum_logo),
            contentDescription = "Lityum AI",
            modifier = Modifier.size(56.dp)
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "Lityum AI",
            style = MaterialTheme.typography.headlineMedium,
            color = ClaudeColors.TextPrimary
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (!hasActiveProfile) {
                "Başlamak için sol menüdeki API bölümünden bir sağlayıcı anahtarı ekleyin."
            } else {
                "Yerel ajan modu, akıllı önbellek ve sıfır şişkinlik ile hazır."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = ClaudeColors.TextSecondary,
            textAlign = TextAlign.Center
        )

        if (!hasActiveProfile) {
            Spacer(modifier = Modifier.height(14.dp))
            Button(
                onClick = onGoToApiTab,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ClaudeColors.Accent,
                    contentColor = ClaudeColors.OnAccent
                )
            ) {
                Text("API Anahtarı Ekle", style = MaterialTheme.typography.labelLarge)
            }
        } else {
            Spacer(modifier = Modifier.height(22.dp))
            Text(
                text = "Ajan Modu Hızlı Başlat",
                style = MaterialTheme.typography.labelMedium,
                color = ClaudeColors.TextMuted,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                AgentLaunchCard(
                    icon = Icons.Default.Code,
                    title = "Kodlama Ajanı",
                    subtitle = "Yerel çalışma alanı, satır okuma, patch ve snapshot",
                    onClick = {
                        LityumMotion.tapHaptic(haptic)
                        onQuickLaunchAgent(AgentProfile.CODING, "Çalışma alanımda modern, tek dosyalık etkileşimli bir HTML/CSS/JS arayüzü planla.")
                    }
                )
                AgentLaunchCard(
                    icon = Icons.Default.TravelExplore,
                    title = "Araştırma Ajanı",
                    subtitle = "Paralel web, FTS5 belge ve hafıza sentezi",
                    onClick = {
                        LityumMotion.tapHaptic(haptic)
                        onQuickLaunchAgent(AgentProfile.RESEARCH, "Bu konuyu güncel kaynaklarla paralel araştır ve kaynaklı kısa bir özet çıkar: ")
                    }
                )
                AgentLaunchCard(
                    icon = Icons.Default.Functions,
                    title = "Mantık & Doğrulama",
                    subtitle = "Adım adım çözüm ve cihaz içi V8 kontrolü",
                    onClick = {
                        LityumMotion.tapHaptic(haptic)
                        onQuickLaunchAgent(AgentProfile.LOGIC, "Bu problemi adım adım analiz et ve mümkünse V8 ile deterministik doğrula: ")
                    }
                )
            }

            if (enabledModules.isNotEmpty()) {
                Spacer(modifier = Modifier.height(16.dp))
                SectionChipHeader("Aktif Modül Motorları (.lityum-mod)")
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    enabledModules.take(8).forEach { mod ->
                        QuickChip(
                            icon = Icons.Default.Extension,
                            label = mod.manifest.name,
                            onClick = { LityumMotion.tapHaptic(haptic); onSelectModuleChip(mod) }
                        )
                    }
                }
            }

            if (enabledSkills.isNotEmpty()) {
                Spacer(modifier = Modifier.height(14.dp))
                SectionChipHeader("Beceri Kısayolları (/skill)")
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    enabledSkills.take(10).forEach { skill ->
                        QuickChip(
                            icon = Icons.Default.AutoAwesome,
                            label = "/${skill.id}",
                            onClick = { LityumMotion.tapHaptic(haptic); onSelectSkillChip(skill) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AgentLaunchCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ClaudeColors.SurfaceLow,
        border = BorderStroke(1.dp, ClaudeColors.BorderSubtle),
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            Surface(shape = RoundedCornerShape(10.dp), color = ClaudeColors.AccentSoft, modifier = Modifier.size(34.dp)) {
                Icon(icon, contentDescription = null, tint = ClaudeColors.Accent, modifier = Modifier.padding(7.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = ClaudeColors.TextPrimary)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = ClaudeColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun SectionChipHeader(title: String) {
    Text(title, style = MaterialTheme.typography.labelMedium, color = ClaudeColors.TextMuted, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun QuickChip(icon: ImageVector, label: String, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ClaudeColors.Surface,
        border = BorderStroke(1.dp, ClaudeColors.BorderSubtle),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = null, tint = ClaudeColors.AccentText, modifier = Modifier.size(14.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = ClaudeColors.TextPrimary, maxLines = 1)
        }
    }
}
