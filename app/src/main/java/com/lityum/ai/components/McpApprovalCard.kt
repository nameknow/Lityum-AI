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
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lityum.ai.tools.mcp.McpApprovalRequest

@Composable
fun McpApprovalCard(
    request: McpApprovalRequest,
    onApprove: () -> Unit,
    onDeny: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ClaudeColors.SurfaceElevated,
        border = BorderStroke(1.dp, ClaudeColors.Warning.copy(alpha = 0.6f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Hub,
                    contentDescription = "MCP Onayı",
                    tint = ClaudeColors.Warning,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "MCP Araç Onayı Gerekli",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = ClaudeColors.TextPrimary
                )
            }
            Text(
                text = "${request.serverName} · ${request.toolName}",
                style = MaterialTheme.typography.labelLarge,
                color = ClaudeColors.AccentText
            )
            if (request.argumentsPreview.isNotBlank() && request.argumentsPreview != "{}") {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ClaudeColors.Surface,
                    border = BorderStroke(1.dp, ClaudeColors.BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = request.argumentsPreview,
                        style = MaterialTheme.typography.labelSmall,
                        color = ClaudeColors.TextSecondary,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDeny,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Reddet", color = ClaudeColors.TextSecondary)
                }
                Button(
                    onClick = onApprove,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ClaudeColors.Accent,
                        contentColor = Color(0xFF1A110D)
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Onayla", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
