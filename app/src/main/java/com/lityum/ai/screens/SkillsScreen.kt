package com.lityum.ai.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lityum.ai.AppContainer
import com.lityum.ai.components.ClaudeColors
import com.lityum.ai.data.LityumSkill
import com.lityum.ai.data.SkillInvocationMode

@Composable
fun SkillsScreen(
    container: AppContainer,
    onOpenDrawer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val skills by container.skillRepository.skills.collectAsState()
    var editingSkill by remember { mutableStateOf<LityumSkill?>(null) }
    var creatingNew by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        ScreenTopBar(
            title = "Beceriler",
            onOpenDrawer = onOpenDrawer,
            trailing = {
                IconButton(onClick = { container.skillRepository.resetBuiltIns() }) {
                    Icon(Icons.Default.RestartAlt, contentDescription = "Varsayılanları geri yükle", tint = ClaudeColors.TextSecondary)
                }
                IconButton(onClick = { creatingNew = true }) {
                    Icon(Icons.Default.Add, contentDescription = "Yeni beceri", tint = ClaudeColors.Accent)
                }
            }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ClaudeColors.Surface,
                    border = BorderStroke(1.dp, ClaudeColors.BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Sohbette /komut yazarak herhangi bir aktif beceriyi anında tetikleyebilirsin. 'Sadece /Komut' modu, otomatik bağlamda sıfır token harcar.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ClaudeColors.TextSecondary,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            items(skills, key = { it.id }) { skill ->
                SkillCard(
                    skill = skill,
                    onToggle = { enabled -> container.skillRepository.setEnabled(skill.id, enabled) },
                    onClick = { editingSkill = skill },
                    onDelete = { container.skillRepository.delete(skill.id) }
                )
            }
        }
    }

    if (creatingNew) {
        SkillEditorDialog(
            initial = null,
            onDismiss = { creatingNew = false },
            onSave = { id, name, desc, instructions, mode ->
                container.skillRepository.upsert(id, name, desc, instructions, enabled = true, invocationMode = mode)
                creatingNew = false
            }
        )
    }

    editingSkill?.let { target ->
        SkillEditorDialog(
            initial = target,
            onDismiss = { editingSkill = null },
            onSave = { _, name, desc, instructions, mode ->
                container.skillRepository.upsert(target.id, name, desc, instructions, target.enabled, mode)
                editingSkill = null
            }
        )
    }
}

@Composable
private fun SkillCard(
    skill: LityumSkill,
    onToggle: (Boolean) -> Unit,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val isSlashOnly = skill.invocationMode == SkillInvocationMode.SLASH_ONLY
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ClaudeColors.Surface,
        border = BorderStroke(1.dp, if (skill.enabled) ClaudeColors.BorderSubtle else ClaudeColors.BorderSubtle.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = skill.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = ClaudeColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        SkillBadge(
                            label = if (skill.isBuiltIn) "Yerleşik" else "Özel",
                            accent = !skill.isBuiltIn
                        )
                        SkillBadge(
                            label = if (isSlashOnly) "/${skill.id}" else "Otomatik",
                            accent = isSlashOnly
                        )
                    }
                    Text(
                        text = skill.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = ClaudeColors.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Switch(
                    checked = skill.enabled,
                    onCheckedChange = onToggle,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color(0xFF1A110D),
                        checkedTrackColor = ClaudeColors.Accent,
                        uncheckedThumbColor = ClaudeColors.TextSecondary,
                        uncheckedTrackColor = ClaudeColors.SurfaceElevated,
                        uncheckedBorderColor = ClaudeColors.BorderSubtle
                    )
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Komut: /${skill.id} · ${skill.instructions.length} karakter",
                    style = MaterialTheme.typography.labelSmall,
                    color = ClaudeColors.TextMuted
                )
                IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Sil", tint = ClaudeColors.TextMuted, modifier = Modifier.size(17.dp))
                }
            }
        }
    }
}

@Composable
private fun SkillBadge(label: String, accent: Boolean) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (accent) ClaudeColors.AccentSoft else ClaudeColors.SurfaceElevated
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (accent) ClaudeColors.AccentText else ClaudeColors.TextSecondary,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun SkillEditorDialog(
    initial: LityumSkill?,
    onDismiss: () -> Unit,
    onSave: (id: String, name: String, description: String, instructions: String, mode: SkillInvocationMode) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var desc by remember { mutableStateOf(initial?.description.orEmpty()) }
    var instructions by remember { mutableStateOf(initial?.instructions.orEmpty()) }
    var mode by remember { mutableStateOf(initial?.invocationMode ?: SkillInvocationMode.MODEL_AUTO) }
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = ClaudeColors.Accent,
        unfocusedBorderColor = ClaudeColors.BorderSubtle,
        focusedTextColor = ClaudeColors.TextPrimary,
        unfocusedTextColor = ClaudeColors.TextPrimary
    )
    val chipColors = FilterChipDefaults.filterChipColors(
        selectedContainerColor = ClaudeColors.AccentSoft,
        selectedLabelColor = ClaudeColors.AccentText,
        labelColor = ClaudeColors.TextSecondary
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ClaudeColors.SurfaceElevated,
        titleContentColor = ClaudeColors.TextPrimary,
        title = { Text(if (initial == null) "Yeni Beceri" else "Beceriyi Düzenle") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Beceri Adı") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = desc,
                    onValueChange = { desc = it },
                    label = { Text("Kısa Açıklama") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = mode == SkillInvocationMode.MODEL_AUTO,
                        onClick = { mode = SkillInvocationMode.MODEL_AUTO },
                        label = { Text("Model Otomatik") },
                        colors = chipColors
                    )
                    FilterChip(
                        selected = mode == SkillInvocationMode.SLASH_ONLY,
                        onClick = { mode = SkillInvocationMode.SLASH_ONLY },
                        label = { Text("Sadece /Komut") },
                        colors = chipColors
                    )
                }
                OutlinedTextField(
                    value = instructions,
                    onValueChange = { instructions = it },
                    label = { Text("Talimatlar") },
                    minLines = 4,
                    maxLines = 8,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp)
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(initial?.id ?: name, name, desc, instructions, mode) },
                enabled = name.isNotBlank() && desc.isNotBlank() && instructions.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = ClaudeColors.Accent, contentColor = Color(0xFF1A110D))
            ) {
                Text("Kaydet")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("İptal", color = ClaudeColors.TextSecondary)
            }
        }
    )
}
