package com.lityum.ai

import android.content.Context
import com.lityum.ai.ai.AgentLoop
import com.lityum.ai.ai.AnthropicClient
import com.lityum.ai.ai.GeminiClient
import com.lityum.ai.ai.OpenAiCompatClient
import com.lityum.ai.data.AppStorage
import com.lityum.ai.data.ChatRepository
import com.lityum.ai.data.KeystoreVault
import com.lityum.ai.data.SkillRepository
import com.lityum.ai.tools.LityumTool
import com.lityum.ai.tools.gemini.GeminiBridgeTool
import com.lityum.ai.tools.image.ImageGenTool
import com.lityum.ai.tools.phone.PhoneControlTool
import com.lityum.ai.tools.skills.SkillManagerTool
import com.lityum.ai.tools.web.WebSearchTool
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext

    val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    val vault: KeystoreVault by lazy { KeystoreVault(appContext) }
    val storage: AppStorage by lazy { AppStorage(appContext, vault) }
    val chatRepository: ChatRepository by lazy { ChatRepository(storage) }
    val skillRepository: SkillRepository by lazy { SkillRepository(appContext) }

    val geminiClient: GeminiClient by lazy { GeminiClient(httpClient) }
    val anthropicClient: AnthropicClient by lazy { AnthropicClient(httpClient) }
    val openAiCompatClient: OpenAiCompatClient by lazy { OpenAiCompatClient(httpClient) }
    val geminiBridgeTool: GeminiBridgeTool by lazy { GeminiBridgeTool(appContext) }

    val tools: Map<String, LityumTool> by lazy {
        listOf(
            WebSearchTool(httpClient),
            ImageGenTool(storage, httpClient),
            PhoneControlTool(appContext),
            geminiBridgeTool,
            SkillManagerTool(skillRepository)
        ).associateBy { it.name }
    }

    val agentLoop: AgentLoop by lazy {
        AgentLoop(
            storage = storage,
            geminiClient = geminiClient,
            anthropicClient = anthropicClient,
            openAiCompatClient = openAiCompatClient,
            tools = tools,
            skillRepository = skillRepository
        )
    }

    companion object {
        @Volatile
        private var instance: AppContainer? = null

        fun getInstance(context: Context): AppContainer =
            instance ?: synchronized(this) {
                instance ?: AppContainer(context.applicationContext).also { instance = it }
            }
    }
}
