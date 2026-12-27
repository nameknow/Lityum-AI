package com.lityum.ai.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.lityum.ai.components.ClaudeColors
import com.lityum.ai.tools.mcp.McpApprovalPolicy
import com.lityum.ai.tools.mcp.McpServerConfig
import java.util.UUID

@Composable
internal fun McpServerDialog(
    initial: McpServerConfig?,
    onDismiss: () -> Unit,
    onSave: (McpServerConfig, String?, Boolean) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var url by remember { mutableStateOf(initial?.url.orEmpty()) }
    var token by remember { mutableStateOf("") }
    var clearToken by remember { mutableStateOf(false) }
    var allowLocal by remember { mutableStateOf(initial?.allowLocalNetwork ?: false) }
    var policy by remember { mutableStateOf(initial?.approvalPolicy ?: McpApprovalPolicy.ALWAYS_ASK) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = ClaudeColors.Accent,
        unfocusedBorderColor = ClaudeColors.BorderSubtle,
        focusedTextColor = ClaudeColors.TextPrimary,
        unfocusedTextColor = ClaudeColors.TextPrimary
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ClaudeColors.SurfaceElevated,
        titleContentColor = ClaudeColors.TextPrimary,
        title = { Text(if (initial == null) "Yeni MCP Sunucusu" else "MCP Sunucusunu Düzenle") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Sunucu Adı") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Streamable HTTP URL") },
                    placeholder = { Text("https://ornek.com/mcp") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it; if (it.isNotBlank()) clearToken = false },
                    label = { Text(if (initial?.hasAuthToken == true) "Bearer Token (değiştirmek için yaz)" else "Bearer Token (opsiyonel)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Yerel ağa / özel IP'ye izin ver", style = MaterialTheme.typography.bodySmall, color = ClaudeColors.TextSecondary)
                    Switch(checked = allowLocal, onCheckedChange = { allowLocal = it })
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        McpApprovalPolicy.ALWAYS_ASK to "Her zaman sor",
                        McpApprovalPolicy.TRUSTED to "Güvenilen"
                    ).forEach { (itemPolicy, label) ->
                        val selected = policy == itemPolicy
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) ClaudeColors.AccentSoft else ClaudeColors.Surface,
                            border = BorderStroke(1.dp, if (selected) ClaudeColors.Accent else ClaudeColors.BorderSubtle),
                            modifier = Modifier.weight(1f).clickable { policy = itemPolicy }
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) ClaudeColors.AccentText else ClaudeColors.TextSecondary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val config = McpServerConfig(
                        id = initial?.id ?: UUID.randomUUID().toString(),
                        name = name.trim(),
                        url = url.trim(),
                        enabled = initial?.enabled ?: true,
                        allowLocalNetwork = allowLocal,
                        approvalPolicy = policy,
                        hasAuthToken = initial?.hasAuthToken ?: false,
                        cachedTools = initial?.cachedTools.orEmpty(),
                        lastConnectedAtMs = initial?.lastConnectedAtMs
                    )
                    onSave(config, token.takeIf { it.isNotBlank() }, clearToken)
                },
                enabled = name.isNotBlank() && url.isNotBlank(),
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
