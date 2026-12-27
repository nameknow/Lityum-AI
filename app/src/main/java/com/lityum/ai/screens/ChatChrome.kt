package com.lityum.ai.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.lityum.ai.components.BrandIcon
import com.lityum.ai.data.ApiProfile
import com.lityum.ai.data.ChatAttachment
import com.lityum.ai.data.Conversation
import java.io.File

@Composable
fun ChatDrawerContent(
    conversations: List<Conversation>,
    activeConvoId: String,
    onNewChat: () -> Unit,
    onSelect: (String) -> Unit,
    onDelete: (String) -> Unit
) {
    ModalDrawerSheet(
        drawerContainerColor = Color(0xFF12151E),
        modifier = Modifier.width(290.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Sohbetler", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            TextButton(onClick = onNewChat) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.size(4.dp))
                Text("Yeni")
            }
        }
        HorizontalDivider(color = Color(0xFF23293A))
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(8.dp)
        ) {
            items(conversations, key = { it.id }) { convo ->
                val selected = convo.id == activeConvoId
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) Color(0xFF1E2B46) else Color.Transparent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp)
                        .clickable { onSelect(convo.id) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = convo.title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { onDelete(convo.id) },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Sil",
                                tint = Color(0xFF8C96AC),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ChatTopBar(
    activeProfile: ApiProfile?,
    onOpenDrawer: () -> Unit,
    onOpenModelPicker: () -> Unit,
    onNewChat: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onOpenDrawer) {
            Icon(Icons.Default.Menu, contentDescription = "Sohbet gecmisi")
        }
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color(0xFF181C27),
                border = BorderStroke(1.dp, Color(0xFF293044)),
                onClick = onOpenModelPicker
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    if (activeProfile != null) {
                        BrandIcon(provider = activeProfile.provider, size = 20.dp)
                        Text(
                            text = activeProfile.label.ifBlank { activeProfile.modelId },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.width(148.dp)
                        )
                    } else {
                        Text("Model Sec", style = MaterialTheme.typography.labelLarge)
                    }
                    Icon(Icons.Default.ExpandMore, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
        }
        IconButton(onClick = onNewChat) {
            Icon(Icons.Default.AddComment, contentDescription = "Yeni sohbet")
        }
    }
}

@Composable
fun ChatComposer(
    inputText: String,
    pendingAttachments: List<ChatAttachment>,
    isListening: Boolean,
    isStreaming: Boolean,
    onInputChange: (String) -> Unit,
    onPickImage: () -> Unit,
    onRemoveAttachment: (ChatAttachment) -> Unit,
    onMicClick: () -> Unit,
    onPrimaryAction: () -> Unit
) {
    if (pendingAttachments.isNotEmpty()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            pendingAttachments.forEach { att ->
                Box(modifier = Modifier.size(58.dp)) {
                    AsyncImage(
                        model = File(att.localPath),
                        contentDescription = "Eklenen",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(10.dp))
                    )
                    Surface(
                        shape = CircleShape,
                        color = Color(0xCC0D1017),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(20.dp)
                            .clickable { onRemoveAttachment(att) }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Kaldir",
                            tint = Color.White,
                            modifier = Modifier.padding(3.dp)
                        )
                    }
                }
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        IconButton(onClick = onPickImage) {
            Icon(Icons.Default.Add, contentDescription = "Gorsel ekle")
        }
        OutlinedTextField(
            value = inputText,
            onValueChange = onInputChange,
            placeholder = { Text("Mesaj yazin...") },
            maxLines = 4,
            shape = RoundedCornerShape(22.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Color(0xFF4B7CF5),
                unfocusedBorderColor = Color(0xFF2B3245),
                focusedContainerColor = Color(0xFF151822),
                unfocusedContainerColor = Color(0xFF151822)
            ),
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onMicClick) {
            Icon(
                imageVector = Icons.Default.Mic,
                contentDescription = "Sesli giris",
                tint = if (isListening) Color(0xFFEF5350) else Color(0xFFB7C0D6)
            )
        }
        Surface(
            shape = CircleShape,
            color = if (isStreaming) Color(0xFF7D2E38) else Color(0xFF2B62D6),
            onClick = onPrimaryAction,
            modifier = Modifier.size(44.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (isStreaming) Icons.Default.Stop else Icons.AutoMirrored.Filled.Send,
                    contentDescription = if (isStreaming) "Durdur" else "Gonder",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
