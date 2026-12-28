package com.lityum.ai

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.lityum.ai.components.ClaudeColors
import com.lityum.ai.components.LityumTheme
import com.lityum.ai.screens.ApiScreen
import com.lityum.ai.screens.AppDrawerContent
import com.lityum.ai.screens.AppSection
import com.lityum.ai.screens.ChatScreen
import com.lityum.ai.screens.McpScreen
import com.lityum.ai.screens.ModelsScreen
import com.lityum.ai.screens.ModulesScreen
import com.lityum.ai.screens.SettingsScreen
import com.lityum.ai.screens.SkillsScreen
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var container: AppContainer
    private var selectedSection by mutableStateOf(AppSection.CHAT)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        container = AppContainer.getInstance(this)
        handleIncomingIntent(intent)

        setContent {
            val settings by container.storage.settings.collectAsState()
            LityumTheme(paletteId = settings.themePalette) {
                LityumRootApp(
                    container = container,
                    selectedSection = selectedSection,
                    onSelectSection = { selectedSection = it }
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
            selectedSection = AppSection.CHAT
        }
    }

    companion object {
        const val EXTRA_CONVERSATION_ID = "extra_conversation_id"
    }
}

@Composable
private fun LityumRootApp(
    container: AppContainer,
    selectedSection: AppSection,
    onSelectSection: (AppSection) -> Unit
) {
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val conversations by container.chatRepository.conversations.collectAsState()
    val activeConvoId by container.chatRepository.activeConversationId.collectAsState()

    val openDrawer: () -> Unit = { scope.launch { drawerState.open() } }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            AppDrawerContent(
                selectedSection = selectedSection,
                conversations = conversations,
                activeConvoId = activeConvoId,
                onSelectSection = { section ->
                    onSelectSection(section)
                    scope.launch { drawerState.close() }
                },
                onNewChat = {
                    container.chatRepository.createConversation()
                    onSelectSection(AppSection.CHAT)
                    scope.launch { drawerState.close() }
                },
                onSelectConversation = { id ->
                    container.chatRepository.selectConversation(id)
                    onSelectSection(AppSection.CHAT)
                    scope.launch { drawerState.close() }
                },
                onDeleteConversation = { id ->
                    container.chatRepository.deleteConversation(id)
                }
            )
        }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ClaudeColors.Background)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            when (selectedSection) {
                AppSection.CHAT -> ChatScreen(
                    container = container,
                    onOpenDrawer = openDrawer,
                    onGoToApiTab = { onSelectSection(AppSection.API) }
                )
                AppSection.SKILLS -> SkillsScreen(container = container, onOpenDrawer = openDrawer)
                AppSection.MODULES -> ModulesScreen(container = container, onOpenDrawer = openDrawer)
                AppSection.MCP -> McpScreen(container = container, onOpenDrawer = openDrawer)
                AppSection.MODELS -> ModelsScreen(onOpenDrawer = openDrawer)
                AppSection.API -> ApiScreen(container = container, onOpenDrawer = openDrawer)
                AppSection.SETTINGS -> SettingsScreen(container = container, onOpenDrawer = openDrawer)
            }
        }
    }
}
