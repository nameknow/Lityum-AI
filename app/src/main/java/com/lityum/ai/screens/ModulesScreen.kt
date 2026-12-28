package com.lityum.ai.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lityum.ai.AppContainer
import com.lityum.ai.components.ClaudeColors
import com.lityum.ai.data.InstalledModule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ModulesScreen(
    container: AppContainer,
    onOpenDrawer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val modules by container.moduleRepository.modules.collectAsState()
    val sandboxSupported = remember { container.moduleSandboxRunner.isSupported() }

    var schemaModule by remember { mutableStateOf<InstalledModule?>(null) }
    var testModule by remember { mutableStateOf<InstalledModule?>(null) }

    val importPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    container.moduleRepository.importFromZipUri(uri)
                }
                result.fold(
                    onSuccess = { mod ->
                        Toast.makeText(context, "Modül yüklendi: ${mod.manifest.name}", Toast.LENGTH_SHORT).show()
                    },
                    onFailure = { err ->
                        Toast.makeText(context, err.message ?: "Modül yüklenemedi", Toast.LENGTH_LONG).show()
                    }
                )
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        ScreenTopBar(
            title = "Modüller",
            onOpenDrawer = onOpenDrawer,
            trailing = {
                Button(
                    onClick = { importPicker.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ClaudeColors.Accent,
                        contentColor = Color(0xFF1A110D)
                    ),
                    modifier = Modifier.padding(end = 6.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.size(4.dp))
                    Text("İçe Aktar", style = MaterialTheme.typography.labelLarge)
                }
            }
        )

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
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
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (sandboxSupported) "İzole JS/WASM Motoru: Hazır"
                            else "İzole JS/WASM Motoru: WebView güncellemesi gerekli",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (sandboxSupported) ClaudeColors.Success else ClaudeColors.Warning
                        )
                        Text(
                            text = "Dışarıda ürettiğiniz .lityum-mod (.zip) motorlarını aktarın. Yapay zeka yalnızca parametre gönderir, ağır işlem cihazda sıfır tokenla çalışır.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ClaudeColors.TextSecondary
                        )
                    }
                }
            }

            if (modules.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = ClaudeColors.Surface,
                        border = BorderStroke(1.dp, ClaudeColors.BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Default.Extension, contentDescription = null, tint = ClaudeColors.Accent)
                            Text(
                                text = "Henüz yüklü modül yok. Sağ üstteki 'İçe Aktar' düğmesiyle manifest.json + engine.js içeren bir .lityum-mod veya .zip paketi seçin.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ClaudeColors.TextSecondary
                            )
                        }
                    }
                }
            } else {
                items(modules, key = { it.manifest.id }) { mod ->
                    ModuleCard(
                        module = mod,
                        onToggle = { enabled -> container.moduleRepository.setEnabled(mod.manifest.id, enabled) },
                        onInspectSchema = { schemaModule = mod },
                        onTestRun = { testModule = mod },
                        onDelete = {
                            container.moduleRepository.delete(mod.manifest.id)
                            Toast.makeText(context, "Silindi: ${mod.manifest.name}", Toast.LENGTH_SHORT).show()
                        }
                    )
                }
            }
        }
    }

    schemaModule?.let { mod ->
        ModuleSchemaDialog(module = mod, onDismiss = { schemaModule = null })
    }

    testModule?.let { mod ->
        ModuleTestDialog(container = container, module = mod, onDismiss = { testModule = null })
    }
}

@Composable
private fun ModuleCard(
    module: InstalledModule,
    onToggle: (Boolean) -> Unit,
    onInspectSchema: () -> Unit,
    onTestRun: () -> Unit,
    onDelete: () -> Unit
) {
    val m = module.manifest
    val kb = (module.sizeBytes / 1024L).coerceAtLeast(1L)
    val runtimeTag = if (m.wasmFile != null) "JS+WASM" else "JS"

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ClaudeColors.Surface,
        border = BorderStroke(
            1.dp,
            if (module.enabled) ClaudeColors.Accent.copy(alpha = 0.45f) else ClaudeColors.BorderSubtle
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Default.Extension, contentDescription = null, tint = ClaudeColors.Accent, modifier = Modifier.size(22.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = m.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = ClaudeColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${m.id} • v${m.version} • $runtimeTag • ${kb} KB",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = ClaudeColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Switch(
                    checked = module.enabled,
                    onCheckedChange = onToggle,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color(0xFF1A110D),
                        checkedTrackColor = ClaudeColors.Accent
                    )
                )
            }

            Text(
                text = m.description,
                style = MaterialTheme.typography.bodySmall,
                color = ClaudeColors.TextSecondary
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onInspectSchema) {
                    Icon(Icons.Default.Code, contentDescription = "Şema", tint = ClaudeColors.TextSecondary, modifier = Modifier.size(19.dp))
                }
                IconButton(onClick = onTestRun) {
                    Icon(Icons.Default.PlayArrow, contentDescription = "Test Et", tint = ClaudeColors.Accent, modifier = Modifier.size(21.dp))
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Sil", tint = ClaudeColors.Danger, modifier = Modifier.size(19.dp))
                }
            }
        }
    }
}
