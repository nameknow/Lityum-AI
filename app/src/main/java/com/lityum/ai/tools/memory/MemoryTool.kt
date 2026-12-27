package com.lityum.ai.tools.memory

import com.lityum.ai.data.MemoryDatabase
import com.lityum.ai.data.MemoryLevel
import com.lityum.ai.data.MemoryQuerySanitizer
import com.lityum.ai.tools.LityumTool
import com.lityum.ai.tools.ToolExecutionResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Locale

class MemoryTool(
    private val memoryDb: MemoryDatabase
) : LityumTool {

    private val json = Json { ignoreUnknownKeys = true }

    override val name: String = "memory_tool"
    override val oneLineSummary: String =
        "Search past chats/memories via FTS5, read L0/L1/L2 memory details, or save/supersede structured memories."

    override val detailedGuide: String = """Tool: memory_tool
Layered personal memory (L0/L1/L2) + SQLite FTS5 past chat search.
Usage discipline:
- Use action="search" when the user refers to past conversations, preferences, decisions, or saved notes.
- Use action="read" with level="L1" (or "L2" for full content) to expand a specific memory item from [Runtime Context].
- Use action="save" or action="supersede" ONLY when the user asks you to remember/update/forget something, or shares a clear durable preference/fact worth saving.

Parameters (JSON):
- action (required): "search" | "read" | "save" | "supersede" | "list"
- query (search): Search keywords for FTS5 memory + chat history lookup.
- limit (optional int, default 5): Max items per section.
- id / topic_key (read, save, supersede): Memory ID or normalized topic slug (e.g. "calisma-tercihi").
- level (read, optional): "L0" | "L1" | "L2" (default "L1").
- title (save): Short human title (max 80 chars).
- l0 (save): 1-line compact summary (max 140 chars).
- l1 (save): 3-5 line overview (max 600 chars).
- l2 (save): Full detail text (max 3000 chars)."""

    override suspend fun execute(argumentsJson: String): ToolExecutionResult {
        val obj = runCatching { json.parseToJsonElement(argumentsJson).jsonObject }.getOrNull()
            ?: return error("Geçersiz JSON parametreleri.")

        val action = obj.str("action")?.lowercase(Locale.ROOT).orEmpty()
        if (action.isEmpty()) {
            return error("action parametresi gerekli (search, read, save, supersede, list).")
        }

        return when (action) {
            "search" -> handleSearch(obj)
            "read" -> handleRead(obj)
            "save" -> handleSave(obj)
            "supersede" -> handleSupersede(obj)
            "list" -> handleList(obj)
            else -> error("Bilinmeyen action: '$action'. Kullanılabilir: search, read, save, supersede, list.")
        }
    }

    private fun handleSearch(obj: JsonObject): ToolExecutionResult {
        val query = obj.str("query").orEmpty()
        if (query.isBlank()) return error("search için query parametresi gerekli.")
        val limit = (obj["limit"]?.jsonPrimitive?.intOrNull ?: 5).coerceIn(1, 10)

        val memHits = memoryDb.searchMemories(query, limit)
        val chatHits = memoryDb.searchChats(query, limit)
        if (memHits.isEmpty() && chatHits.isEmpty()) {
            return ok("'$query' için kayıtlı hafıza veya eski sohbet eşleşmesi bulunamadı.")
        }

        val text = buildString {
            if (memHits.isNotEmpty()) {
                appendLine("Hafıza Eşleşmeleri (L0 — detay için action='read' kullan):")
                memHits.forEach { item ->
                    appendLine("- [${item.topicKey}] ${item.title}: ${item.l0Summary}")
                }
            }
            if (chatHits.isNotEmpty()) {
                if (isNotEmpty()) appendLine()
                appendLine("Eski Sohbet Eşleşmeleri:")
                chatHits.forEach { hit ->
                    appendLine("- (${hit.conversationTitle} · ${hit.role}): ${hit.snippet}")
                }
            }
        }.trimEnd()
        return ok(cap(text))
    }

    private fun handleRead(obj: JsonObject): ToolExecutionResult {
        val key = obj.str("topic_key") ?: obj.str("id").orEmpty()
        if (key.isBlank()) return error("read için id veya topic_key gerekli.")
        val level = parseLevel(obj.str("level"))
        val item = memoryDb.getMemory(key)
            ?: return error("'$key' ile eşleşen hafıza kaydı bulunamadı.")
        return ok(cap(MemoryQuerySanitizer.formatMemoryAtLevel(item, level)))
    }

    private fun handleSave(obj: JsonObject): ToolExecutionResult {
        val title = obj.str("title").orEmpty()
        val l0 = obj.str("l0").orEmpty()
        val l1 = obj.str("l1").orEmpty().ifBlank { l0 }
        val l2 = obj.str("l2").orEmpty().ifBlank { l1 }
        val topicKey = obj.str("topic_key").orEmpty().ifBlank { title }

        if (title.isBlank() || l0.isBlank()) {
            return error("save için title ve l0 alanları zorunludur.")
        }
        val saved = memoryDb.upsertMemory(
            topicKey = topicKey,
            title = title.take(80),
            l0Summary = l0.take(160),
            l1Overview = l1.take(700),
            l2Content = l2.take(3000)
        )
        return ok("Hafıza kaydedildi: [${saved.topicKey}] ${saved.title}.")
    }

    private fun handleSupersede(obj: JsonObject): ToolExecutionResult {
        val key = obj.str("topic_key") ?: obj.str("id").orEmpty()
        if (key.isBlank()) return error("supersede için id veya topic_key gerekli.")
        val okFlag = memoryDb.supersedeMemory(key)
        return if (okFlag) {
            ok("Hafıza kaydı geçersiz kılındı (arşivlendi): $key")
        } else {
            error("'$key' ile eşleşen aktif hafıza kaydı bulunamadı.")
        }
    }

    private fun handleList(obj: JsonObject): ToolExecutionResult {
        val limit = (obj["limit"]?.jsonPrimitive?.intOrNull ?: 15).coerceIn(1, 30)
        val items = memoryDb.listActiveMemories(limit)
        if (items.isEmpty()) return ok("Henüz yapılandırılmış hafıza kaydı yok.")
        val index = MemoryQuerySanitizer.formatPromptIndex(items, maxItems = limit)
        return ok("Aktif Hafıza Kayıtları (${items.size}):\n$index")
    }

    private fun parseLevel(raw: String?): MemoryLevel = when (raw?.trim()?.uppercase(Locale.ROOT)) {
        "L0" -> MemoryLevel.L0
        "L2" -> MemoryLevel.L2
        else -> MemoryLevel.L1
    }

    private fun JsonObject.str(key: String): String? =
        this[key]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

    private fun cap(text: String): String =
        if (text.length <= MAX_OUTPUT_CHARS) text else text.take(MAX_OUTPUT_CHARS) + "\n...[kesildi]"

    private fun ok(text: String) = ToolExecutionResult("", name, text, isError = false)
    private fun error(text: String) = ToolExecutionResult("", name, "Hata: $text", isError = true)

    companion object {
        private const val MAX_OUTPUT_CHARS = 3500
    }
}
