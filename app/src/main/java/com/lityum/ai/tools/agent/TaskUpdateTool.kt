package com.lityum.ai.tools.agent

import com.lityum.ai.ai.AgentExecutionContext
import com.lityum.ai.ai.AgentTaskStateStore
import com.lityum.ai.ai.JsonSafe
import com.lityum.ai.ai.arr
import com.lityum.ai.ai.asObj
import com.lityum.ai.ai.str
import com.lityum.ai.data.AgentPhase
import com.lityum.ai.data.AgentTaskItem
import com.lityum.ai.data.AgentTaskStatus
import com.lityum.ai.tools.LityumTool
import com.lityum.ai.tools.ToolExecutionResult
import kotlin.coroutines.coroutineContext
import java.util.Locale

class TaskUpdateTool(
    private val store: AgentTaskStateStore,
    private val activeConversationId: () -> String
) : LityumTool {

    override val name: String = "task_update"
    override val oneLineSummary: String =
        "Manage the live agent plan and checklist (set_plan, update, list, request_verify)."

    override val detailedGuide: String = """Tool: task_update
Tracks structured steps inside the collapsible AgentTaskCard UI.
NOTE: You cannot switch PLAN -> EXECUTE yourself; the user must approve the plan.
Actions:
- action="set_plan", summary="<short plan>", tasks=[{"id":"t1","title":"...","status":"PENDING"}]
- action="update", id="t1", status="PENDING|IN_PROGRESS|DONE|FAILED", title="<optional>", note="<optional>"
- action="list"
- action="request_verify": Request deterministic zero-token verification of workspace changes."""

    override suspend fun execute(argumentsJson: String): ToolExecutionResult {
        val obj = JsonSafe.parseObjectOrNull(argumentsJson)
            ?: return err("Geçersiz JSON parametreleri.")
        val convoId = (coroutineContext[AgentExecutionContext]?.conversationId?.takeIf { it.isNotBlank() }
            ?: activeConversationId()).ifBlank { "default" }
        val action = obj.str("action")?.trim()?.lowercase(Locale.ROOT).orEmpty()

        return when (action) {
            "set_plan" -> {
                val summary = obj.str("summary").orEmpty().trim()
                val rawTasks = obj.arr("tasks").orEmpty()
                val parsedTasks = rawTasks.mapIndexedNotNull { idx, elem ->
                    val tObj = elem.asObj() ?: return@mapIndexedNotNull null
                    val id = tObj.str("id")?.takeIf { it.isNotBlank() } ?: "t${idx + 1}"
                    val title = tObj.str("title")?.takeIf { it.isNotBlank() } ?: return@mapIndexedNotNull null
                    val status = parseStatus(tObj.str("status"))
                    val note = tObj.str("note")?.takeIf { it.isNotBlank() }
                    AgentTaskItem(id, title.take(100), status, note?.take(140))
                }
                if (summary.isBlank() && parsedTasks.isEmpty()) {
                    return err("set_plan için summary veya tasks gerekli.")
                }
                val current = store.get(convoId)
                val awaiting = current.phase == AgentPhase.PLAN
                val next = store.setPlan(convoId, summary.ifBlank { "Plan oluşturuldu" }, parsedTasks, awaiting)
                ok("Plan kaydedildi (${next.tasks.size} adım).${if (awaiting) " Kullanıcı onayı bekleniyor." else ""}")
            }
            "update" -> {
                val id = obj.str("id")?.trim().orEmpty()
                if (id.isBlank()) return err("update için id gerekli.")
                val status = parseStatus(obj.str("status"))
                val next = store.upsertTask(
                    conversationId = convoId,
                    id = id,
                    title = obj.str("title")?.trim(),
                    status = status,
                    note = obj.str("note")?.trim()
                )
                val found = next.tasks.firstOrNull { it.id == id }
                ok("Görev güncellendi: [${found?.status?.name ?: status.name}] $id")
            }
            "list" -> {
                val snap = store.get(convoId)
                if (snap.tasks.isEmpty() && snap.planSummary.isNullOrBlank()) {
                    return ok("Kayıtlı görev listesi yok.")
                }
                val text = buildString {
                    snap.planSummary?.let { appendLine("Plan: $it") }
                    snap.tasks.forEach { t ->
                        appendLine("- [${t.status.name}] ${t.id}: ${t.title}${t.note?.let { " ($it)" }.orEmpty()}")
                    }
                }.trimEnd()
                ok(text)
            }
            "request_verify" -> ok("Doğrulama (VERIFY) kapısı tetiklendi.")
            else -> err("Geçersiz action '$action'. Kullanım: set_plan, update, list, request_verify.")
        }
    }

    private fun parseStatus(raw: String?): AgentTaskStatus = when (raw?.trim()?.uppercase(Locale.ROOT)) {
        "IN_PROGRESS", "RUNNING", "DOING" -> AgentTaskStatus.IN_PROGRESS
        "DONE", "COMPLETED", "OK" -> AgentTaskStatus.DONE
        "FAILED", "ERROR" -> AgentTaskStatus.FAILED
        else -> AgentTaskStatus.PENDING
    }

    private fun ok(text: String) = ToolExecutionResult("", name, text, isError = false)
    private fun err(text: String) = ToolExecutionResult("", name, "Hata: $text", isError = true)
}
