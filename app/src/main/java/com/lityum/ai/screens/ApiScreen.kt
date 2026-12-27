package com.lityum.ai.screens

import android.widget.Toast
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Key
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lityum.ai.AppContainer
import com.lityum.ai.components.BrandIcon
import com.lityum.ai.components.ClaudeColors
import com.lityum.ai.data.ApiProfile

@Composable
fun ApiScreen(
    container: AppContainer,
    onOpenDrawer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val profiles by container.storage.profiles.collectAsState()
    val imageConfig by container.storage.imageConfig.collectAsState()

    var showDialog by remember { mutableStateOf(false) }
    var editingProfile by remember { mutableStateOf<ApiProfile?>(null) }

    Column(modifier = modifier.fillMaxSize()) {
        ScreenTopBar(
            title = "API Profilleri",
            onOpenDrawer = onOpenDrawer,
            trailing = {
                Button(
                    onClick = { editingProfile = null; showDialog = true },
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
                    Text("Ekle", style = MaterialTheme.typography.labelLarge)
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
                Text(
                    text = "Anahtarlar Android Keystore AES-256-GCM ile cihazınızda şifrelenir.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ClaudeColors.TextSecondary
                )
            }

            if (profiles.isEmpty()) {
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
                            Icon(Icons.Default.Key, contentDescription = null, tint = ClaudeColors.Accent)
                            Text(
                                text = "Henüz kayıtlı API profili yok. Gemini, Anthropic, DeepSeek, OpenAI, Groq, OpenRouter veya Hugging Face ekleyin.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ClaudeColors.TextSecondary
                            )
                        }
                    }
                }
            } else {
                items(profiles, key = { it.id }) { profile ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = ClaudeColors.Surface,
                        border = BorderStroke(
                            1.dp,
                            if (profile.isDefault) ClaudeColors.Accent.copy(alpha = 0.6f) else ClaudeColors.BorderSubtle
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            BrandIcon(provider = profile.provider, size = 32.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = profile.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = ClaudeColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${profile.provider.displayName} • ${profile.modelId}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = ClaudeColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = {
                                container.storage.setDefaultProfile(profile.id)
                                Toast.makeText(context, "Varsayılan yapıldı: ${profile.label}", Toast.LENGTH_SHORT).show()
                            }) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = "Varsayılan yap",
                                    tint = if (profile.isDefault) ClaudeColors.Accent else ClaudeColors.TextMuted
                                )
                            }
                            IconButton(onClick = { editingProfile = profile; showDialog = true }) {
                                Icon(
                                    Icons.Default.Edit,
                                    contentDescription = "Düzenle",
                                    tint = ClaudeColors.TextSecondary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            IconButton(onClick = { container.storage.deleteApiProfile(profile.id) }) {
                                Icon(
                                    Icons.Default.DeleteOutline,
                                    contentDescription = "Sil",
                                    tint = ClaudeColors.Danger,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                }
            }

            item {
                ImageApiSection(container = container, imageConfig = imageConfig)
            }
        }
    }

    if (showDialog) {
        ApiProfileDialog(
            initial = editingProfile,
            onSave = { label, provider, modelId, apiKey ->
                val target = editingProfile?.copy(label = label, provider = provider, modelId = modelId)
                    ?: ApiProfile(id = "", label = label, provider = provider, modelId = modelId)
                container.storage.saveApiProfile(target, apiKey)
                showDialog = false
                Toast.makeText(context, "Kaydedildi: $label", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showDialog = false }
        )
    }
}
