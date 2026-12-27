package com.lityum.ai.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.lityum.ai.AppContainer
import com.lityum.ai.components.ClaudeColors
import com.lityum.ai.data.WakeWordEngineMode
import com.lityum.ai.data.WakeWordOption
import com.lityum.ai.overlay.FloatingOverlayService
import com.lityum.ai.overlay.WakeWordService
import com.lityum.ai.tools.phone.LityumAccessibilityService

@Composable
fun SettingsScreen(
    container: AppContainer,
    onOpenDrawer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val settings by container.storage.settings.collectAsState()
    val a11yConnected by LityumAccessibilityService.isConnected.collectAsState()
    val wakeStatus by WakeWordService.statusText.collectAsState()

    var hasOverlay by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var hasMic by remember { mutableStateOf(checkPerm(context, Manifest.permission.RECORD_AUDIO)) }
    var hasNotif by remember {
        mutableStateOf(Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || checkPerm(context, Manifest.permission.POST_NOTIFICATIONS))
    }
    var memoryDraft by remember(settings.customMemory) { mutableStateOf(settings.customMemory) }

    val sherpaFilesPresent = remember {
        container.storage.kwsModelDir.listFiles()?.any { it.name.endsWith(".onnx") } == true
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasOverlay = Settings.canDrawOverlays(context)
                hasMic = checkPerm(context, Manifest.permission.RECORD_AUDIO)
                hasNotif = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || checkPerm(context, Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasMic = granted
        if (!granted) Toast.makeText(context, "Mikrofon izni verilmedi.", Toast.LENGTH_SHORT).show()
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasNotif = granted
    }

    Column(modifier = modifier.fillMaxSize()) {
        ScreenTopBar(title = "Ayarlar ve İzinler", onOpenDrawer = onOpenDrawer)

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                PermissionRow(
                    icon = Icons.Default.Layers,
                    title = "Yüzen Pencere (Overlay)",
                    granted = hasOverlay,
                    actionLabel = "Aç",
                    onAction = {
                        val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                        context.startActivity(intent)
                    }
                )
            }
            item {
                PermissionRow(
                    icon = Icons.Default.AccessibilityNew,
                    title = "Erişilebilirlik (Ekran ve Gemini)",
                    granted = a11yConnected,
                    actionLabel = "Ayar",
                    onAction = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                )
            }
            item {
                PermissionRow(
                    icon = Icons.Default.Mic,
                    title = "Mikrofon",
                    granted = hasMic,
                    actionLabel = "İzin Ver",
                    onAction = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                )
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                item {
                    PermissionRow(
                        icon = Icons.Default.Notifications,
                        title = "Bildirimler",
                        granted = hasNotif,
                        actionLabel = "İzin Ver",
                        onAction = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                    )
                }
            }

            item {
                Button(
                    onClick = {
                        if (!Settings.canDrawOverlays(context)) {
                            val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                            context.startActivity(intent)
                        } else {
                            FloatingOverlayService.start(context, autoStartVoice = false)
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ClaudeColors.Accent,
                        contentColor = Color(0xFF1A110D)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Layers, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.size(6.dp))
                    Text("Yüzen Pencereyi Şimdi Aç", fontWeight = FontWeight.SemiBold)
                }
            }

            item {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = ClaudeColors.BorderSubtle)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = ClaudeColors.Surface,
                    border = BorderStroke(1.dp, ClaudeColors.BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.RecordVoiceOver, contentDescription = null, tint = ClaudeColors.Accent)
                            Spacer(modifier = Modifier.size(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Sesli Uyandırma", style = MaterialTheme.typography.titleSmall, color = ClaudeColors.TextPrimary)
                                Text(wakeStatus, style = MaterialTheme.typography.labelSmall, color = ClaudeColors.TextSecondary)
                            }
                            Switch(
                                checked = settings.wakeWordEnabled,
                                onCheckedChange = { enable ->
                                    if (enable && !hasMic) {
                                        micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        Toast.makeText(context, "Önce mikrofon iznini verin.", Toast.LENGTH_SHORT).show()
                                    } else {
                                        container.storage.updateSettings { it.copy(wakeWordEnabled = enable) }
                                        if (enable) WakeWordService.start(context) else WakeWordService.stop(context)
                                    }
                                }
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            WakeWordOption.entries.forEach { opt ->
                                FilterChip(
                                    selected = settings.wakeWord == opt,
                                    onClick = { container.storage.updateSettings { it.copy(wakeWord = opt) } },
                                    label = { Text("\"${opt.phrase}\"") },
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = ClaudeColors.SurfaceElevated,
                                        selectedContainerColor = ClaudeColors.AccentSoft,
                                        selectedLabelColor = ClaudeColors.AccentText
                                    )
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            WakeWordEngineMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = settings.wakeWordEngineMode == mode,
                                    onClick = { container.storage.updateSettings { it.copy(wakeWordEngineMode = mode) } },
                                    label = { Text(mode.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = ClaudeColors.SurfaceElevated,
                                        selectedContainerColor = ClaudeColors.AccentSoft,
                                        selectedLabelColor = ClaudeColors.AccentText
                                    )
                                )
                            }
                        }

                        if (settings.wakeWordEngineMode == WakeWordEngineMode.SHERPA_ONNX && !sherpaFilesPresent) {
                            Text(
                                text = "Sherpa-ONNX model dosyaları (files/kws_model/*.onnx) bulunamadı; sistem çevrimdışı dinleyiciye otomatik geçecek.",
                                style = MaterialTheme.typography.labelSmall,
                                color = ClaudeColors.Warning
                            )
                        }
                    }
                }
            }

            item {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = ClaudeColors.BorderSubtle)
                Text("Kişisel Talimat ve Hafıza", style = MaterialTheme.typography.titleMedium, color = ClaudeColors.TextPrimary)
                Text(
                    text = "Dinamik bağlam bloğuna eklenir (önbellek prefix'ini bozmaz).",
                    style = MaterialTheme.typography.labelSmall,
                    color = ClaudeColors.TextSecondary
                )
                Spacer(modifier = Modifier.size(8.dp))
                OutlinedTextField(
                    value = memoryDraft,
                    onValueChange = { memoryDraft = it },
                    placeholder = { Text("Örnek: Yanıtlarını kısa, net ve Türkçe tut...") },
                    minLines = 4,
                    maxLines = 8,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.size(8.dp))
                Button(
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ClaudeColors.Accent,
                        contentColor = Color(0xFF1A110D)
                    ),
                    onClick = {
                        container.storage.updateSettings { it.copy(customMemory = memoryDraft.trim()) }
                        Toast.makeText(context, "Kişisel hafıza kaydedildi", Toast.LENGTH_SHORT).show()
                    }
                ) {
                    Text("Hafızayı Kaydet", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    title: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ClaudeColors.Surface,
        border = BorderStroke(
            1.dp,
            if (granted) ClaudeColors.Success.copy(alpha = 0.4f) else ClaudeColors.Warning.copy(alpha = 0.4f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 13.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            Icon(icon, contentDescription = null, tint = ClaudeColors.TextSecondary, modifier = Modifier.size(20.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = ClaudeColors.TextPrimary)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(
                        imageVector = if (granted) Icons.Default.CheckCircle else Icons.Default.WarningAmber,
                        contentDescription = null,
                        tint = if (granted) ClaudeColors.Success else ClaudeColors.Warning,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (granted) "Etkin" else "İzin gerekli",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (granted) ClaudeColors.Success else ClaudeColors.Warning
                    )
                }
            }
            if (!granted) {
                OutlinedButton(shape = RoundedCornerShape(10.dp), onClick = onAction) {
                    Text(actionLabel)
                }
            }
        }
    }
}

private fun checkPerm(context: android.content.Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
