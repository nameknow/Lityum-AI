package com.lityum.ai.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.lityum.ai.AppContainer
import com.lityum.ai.components.ClaudeColors
import com.lityum.ai.data.InstalledModule
import kotlinx.coroutines.launch

@Composable
internal fun ModuleSchemaDialog(
    module: InstalledModule,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ClaudeColors.Surface,
        shape = RoundedCornerShape(20.dp),
        title = { Text("${module.manifest.name} Şeması", color = ClaudeColors.TextPrimary) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "ID: ${module.manifest.id} • v${module.manifest.version} • ${module.manifest.timeoutMs}ms",
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                    color = ClaudeColors.AccentText
                )
                Text(
                    text = module.manifest.inputSchema.toString(),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = ClaudeColors.TextSecondary
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Kapat", color = ClaudeColors.Accent)
            }
        }
    )
}

@Composable
internal fun ModuleTestDialog(
    container: AppContainer,
    module: InstalledModule,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var paramsInput by remember { mutableStateOf("{}") }
    var outputText by remember { mutableStateOf<String?>(null) }
    var running by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ClaudeColors.Surface,
        shape = RoundedCornerShape(20.dp),
        title = { Text("Test: ${module.manifest.name}", color = ClaudeColors.TextPrimary) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = paramsInput,
                    onValueChange = { paramsInput = it },
                    label = { Text("JSON Parametreleri") },
                    minLines = 3,
                    maxLines = 6,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                outputText?.let { out ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = ClaudeColors.SurfaceElevated,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = out,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = ClaudeColors.TextPrimary,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !running,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ClaudeColors.Accent,
                    contentColor = Color(0xFF1A110D)
                ),
                onClick = {
                    running = true
                    scope.launch {
                        val res = container.moduleSandboxRunner.execute(module, paramsInput)
                        outputText = "[${if (res.ok) "OK" else "HATA"} • ${res.durationMs}ms]\n${res.output}"
                        running = false
                    }
                }
            ) {
                Text(if (running) "Çalışıyor..." else "Çalıştır")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Kapat", color = ClaudeColors.TextSecondary)
            }
        }
    )
}
