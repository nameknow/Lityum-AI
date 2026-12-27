package com.lityum.ai.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lityum.ai.AppContainer
import com.lityum.ai.components.ClaudeColors
import com.lityum.ai.tools.mcp.McpApprovalPolicy
import com.lityum.ai.tools.mcp.McpServerConfig
import kotlinx.coroutines.launch

@Composable
fun McpScreen(
    container: AppContainer,
    onOpenDrawer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val servers by container.mcpRepository.servers.collectAsState()

    var editingServer by remember { mutableStateOf<McpServerConfig?>(null) }
    var creatingNew by remember { mutableStateOf(false) }
    var testingServerId by remember { mutableStateOf<String?>(null) }
    var statusByServer by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    Column(modifier = modifier.fillMaxSize()) {
        ScreenTopBar(
            title = "MCP Sunucuları",
            onOpenDrawer = onOpenDrawer,
            trailing = {
                IconButton(onClick = { creatingNew = true }) {
                    Icon(Icons.Default.Add, contentDescription = "MCP sunucusu ekle", tint = ClaudeColors.Accent)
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
                        text = "Uzak Streamable HTTP MCP sunucularını bağlayarak Lityum'a dış araçlar ekleyebilirsin. Token'lar Android Keystore ile şifrelenir.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ClaudeColors.TextSecondary,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            if (servers.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = ClaudeColors.Surface,
                        border = BorderStroke(1.dp, ClaudeColors.BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Henüz MCP sunucusu yok", style = MaterialTheme.typography.titleSmall, color = ClaudeColors.TextPrimary)
                            Text(
                                text = "Sağ üstteki + butonundan bir HTTPS MCP uç noktası ekleyip araçlarını keşfedebilirsin.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ClaudeColors.TextSecondary
                            )
                        }
                    }
                }
            }

            items(servers, key = { it.id }) { server ->
                McpServerCard(
                    server = server,
                    isTesting = testingServerId == server.id,
                    statusMessage = statusByServer[server.id],
                    onToggle = { enabled -> container.mcpRepository.setEnabled(server.id, enabled) },
                    onEdit = { editingServer = server },
                    onDelete = {
                        container.mcpHttpClient.clearSession(server.id)
                        container.mcpRepository.delete(server.id)
                    },
                    onDiscover = {
                        testingServerId = server.id
                        scope.launch {
                            val res = container.mcpHttpClient.discoverTools(server)
                            testingServerId = null
                            res.fold(
                                onSuccess = { tools ->
                                    val msg = "${tools.size} araç keşfedildi"
                                    statusByServer = statusByServer + (server.id to msg)
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                },
                                onFailure = { err ->
                                    val msg = err.message ?: "Bağlantı hatası"
                                    statusByServer = statusByServer + (server.id to msg)
                                }
                            )
                        }
                    }
                )
            }
        }
    }

    if (creatingNew || editingServer != null) {
        McpServerDialog(
            initial = editingServer,
            onDismiss = {
                creatingNew = false
                editingServer = null
            },
            onSave = { config, tokenInput, clearToken ->
                container.mcpRepository.upsert(config, newAuthToken = tokenInput, clearAuthToken = clearToken)
                container.mcpHttpClient.clearSession(config.id)
                creatingNew = false
                editingServer = null
            }
        )
    }
}

@Composable
private fun McpServerCard(
    server: McpServerConfig,
    isTesting: Boolean,
    statusMessage: String?,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDiscover: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ClaudeColors.Surface,
        border = BorderStroke(1.dp, if (server.enabled) ClaudeColors.BorderSubtle else ClaudeColors.BorderSubtle.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onEdit)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = server.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = ClaudeColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = server.url,
                        style = MaterialTheme.typography.labelSmall,
                        color = ClaudeColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Switch(
                    checked = server.enabled,
                    onCheckedChange = onToggle,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color(0xFF1A110D),
                        checkedTrackColor = ClaudeColors.Accent,
                        uncheckedThumbColor = ClaudeColors.TextSecondary,
                        uncheckedTrackColor = ClaudeColors.SurfaceElevated
                    )
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                SmallBadge(
                    text = if (server.approvalPolicy == McpApprovalPolicy.ALWAYS_ASK) "Onay Gerekli" else "Güvenilen",
                    highlight = server.approvalPolicy == McpApprovalPolicy.ALWAYS_ASK
                )
                SmallBadge(text = "${server.cachedTools.size} araç", highlight = false)
                if (server.allowLocalNetwork) SmallBadge(text = "Yerel Ağ", highlight = false)
            }

            if (server.cachedTools.isNotEmpty()) {
                Text(
                    text = server.cachedTools.take(6).joinToString(", ") { it.name },
                    style = MaterialTheme.typography.bodySmall,
                    color = ClaudeColors.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            statusMessage?.let { msg ->
                Text(text = msg, style = MaterialTheme.typography.labelSmall, color = ClaudeColors.AccentText)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                OutlinedButton(
                    onClick = onDiscover,
                    enabled = !isTesting,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = ClaudeColors.Accent)
                    } else {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                    }
                    Text(
                        text = if (isTesting) " Bağlanıyor..." else " Test Et & Keşfet",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Sil", tint = ClaudeColors.TextMuted, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun SmallBadge(text: String, highlight: Boolean) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (highlight) ClaudeColors.AccentSoft else ClaudeColors.SurfaceElevated
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = if (highlight) ClaudeColors.AccentText else ClaudeColors.TextSecondary,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}
