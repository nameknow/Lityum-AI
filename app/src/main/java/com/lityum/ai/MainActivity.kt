package com.lityum.ai

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.lityum.ai.screens.ApiScreen
import com.lityum.ai.screens.ChatScreen
import com.lityum.ai.screens.ModelsScreen
import com.lityum.ai.screens.SettingsScreen

class MainActivity : ComponentActivity() {
    private lateinit var container: AppContainer
    private var selectedTab by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        container = AppContainer.getInstance(this)
        handleIncomingIntent(intent)

        val lityumColors = darkColorScheme(
            primary = Color(0xFF5D93FF),
            onPrimary = Color(0xFF061530),
            background = Color(0xFF0B0D13),
            surface = Color(0xFF12151E),
            surfaceVariant = Color(0xFF1A1F2C),
            onBackground = Color(0xFFECEFF6),
            onSurface = Color(0xFFECEFF6)
        )

        setContent {
            MaterialTheme(colorScheme = lityumColors) {
                LityumRootApp(
                    container = container,
                    selectedTab = selectedTab,
                    onSelectTab = { selectedTab = it }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val targetConvoId = intent?.getStringExtra(EXTRA_CONVERSATION_ID)
        if (!targetConvoId.isNullOrBlank()) {
            container.chatRepository.selectConversation(targetConvoId)
            selectedTab = 0
        }
    }

    companion object {
        const val EXTRA_CONVERSATION_ID = "extra_conversation_id"
    }
}

@Composable
private fun LityumRootApp(
    container: AppContainer,
    selectedTab: Int,
    onSelectTab: (Int) -> Unit
) {
    val tabs = listOf(
        "Sohbet" to Icons.Default.ChatBubble,
        "Modeller" to Icons.Default.List,
        "API" to Icons.Default.Key,
        "Ayarlar" to Icons.Default.Settings
    )

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = Color(0xFF10131C)) {
                tabs.forEachIndexed { index, (label, icon) ->
                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = { onSelectTab(index) },
                        icon = { Icon(icon, contentDescription = label) },
                        label = { Text(label) }
                    )
                }
            }
        }
    ) { padding ->
        when (selectedTab) {
            0 -> ChatScreen(
                container = container,
                onGoToApiTab = { onSelectTab(2) },
                modifier = Modifier.padding(padding)
            )
            1 -> ModelsScreen(modifier = Modifier.padding(padding))
            2 -> ApiScreen(container = container, modifier = Modifier.padding(padding))
            else -> SettingsScreen(container = container, modifier = Modifier.padding(padding))
        }
    }
}
