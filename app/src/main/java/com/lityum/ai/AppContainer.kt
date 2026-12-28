package com.lityum.ai

import android.content.Context
import com.lityum.ai.ai.AgentLoop
import com.lityum.ai.ai.AnthropicClient
import com.lityum.ai.ai.GeminiClient
import com.lityum.ai.ai.OpenAiCompatClient
import com.lityum.ai.data.AppStorage
import com.lityum.ai.data.ChatRepository
import com.lityum.ai.data.KeystoreVault
import com.lityum.ai.data.MemoryDatabase
import com.lityum.ai.data.ModuleRepository
import com.lityum.ai.data.SkillRepository
import com.lityum.ai.tools.LityumTool
import com.lityum.ai.tools.image.ImageGenTool
import com.lityum.ai.tools.mcp.McpApprovalRequest
import com.lityum.ai.tools.mcp.McpHttpClient
import com.lityum.ai.tools.mcp.McpRepository
import com.lityum.ai.tools.mcp.McpTool
import com.lityum.ai.tools.memory.MemoryTool
import com.lityum.ai.tools.modules.ModuleSandboxRunner
import com.lityum.ai.tools.modules.ModuleTool
import com.lityum.ai.tools.skills.SkillManagerTool
import com.lityum.ai.tools.web.WebSearchTool
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
    val memoryDatabase: MemoryDatabase by lazy { MemoryDatabase(appContext) }
    val chatRepository: ChatRepository by lazy { ChatRepository(storage, memoryDatabase) }
    val skillRepository: SkillRepository by lazy { SkillRepository(appContext) }
    val mcpRepository: McpRepository by lazy { McpRepository(appContext, vault) }
    val mcpHttpClient: McpHttpClient by lazy { McpHttpClient(mcpRepository, httpClient) }
    val moduleRepository: ModuleRepository by lazy { ModuleRepository(appContext) }
    val moduleSandboxRunner: ModuleSandboxRunner by lazy {
        ModuleSandboxRunner(appContext, moduleRepository)
    }

    private val approvalLock = Any()
    private val _pendingMcpApproval = MutableStateFlow<McpApprovalRequest?>(null)
    val pendingMcpApproval: StateFlow<McpApprovalRequest?> = _pendingMcpApproval.asStateFlow()
    private var approvalDeferred: CompletableDeferred<Boolean>? = null

    suspend fun requestMcpApproval(request: McpApprovalRequest): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        synchronized(approvalLock) {
            approvalDeferred?.complete(false)
            approvalDeferred = deferred
            _pendingMcpApproval.value = request
        }
        return try {
            deferred.await()
        } finally {
            synchronized(approvalLock) {
                if (approvalDeferred === deferred) {
                    approvalDeferred = null
                    _pendingMcpApproval.value = null
                }
            }
        }
    }

    fun resolveMcpApproval(approved: Boolean) {
        synchronized(approvalLock) {
            approvalDeferred?.complete(approved)
            approvalDeferred = null
            _pendingMcpApproval.value = null
        }
    }

    val geminiClient: GeminiClient by lazy { GeminiClient(httpClient) }
    val anthropicClient: AnthropicClient by lazy { AnthropicClient(httpClient) }
    val openAiCompatClient: OpenAiCompatClient by lazy { OpenAiCompatClient(httpClient) }

    val tools: Map<String, LityumTool> by lazy {
        listOf(
            WebSearchTool(httpClient),
            ImageGenTool(storage, httpClient),
            SkillManagerTool(skillRepository),
            MemoryTool(memoryDatabase),
            McpTool(mcpRepository, mcpHttpClient, ::requestMcpApproval),
            ModuleTool(moduleRepository, moduleSandboxRunner)
        ).associateBy { it.name }
    }

    val agentLoop: AgentLoop by lazy {
        AgentLoop(
            storage = storage,
            geminiClient = geminiClient,
            anthropicClient = anthropicClient,
            openAiCompatClient = openAiCompatClient,
            tools = tools,
            skillRepository = skillRepository,
            memoryDatabase = memoryDatabase,
            mcpRepository = mcpRepository,
            moduleRepository = moduleRepository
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
