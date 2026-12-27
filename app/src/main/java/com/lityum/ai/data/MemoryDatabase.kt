package com.lityum.ai.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.lityum.ai.data.MemoryDatabaseSchema.DB_NAME
import com.lityum.ai.data.MemoryDatabaseSchema.DB_VERSION
import com.lityum.ai.data.MemoryDatabaseSchema.DEFAULT_ACTIVE_CACHE_LIMIT
import com.lityum.ai.data.MemoryDatabaseSchema.TABLE_CHAT_FALLBACK
import com.lityum.ai.data.MemoryDatabaseSchema.TABLE_CHAT_FTS
import com.lityum.ai.data.MemoryDatabaseSchema.TABLE_MEMORY_FTS
import com.lityum.ai.data.MemoryDatabaseSchema.TABLE_MEMORY_ITEMS
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

class MemoryDatabase(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    private val lock = Any()
    private val _activeMemories = MutableStateFlow<List<MemoryItem>>(emptyList())
    val activeMemories: StateFlow<List<MemoryItem>> = _activeMemories.asStateFlow()

    @Volatile
    private var hasMemoryFts: Boolean = false

    @Volatile
    private var hasChatFts: Boolean = false

    init {
        synchronized(lock) {
            runCatching {
                val db = readableDatabase
                hasMemoryFts = MemoryDatabaseSchema.tableExists(db, TABLE_MEMORY_FTS)
                hasChatFts = MemoryDatabaseSchema.tableExists(db, TABLE_CHAT_FTS)
                refreshActiveMemoriesLocked(db)
            }
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        val (memFts, chatFts) = MemoryDatabaseSchema.createTables(db)
        hasMemoryFts = memFts
        hasChatFts = chatFts
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        onCreate(db)
    }

    fun upsertMemory(
        topicKey: String,
        title: String,
        l0Summary: String,
        l1Overview: String,
        l2Content: String
    ): MemoryItem = synchronized(lock) {
        val db = writableDatabase
        val now = System.currentTimeMillis()
        val normalizedKey = MemoryQuerySanitizer.normalizeTopicKey(topicKey)
        val item = MemoryItem(
            id = UUID.randomUUID().toString(),
            topicKey = normalizedKey,
            title = title.trim(),
            l0Summary = l0Summary.trim(),
            l1Overview = l1Overview.trim(),
            l2Content = l2Content.trim(),
            validFromMs = now,
            supersededAtMs = null,
            updatedAtMs = now
        )

        db.beginTransaction()
        try {
            val activeIds = mutableListOf<String>()
            db.rawQuery(
                "SELECT id FROM $TABLE_MEMORY_ITEMS WHERE topic_key = ? AND superseded_at_ms IS NULL",
                arrayOf(normalizedKey)
            ).use { cursor ->
                while (cursor.moveToNext()) activeIds.add(cursor.getString(0))
            }

            if (activeIds.isNotEmpty()) {
                val cvUpdate = ContentValues().apply {
                    put("superseded_at_ms", now)
                    put("updated_at_ms", now)
                }
                db.update(
                    TABLE_MEMORY_ITEMS,
                    cvUpdate,
                    "topic_key = ? AND superseded_at_ms IS NULL",
                    arrayOf(normalizedKey)
                )
                if (hasMemoryFts) {
                    activeIds.forEach { oldId ->
                        runCatching { db.delete(TABLE_MEMORY_FTS, "memory_id = ?", arrayOf(oldId)) }
                    }
                }
            }

            val cv = ContentValues().apply {
                put("id", item.id)
                put("topic_key", item.topicKey)
                put("title", item.title)
                put("l0_summary", item.l0Summary)
                put("l1_overview", item.l1Overview)
                put("l2_content", item.l2Content)
                put("valid_from_ms", item.validFromMs)
                putNull("superseded_at_ms")
                put("updated_at_ms", item.updatedAtMs)
            }
            db.insertOrThrow(TABLE_MEMORY_ITEMS, null, cv)

            if (hasMemoryFts) {
                runCatching {
                    val ftsCv = ContentValues().apply {
                        put("memory_id", item.id)
                        put("topic_key", item.topicKey)
                        put("title", item.title)
                        put("l0_summary", item.l0Summary)
                        put("l1_overview", item.l1Overview)
                        put("l2_content", item.l2Content)
                    }
                    db.insert(TABLE_MEMORY_FTS, null, ftsCv)
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        refreshActiveMemoriesLocked(db)
        item
    }

    fun supersedeMemory(idOrTopicKey: String): Boolean = synchronized(lock) {
        val db = writableDatabase
        val target = MemoryDatabaseSchema.findMemory(db, idOrTopicKey, activeOnly = true) ?: return@synchronized false
        val now = System.currentTimeMillis()
        val cv = ContentValues().apply {
            put("superseded_at_ms", now)
            put("updated_at_ms", now)
        }
        val updated = db.update(TABLE_MEMORY_ITEMS, cv, "id = ?", arrayOf(target.id)) > 0
        if (updated && hasMemoryFts) {
            runCatching { db.delete(TABLE_MEMORY_FTS, "memory_id = ?", arrayOf(target.id)) }
        }
        refreshActiveMemoriesLocked(db)
        updated
    }

    fun deleteMemory(id: String): Boolean = synchronized(lock) {
        val db = writableDatabase
        val deleted = db.delete(TABLE_MEMORY_ITEMS, "id = ?", arrayOf(id)) > 0
        if (deleted && hasMemoryFts) {
            runCatching { db.delete(TABLE_MEMORY_FTS, "memory_id = ?", arrayOf(id)) }
        }
        refreshActiveMemoriesLocked(db)
        deleted
    }

    fun listActiveMemories(limit: Int = 30): List<MemoryItem> = synchronized(lock) {
        MemoryDatabaseSchema.queryActiveMemories(readableDatabase, limit.coerceIn(1, 200))
    }

    fun getMemory(idOrTopicKey: String): MemoryItem? = synchronized(lock) {
        MemoryDatabaseSchema.findMemory(readableDatabase, idOrTopicKey, activeOnly = true)
            ?: MemoryDatabaseSchema.findMemory(readableDatabase, idOrTopicKey, activeOnly = false)
    }

    fun searchMemories(query: String, limit: Int = 6): List<MemoryItem> = synchronized(lock) {
        val safeLimit = limit.coerceIn(1, 50)
        val ftsQuery = MemoryQuerySanitizer.toSafeFtsQuery(query)
        if (ftsQuery.isEmpty()) return@synchronized emptyList()
        val db = readableDatabase

        if (hasMemoryFts) {
            val ftsResults = runCatching {
                val sql = """
                    SELECT m.id, m.topic_key, m.title, m.l0_summary, m.l1_overview,
                           m.l2_content, m.valid_from_ms, m.superseded_at_ms, m.updated_at_ms
                    FROM $TABLE_MEMORY_FTS f
                    INNER JOIN $TABLE_MEMORY_ITEMS m ON m.id = f.memory_id
                    WHERE $TABLE_MEMORY_FTS MATCH ? AND m.superseded_at_ms IS NULL
                    ORDER BY bm25($TABLE_MEMORY_FTS)
                    LIMIT ?
                """.trimIndent()
                db.rawQuery(sql, arrayOf(ftsQuery, safeLimit.toString())).use(MemoryDatabaseSchema::readMemories)
            }.getOrNull()
            if (ftsResults != null) return@synchronized ftsResults
        }
        MemoryDatabaseSchema.searchMemoriesLike(db, query, safeLimit)
    }

    fun indexMessage(
        conversationId: String,
        conversationTitle: String,
        message: ChatMessage
    ) = indexMessage(
        conversationId = conversationId,
        conversationTitle = conversationTitle,
        messageId = message.id,
        role = message.role.name,
        text = message.text,
        timestampMs = message.timestampMs
    )

    fun indexMessage(
        conversationId: String,
        conversationTitle: String,
        messageId: String,
        role: String,
        text: String,
        timestampMs: Long
    ) = synchronized(lock) {
        if (text.isBlank()) return@synchronized
        val db = writableDatabase
        val cv = ContentValues().apply {
            put("message_id", messageId)
            put("conversation_id", conversationId)
            put("conversation_title", conversationTitle)
            put("role", role)
            put("text", text)
            put("timestamp_ms", timestampMs)
        }
        db.insertWithOnConflict(TABLE_CHAT_FALLBACK, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        if (hasChatFts) {
            runCatching {
                db.delete(TABLE_CHAT_FTS, "message_id = ?", arrayOf(messageId))
                db.insert(TABLE_CHAT_FTS, null, cv)
            }
        }
    }

    fun deleteConversationIndex(conversationId: String) = synchronized(lock) {
        val db = writableDatabase
        db.delete(TABLE_CHAT_FALLBACK, "conversation_id = ?", arrayOf(conversationId))
        if (hasChatFts) {
            runCatching { db.delete(TABLE_CHAT_FTS, "conversation_id = ?", arrayOf(conversationId)) }
        }
    }

    fun syncConversationsIfEmpty(conversations: List<Conversation>) = synchronized(lock) {
        if (conversations.isEmpty()) return@synchronized
        val db = writableDatabase
        val count = db.rawQuery("SELECT COUNT(*) FROM $TABLE_CHAT_FALLBACK", null)
            .use { if (it.moveToFirst()) it.getLong(0) else 0L }
        if (count > 0L) return@synchronized

        db.beginTransaction()
        try {
            conversations.forEach { conv ->
                conv.messages.forEach { msg ->
                    if (msg.text.isNotBlank()) {
                        val cv = ContentValues().apply {
                            put("message_id", msg.id)
                            put("conversation_id", conv.id)
                            put("conversation_title", conv.title)
                            put("role", msg.role.name)
                            put("text", msg.text)
                            put("timestamp_ms", msg.timestampMs)
                        }
                        db.insertWithOnConflict(TABLE_CHAT_FALLBACK, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
                        if (hasChatFts) runCatching { db.insert(TABLE_CHAT_FTS, null, cv) }
                    }
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun searchChats(query: String, limit: Int = 6): List<ChatSearchHit> = synchronized(lock) {
        val safeLimit = limit.coerceIn(1, 50)
        val ftsQuery = MemoryQuerySanitizer.toSafeFtsQuery(query)
        if (ftsQuery.isEmpty()) return@synchronized emptyList()
        val db = readableDatabase

        if (hasChatFts) {
            val ftsHits = runCatching {
                val sql = """
                    SELECT conversation_id, conversation_title, message_id, role,
                           snippet($TABLE_CHAT_FTS, 4, '[', ']', '...', 18), timestamp_ms
                    FROM $TABLE_CHAT_FTS
                    WHERE $TABLE_CHAT_FTS MATCH ?
                    ORDER BY bm25($TABLE_CHAT_FTS)
                    LIMIT ?
                """.trimIndent()
                db.rawQuery(sql, arrayOf(ftsQuery, safeLimit.toString())).use(MemoryDatabaseSchema::readChatHits)
            }.getOrNull()
            if (ftsHits != null) return@synchronized ftsHits
        }
        MemoryDatabaseSchema.searchChatsLike(db, query, safeLimit)
    }

    private fun refreshActiveMemoriesLocked(db: SQLiteDatabase) {
        _activeMemories.value = MemoryDatabaseSchema.queryActiveMemories(db, DEFAULT_ACTIVE_CACHE_LIMIT)
    }
}
