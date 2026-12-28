package com.lityum.ai

import android.content.Context
import com.lityum.ai.ai.AgentLoop
import com.lityum.ai.ai.AgentTaskStateStore
import com.lityum.ai.ai.AnthropicClient
import com.lityum.ai.ai.GeminiClient
import com.lityum.ai.ai.OpenAiCompatClient
import com.lityum.ai.data.AppStorage
import com.lityum.ai.data.BudgetApprovalPrompt
import com.lityum.ai.data.ChatRepository
import com.lityum.ai.data.DocFtsIndex
import com.lityum.ai.data.KeystoreVault
import com.lityum.ai.data.LoopGuardPrompt
import com.lityum.ai.data.MemoryDatabase
import com.lityum.ai.data.ModuleRepository
import com.lityum.ai.data.SkillRepository
import com.lityum.ai.data.WorkspaceManager
import com.lityum.ai.data.WorkspaceVerifier
import com.lityum.ai.tools.LityumTool
import com.lityum.ai.tools.agent.TaskUpdateTool
import com.lityum.ai.tools.docs.DocSearchTool
import com.lityum.ai.tools.image.ImageGenTool
import com.lityum.ai.tools.mcp.McpApprovalRequest
import com.lityum.ai.tools.mcp.McpHttpClient
import com.lityum.ai.tools.mcp.McpRepository
import com.lityum.ai.tools.mcp.McpTool
import com.lityum.ai.tools.memory.MemoryTool
import com.lityum.ai.tools.modules.ModuleSandboxRunner
import com.lityum.ai.tools.modules.ModuleTool
import com.lityum.ai.tools.research.ResearchBatchTool
import com.lityum.ai.tools.skills.SkillManagerTool
import com.lityum.ai.tools.web.WebSearchTool
import com.lityum.ai.tools.workspace.WorkspaceTool
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import java.io.File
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
    val docFtsIndex: DocFtsIndex by lazy { DocFtsIndex(appContext) }
    val chatRepository: ChatRepository by lazy { ChatRepository(storage, memoryDatabase) }
    val skillRepository: SkillRepository by lazy { SkillRepository(appContext) }
    val mcpRepository: McpRepository by lazy { McpRepository(appContext, vault) }
    val mcpHttpClient: McpHttpClient by lazy { McpHttpClient(mcpRepository, httpClient) }
    val moduleRepository: ModuleRepository by lazy { ModuleRepository(appContext) }
    val moduleSandboxRunner: ModuleSandboxRunner by lazy {
        ModuleSandboxRunner(appContext, moduleRepository)
    }
    val workspaceManager: WorkspaceManager by lazy {
        WorkspaceManager(File(appContext.filesDir, "workspaces")).also {
            it.ensureWorkspace(WorkspaceManager.DEFAULT_WORKSPACE_ID)
        }
    }
    val workspaceVerifier: WorkspaceVerifier by lazy {
        WorkspaceVerifier(workspaceManager) { script, input ->
            moduleSandboxRunner.evaluateVerificationScript(script, input)
        }
    }
    val agentTaskStore: AgentTaskStateStore by lazy {
        AgentTaskStateStore(File(appContext.filesDir, "agent_state")).also {
            it.selectConversation(chatRepository.activeConversationId.value)
        }
    }

    fun activeWorkspaceId(): String {
        val convoId = chatRepository.activeConversationId.value
        return chatRepository.getConversation(convoId)?.workspaceId
            ?.takeIf { it.isNotBlank() }
            ?: WorkspaceManager.DEFAULT_WORKSPACE_ID
    }

    private val approvalLock = Any()
    private val _pendingMcpApproval = MutableStateFlow<McpApprovalRequest?>(null)
    val pendingMcpApproval: StateFlow<McpApprovalRequest?> = _pendingMcpApproval.asStateFlow()
    private var mcpDeferred: CompletableDeferred<Boolean>? = null

    private val _pendingLoopGuard = MutableStateFlow<LoopGuardPrompt?>(null)
    val pendingLoopGuard: StateFlow<LoopGuardPrompt?> = _pendingLoopGuard.asStateFlow()
    private var loopDeferred: CompletableDeferred<Boolean>? = null

    private val _pendingBudgetApproval = MutableStateFlow<BudgetApprovalPrompt?>(null)
    val pendingBudgetApproval: StateFlow<BudgetApprovalPrompt?> = _pendingBudgetApproval.asStateFlow()
    private var budgetDeferred: CompletableDeferred<Boolean>? = null

    suspend fun requestMcpApproval(request: McpApprovalRequest): Boolean =
        awaitGate(request, _pendingMcpApproval, { mcpDeferred }, { mcpDeferred = it })

    fun resolveMcpApproval(approved: Boolean) =
        resolveGate(approved, _pendingMcpApproval, { mcpDeferred }, { mcpDeferred = it })

    suspend fun requestLoopApproval(prompt: LoopGuardPrompt): Boolean =
        awaitGate(prompt, _pendingLoopGuard, { loopDeferred }, { loopDeferred = it })

    fun resolveLoopApproval(proceedOnce: Boolean) =
        resolveGate(proceedOnce, _pendingLoopGuard, { loopDeferred }, { loopDeferred = it })

    suspend fun requestBudgetApproval(prompt: BudgetApprovalPrompt): Boolean =
        awaitGate(prompt, _pendingBudgetApproval, { budgetDeferred }, { budgetDeferred = it })

    fun resolveBudgetApproval(allowContinue: Boolean) =
        resolveGate(allowContinue, _pendingBudgetApproval, { budgetDeferred }, { budgetDeferred = it })

    private suspend fun <T> awaitGate(
        payload: T,
        state: MutableStateFlow<T?>,
        getter: () -> CompletableDeferred<Boolean>?,
        setter: (CompletableDeferred<Boolean>?) -> Unit
    ): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        synchronized(approvalLock) {
            getter()?.complete(false)
            setter(deferred)
            state.value = payload
        }
        return try {
            deferred.await()
        } finally {
            synchronized(approvalLock) {
                if (getter() === deferred) {
                    setter(null)
                    state.value = null
                }
            }
        }
    }

    private fun <T> resolveGate(
        approved: Boolean,
        state: MutableStateFlow<T?>,
        getter: () -> CompletableDeferred<Boolean>?,
        setter: (CompletableDeferred<Boolean>?) -> Unit
    ) {
        synchronized(approvalLock) {
            getter()?.complete(approved)
            setter(null)
            state.value = null
        }
    }

    val geminiClient: GeminiClient by lazy { GeminiClient(httpClient) }
    val anthropicClient: AnthropicClient by lazy { AnthropicClient(httpClient) }
    val openAiCompatClient: OpenAiCompatClient by lazy { OpenAiCompatClient(httpClient) }

    val tools: Map<String, LityumTool> by lazy {
        val webSearch = WebSearchTool(httpClient)
        val mcp = McpTool(mcpRepository, mcpHttpClient, ::requestMcpApproval)
        listOf(
            TaskUpdateTool(agentTaskStore) { chatRepository.activeConversationId.value },
            WorkspaceTool(workspaceManager, workspaceVerifier, moduleSandboxRunner, ::activeWorkspaceId),
            DocSearchTool(docFtsIndex),
            ResearchBatchTool(webSearch, docFtsIndex, memoryDatabase, mcp) { storage.settings.value.webSearchEnabled },
            webSearch,
            ImageGenTool(storage, httpClient),
            SkillManagerTool(skillRepository),
            MemoryTool(memoryDatabase),
            mcp,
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
            moduleRepository = moduleRepository,
            docIndexStore = docFtsIndex,
            workspaceManager = workspaceManager,
            workspaceVerifier = workspaceVerifier,
            agentTaskStore = agentTaskStore,
            requestLoopApproval = ::requestLoopApproval,
            requestBudgetApproval = ::requestBudgetApproval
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
