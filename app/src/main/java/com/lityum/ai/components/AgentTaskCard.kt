package com.lityum.ai.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Functions
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lityum.ai.ai.AgentSessionSnapshot
import com.lityum.ai.data.AgentPhase
import com.lityum.ai.data.AgentProfile
import com.lityum.ai.data.AgentTaskStatus
import com.lityum.ai.data.BudgetApprovalPrompt
import com.lityum.ai.data.LoopGuardPrompt
import java.util.Locale

@Composable
fun AgentTaskCard(
    snapshot: AgentSessionSnapshot,
    pendingLoopGuard: LoopGuardPrompt?,
    pendingBudgetApproval: BudgetApprovalPrompt?,
    onApprovePlan: () -> Unit,
    onDismissPlan: () -> Unit,
    onResetToPlan: () -> Unit,
    onResolveLoop: (Boolean) -> Unit,
    onResolveBudget: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val hasTaskBody = snapshot.phase != AgentPhase.IDLE || !snapshot.planSummary.isNullOrBlank() || snapshot.tasks.isNotEmpty() || snapshot.lastVerifyReport != null
    if (!hasTaskBody && pendingLoopGuard == null && pendingBudgetApproval == null) return

    var expanded by rememberSaveable { mutableStateOf(true) }
    val haptic = LocalHapticFeedback.current
    val doneCount = snapshot.tasks.count { it.status == AgentTaskStatus.DONE }
    val totalCount = snapshot.tasks.size
    val targetProgress = if (totalCount > 0) doneCount.toFloat() / totalCount.toFloat() else if (snapshot.phase == AgentPhase.VERIFY) 1f else 0f
    val animatedProgress by animateFloatAsState(targetValue = targetProgress, animationSpec = LityumMotion.FloatSpringSpec, label = "agent_progress")

    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (hasTaskBody) {
            val profileIcon = when (snapshot.resolvedProfile) {
                AgentProfile.CODING -> Icons.Default.Code
                AgentProfile.RESEARCH -> Icons.Default.TravelExplore
                AgentProfile.LOGIC -> Icons.Default.Functions
                AgentProfile.AUTO -> Icons.Default.Code
            }
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ClaudeColors.SurfaceLow,
                border = BorderStroke(1.dp, if (snapshot.awaitingPlanApproval) ClaudeColors.Accent.copy(alpha = 0.65f) else ClaudeColors.BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable {
                            LityumMotion.tapHaptic(haptic); expanded = !expanded
                        }.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(profileIcon, contentDescription = null, tint = ClaudeColors.Accent, modifier = Modifier.size(17.dp))
                        Surface(shape = RoundedCornerShape(6.dp), color = ClaudeColors.AccentSoft) {
                            Text(
                                text = snapshot.phase.label.uppercase(Locale.getDefault()),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = ClaudeColors.AccentText,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = "${snapshot.resolvedProfile.label}" + if (totalCount > 0) " · $doneCount/$totalCount" else "",
                            style = MaterialTheme.typography.labelMedium,
                            color = ClaudeColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null, tint = ClaudeColors.TextSecondary, modifier = Modifier.size(18.dp))
                    }
                    if (totalCount > 0) {
                        LinearProgressIndicator(
                            progress = { animatedProgress },
                            color = ClaudeColors.Accent,
                            trackColor = ClaudeColors.BorderSubtle,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)
                        )
                    }
                    AnimatedVisibility(
                        visible = expanded,
                        enter = expandVertically(LityumMotion.CardExpandSpec),
                        exit = shrinkVertically(LityumMotion.CardShrinkSpec)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            snapshot.planSummary?.takeIf { it.isNotBlank() }?.let { summary ->
                                Text(summary, style = MaterialTheme.typography.bodySmall, color = ClaudeColors.TextSecondary, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            }
                            if (snapshot.tasks.isNotEmpty()) {
                                HorizontalDivider(color = ClaudeColors.BorderSubtle, modifier = Modifier.padding(vertical = 2.dp))
                                snapshot.tasks.forEach { task ->
                                    val (icon, tint) = when (task.status) {
                                        AgentTaskStatus.DONE -> Icons.Default.CheckCircle to ClaudeColors.Success
                                        AgentTaskStatus.IN_PROGRESS -> Icons.Default.Schedule to ClaudeColors.Accent
                                        AgentTaskStatus.FAILED -> Icons.Default.ErrorOutline to ClaudeColors.Danger
                                        AgentTaskStatus.PENDING -> Icons.Default.RadioButtonUnchecked to ClaudeColors.TextMuted
                                    }
                                    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.padding(top = 2.dp).size(14.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(task.title, style = MaterialTheme.typography.bodySmall, color = ClaudeColors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                            task.note?.takeIf { it.isNotBlank() }?.let {
                                                Text(it, style = MaterialTheme.typography.labelSmall, color = ClaudeColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                    }
                                }
                            }
                            snapshot.lastVerifyReport?.let { rep ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (rep.ok) ClaudeColors.SuccessBg else ClaudeColors.DangerBg,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "VERIFY: ${rep.summary}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (rep.ok) ClaudeColors.Success else ClaudeColors.Danger,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                    )
                                }
                            }
                            if (snapshot.awaitingPlanApproval) {
                                Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = onDismissPlan, shape = RoundedCornerShape(10.dp), modifier = Modifier.weight(1f)) {
                                        Text("İptal", color = ClaudeColors.TextSecondary)
                                    }
                                    Button(
                                        onClick = { LityumMotion.confirmHaptic(haptic); onApprovePlan() },
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = ClaudeColors.Accent, contentColor = ClaudeColors.OnAccent),
                                        modifier = Modifier.weight(1.4f)
                                    ) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Text(" Onayla ve Uygula", fontWeight = FontWeight.SemiBold, maxLines = 1)
                                    }
                                }
                            } else if (snapshot.phase == AgentPhase.EXECUTE || snapshot.phase == AgentPhase.VERIFY) {
                                Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) {
                                    OutlinedButton(
                                        onClick = { LityumMotion.tapHaptic(haptic); onResetToPlan() },
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Icon(Icons.Default.Refresh, contentDescription = null, tint = ClaudeColors.TextSecondary, modifier = Modifier.size(15.dp))
                                        Text(" Yeni Plan", color = ClaudeColors.TextSecondary, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        pendingLoopGuard?.let { prompt ->
            Surface(shape = RoundedCornerShape(14.dp), color = ClaudeColors.WarningBg, border = BorderStroke(1.dp, ClaudeColors.Warning.copy(alpha = 0.6f)), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.WarningAmber, contentDescription = null, tint = ClaudeColors.Warning, modifier = Modifier.size(17.dp))
                        Text("Döngü Kırıcı: ${prompt.toolName} (${prompt.repeatCount}x)", style = MaterialTheme.typography.labelLarge, color = ClaudeColors.Warning)
                    }
                    Text(prompt.previewArgs, style = MaterialTheme.typography.labelSmall, color = ClaudeColors.TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onResolveLoop(false) }, shape = RoundedCornerShape(10.dp), modifier = Modifier.weight(1f)) { Text("Durdur", color = ClaudeColors.TextPrimary) }
                        Button(onClick = { onResolveLoop(true) }, shape = RoundedCornerShape(10.dp), colors = ButtonDefaults.buttonColors(containerColor = ClaudeColors.Accent, contentColor = ClaudeColors.OnAccent), modifier = Modifier.weight(1f)) { Text("1 Kez Devam Et") }
                    }
                }
            }
        }

        pendingBudgetApproval?.let { prompt ->
            Surface(shape = RoundedCornerShape(14.dp), color = ClaudeColors.DangerBg, border = BorderStroke(1.dp, ClaudeColors.Danger.copy(alpha = 0.6f)), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.AccountBalanceWallet, contentDescription = null, tint = ClaudeColors.Danger, modifier = Modifier.size(17.dp))
                        Text(String.format(Locale.US, "Bütçe Eşiği Aşıldı ($%.4f / $%.2f)", prompt.spentUsd, prompt.budgetUsd), style = MaterialTheme.typography.labelLarge, color = ClaudeColors.Danger)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onResolveBudget(false) }, shape = RoundedCornerShape(10.dp), modifier = Modifier.weight(1f)) { Text("Durdur", color = ClaudeColors.TextPrimary) }
                        Button(onClick = { onResolveBudget(true) }, shape = RoundedCornerShape(10.dp), colors = ButtonDefaults.buttonColors(containerColor = ClaudeColors.Accent, contentColor = ClaudeColors.OnAccent), modifier = Modifier.weight(1f)) { Text("Devam Et") }
                    }
                }
            }
        }
    }
}
