package com.lityum.ai.ai

import com.lityum.ai.data.AgentPhase
import com.lityum.ai.data.AgentProfile
import com.lityum.ai.data.AgentTaskItem
import com.lityum.ai.data.AgentTaskStatus
import com.lityum.ai.data.VerifyReport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class AgentSessionSnapshot(
    val conversationId: String,
    val phase: AgentPhase = AgentPhase.IDLE,
    val requestedProfile: AgentProfile = AgentProfile.AUTO,
    val resolvedProfile: AgentProfile = AgentProfile.CODING,
    val planSummary: String? = null,
    val tasks: List<AgentTaskItem> = emptyList(),
    val awaitingPlanApproval: Boolean = false,
    val lastVerifyReport: VerifyReport? = null,
    val activeWorkspaceId: String? = null,
    val updatedAtMs: Long = System.currentTimeMillis()
)

internal fun resolveNextAgentPhase(
    agentModeEnabled: Boolean,
    snapshot: AgentSessionSnapshot,
    phaseOverride: AgentPhase? = null
): AgentPhase {
    if (phaseOverride != null) return phaseOverride
    if (!agentModeEnabled) return AgentPhase.IDLE
    val allTasksCompleted = snapshot.tasks.isNotEmpty() &&
        snapshot.tasks.all { it.status == AgentTaskStatus.DONE } &&
        snapshot.lastVerifyReport?.ok != false
    return if ((snapshot.phase == AgentPhase.EXECUTE || snapshot.phase == AgentPhase.VERIFY) && !allTasksCompleted) {
        AgentPhase.EXECUTE
    } else {
        AgentPhase.PLAN
    }
}

class AgentTaskStateStore(private val stateDir: File) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Any()
    private val cache = mutableMapOf<String, AgentSessionSnapshot>()

    @Volatile
    private var activeConvoId: String = ""

    private val _activeState = MutableStateFlow(AgentSessionSnapshot(conversationId = ""))
    val activeState: StateFlow<AgentSessionSnapshot> = _activeState.asStateFlow()

    init {
        stateDir.mkdirs()
    }

    fun selectConversation(conversationId: String): AgentSessionSnapshot = synchronized(lock) {
        activeConvoId = conversationId
        val snap = getOrLoadLocked(conversationId)
        _activeState.value = snap
        snap
    }

    fun get(conversationId: String): AgentSessionSnapshot = synchronized(lock) {
        getOrLoadLocked(conversationId)
    }

    fun setPhase(conversationId: String, phase: AgentPhase, awaitingApproval: Boolean = false): AgentSessionSnapshot =
        update(conversationId) {
            it.copy(phase = phase, awaitingPlanApproval = awaitingApproval)
        }

    fun setProfile(conversationId: String, requested: AgentProfile, resolved: AgentProfile): AgentSessionSnapshot =
        update(conversationId) {
            it.copy(requestedProfile = requested, resolvedProfile = resolved)
        }

    fun setPlan(conversationId: String, summary: String, tasks: List<AgentTaskItem>, awaitingApproval: Boolean): AgentSessionSnapshot =
        update(conversationId) {
            it.copy(
                planSummary = summary.trim().take(800),
                tasks = tasks.take(16),
                awaitingPlanApproval = awaitingApproval
            )
        }

    fun upsertTask(
        conversationId: String,
        id: String,
        title: String? = null,
        status: AgentTaskStatus,
        note: String? = null
    ): AgentSessionSnapshot = update(conversationId) { cur ->
        val existingIdx = cur.tasks.indexOfFirst { it.id == id }
        val updated = cur.tasks.toMutableList()
        if (existingIdx >= 0) {
            val prev = updated[existingIdx]
            updated[existingIdx] = prev.copy(
                title = title?.takeIf { it.isNotBlank() } ?: prev.title,
                status = status,
                note = note?.takeIf { it.isNotBlank() } ?: prev.note
            )
        } else {
            updated.add(
                AgentTaskItem(
                    id = id,
                    title = title?.takeIf { it.isNotBlank() } ?: id,
                    status = status,
                    note = note?.takeIf { it.isNotBlank() }
                )
            )
        }
        cur.copy(tasks = updated.take(16))
    }

    fun setVerifyReport(conversationId: String, report: VerifyReport?): AgentSessionSnapshot =
        update(conversationId) { it.copy(lastVerifyReport = report) }

    fun setWorkspace(conversationId: String, workspaceId: String): AgentSessionSnapshot =
        update(conversationId) { it.copy(activeWorkspaceId = workspaceId) }

    fun clearSession(conversationId: String) = synchronized(lock) {
        val fresh = AgentSessionSnapshot(conversationId = conversationId)
        cache[conversationId] = fresh
        fileFor(conversationId).delete()
        if (activeConvoId == conversationId) _activeState.value = fresh
    }

    fun formatPromptBlock(conversationId: String): String {
        val s = get(conversationId)
        if (s.phase == AgentPhase.IDLE && s.planSummary.isNullOrBlank() && s.tasks.isEmpty()) return ""
        return buildString {
            appendLine("[Agent Mode]")
            appendLine("Phase: ${s.phase.name} | Profile: ${s.resolvedProfile.name}")
            if (s.phase == AgentPhase.PLAN) {
                appendLine("Rule: PLAN phase is strictly READ-ONLY. Inspect files/docs/web, call task_update(action=\"set_plan\") with clear steps, then stop for user approval.")
            } else if (s.phase == AgentPhase.EXECUTE) {
                appendLine("Rule: EXECUTE phase allows workspace edits (prefer patch_file over write_file). Update task_update progress as you go, then call request_verify when ready.")
            } else if (s.phase == AgentPhase.VERIFY) {
                appendLine("Rule: VERIFY phase validates changes deterministically with zero LLM tokens where possible.")
            }
            if (!s.planSummary.isNullOrBlank()) {
                appendLine("Plan: ${s.planSummary.take(400)}")
            }
            if (s.tasks.isNotEmpty()) {
                appendLine("Tasks:")
                s.tasks.forEach { t ->
                    val note = t.note?.takeIf { it.isNotBlank() }?.let { " — ${it.take(60)}" }.orEmpty()
                    appendLine("- [${t.status.name}] ${t.id}: ${t.title}$note")
                }
            }
            s.lastVerifyReport?.let { rep ->
                appendLine("LastVerify: ${if (rep.ok) "PASS" else "FAIL"} (${rep.summary})")
            }
        }.trimEnd()
    }

    private fun update(conversationId: String, transform: (AgentSessionSnapshot) -> AgentSessionSnapshot): AgentSessionSnapshot =
        synchronized(lock) {
            val cur = getOrLoadLocked(conversationId)
            val next = transform(cur).copy(updatedAtMs = System.currentTimeMillis())
            cache[conversationId] = next
            runCatching {
                val target = fileFor(conversationId)
                val tmp = File(target.parentFile, "${target.name}.tmp")
                tmp.writeText(json.encodeToString(next), Charsets.UTF_8)
                if (!tmp.renameTo(target)) { tmp.copyTo(target, overwrite = true); tmp.delete() }
            }
            if (activeConvoId == conversationId) _activeState.value = next
            next
        }

    private fun getOrLoadLocked(conversationId: String): AgentSessionSnapshot {
        cache[conversationId]?.let { return it }
        val file = fileFor(conversationId)
        val loaded = if (conversationId.isNotBlank() && file.exists()) {
            runCatching { json.decodeFromString<AgentSessionSnapshot>(file.readText(Charsets.UTF_8)) }.getOrNull()
        } else null
        val resolved = loaded ?: AgentSessionSnapshot(conversationId = conversationId)
        cache[conversationId] = resolved
        return resolved
    }

    private fun fileFor(conversationId: String): File {
        val safe = conversationId.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.take(64).ifBlank { "default" }
        return File(stateDir, "$safe.json")
    }
}
