package com.lityum.ai.data

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase

internal object MemoryDatabaseSchema {
    const val DB_NAME = "lityum_memory_v2.db"
    const val DB_VERSION = 1
    const val TABLE_MEMORY_ITEMS = "memory_items"
    const val TABLE_MEMORY_FTS = "memory_fts"
    const val TABLE_CHAT_FTS = "chat_fts"
    const val TABLE_CHAT_FALLBACK = "chat_fallback"
    const val DEFAULT_ACTIVE_CACHE_LIMIT = 50

    fun createTables(db: SQLiteDatabase): Pair<Boolean, Boolean> {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_MEMORY_ITEMS (
                id TEXT PRIMARY KEY,
                topic_key TEXT NOT NULL,
                title TEXT NOT NULL,
                l0_summary TEXT NOT NULL,
                l1_overview TEXT NOT NULL,
                l2_content TEXT NOT NULL,
                valid_from_ms INTEGER NOT NULL,
                superseded_at_ms INTEGER,
                updated_at_ms INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_memory_topic_active ON $TABLE_MEMORY_ITEMS(topic_key, superseded_at_ms)"
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_CHAT_FALLBACK (
                message_id TEXT PRIMARY KEY,
                conversation_id TEXT NOT NULL,
                conversation_title TEXT NOT NULL,
                role TEXT NOT NULL,
                text TEXT NOT NULL,
                timestamp_ms INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_chat_fallback_conv ON $TABLE_CHAT_FALLBACK(conversation_id)"
        )
        val hasMemoryFts = runCatching {
            db.execSQL(
                """
                CREATE VIRTUAL TABLE IF NOT EXISTS $TABLE_MEMORY_FTS USING fts5(
                    memory_id UNINDEXED,
                    topic_key,
                    title,
                    l0_summary,
                    l1_overview,
                    l2_content
                )
                """.trimIndent()
            )
            true
        }.getOrDefault(false)

        val hasChatFts = runCatching {
            db.execSQL(
                """
                CREATE VIRTUAL TABLE IF NOT EXISTS $TABLE_CHAT_FTS USING fts5(
                    conversation_id UNINDEXED,
                    conversation_title,
                    message_id UNINDEXED,
                    role UNINDEXED,
                    text,
                    timestamp_ms UNINDEXED
                )
                """.trimIndent()
            )
            true
        }.getOrDefault(false)

        return hasMemoryFts to hasChatFts
    }

    fun tableExists(db: SQLiteDatabase, tableName: String): Boolean =
        db.rawQuery("SELECT 1 FROM sqlite_master WHERE name = ? LIMIT 1", arrayOf(tableName))
            .use { it.moveToFirst() }

    fun queryActiveMemories(db: SQLiteDatabase, limit: Int): List<MemoryItem> =
        db.rawQuery(
            """
            SELECT id, topic_key, title, l0_summary, l1_overview, l2_content,
                   valid_from_ms, superseded_at_ms, updated_at_ms
            FROM $TABLE_MEMORY_ITEMS
            WHERE superseded_at_ms IS NULL
            ORDER BY updated_at_ms DESC
            LIMIT ?
            """.trimIndent(),
            arrayOf(limit.toString())
        ).use(::readMemories)

    fun findMemory(db: SQLiteDatabase, idOrTopicKey: String, activeOnly: Boolean): MemoryItem? {
        val raw = idOrTopicKey.trim()
        if (raw.isEmpty()) return null
        val normalizedKey = MemoryQuerySanitizer.normalizeTopicKey(raw)
        val activeClause = if (activeOnly) "AND superseded_at_ms IS NULL" else ""
        return db.rawQuery(
            """
            SELECT id, topic_key, title, l0_summary, l1_overview, l2_content,
                   valid_from_ms, superseded_at_ms, updated_at_ms
            FROM $TABLE_MEMORY_ITEMS
            WHERE (id = ? OR topic_key = ?) $activeClause
            ORDER BY updated_at_ms DESC
            LIMIT 1
            """.trimIndent(),
            arrayOf(raw, normalizedKey)
        ).use { cursor -> if (cursor.moveToFirst()) readMemoryRow(cursor) else null }
    }

    fun searchMemoriesLike(db: SQLiteDatabase, query: String, limit: Int): List<MemoryItem> {
        val tokens = MemoryQuerySanitizer.extractTokens(query)
        if (tokens.isEmpty()) return emptyList()
        val where = tokens.joinToString(" OR ") {
            "(topic_key LIKE ? OR title LIKE ? OR l0_summary LIKE ? OR l1_overview LIKE ? OR l2_content LIKE ?)"
        }
        val args = mutableListOf<String>()
        tokens.forEach { t -> repeat(5) { args.add("%$t%") } }
        args.add(limit.toString())
        return db.rawQuery(
            """
            SELECT id, topic_key, title, l0_summary, l1_overview, l2_content,
                   valid_from_ms, superseded_at_ms, updated_at_ms
            FROM $TABLE_MEMORY_ITEMS
            WHERE superseded_at_ms IS NULL AND ($where)
            ORDER BY updated_at_ms DESC
            LIMIT ?
            """.trimIndent(),
            args.toTypedArray()
        ).use(::readMemories)
    }

    fun searchChatsLike(db: SQLiteDatabase, query: String, limit: Int): List<ChatSearchHit> {
        val tokens = MemoryQuerySanitizer.extractTokens(query)
        if (tokens.isEmpty()) return emptyList()
        val where = tokens.joinToString(" OR ") { "(conversation_title LIKE ? OR text LIKE ?)" }
        val args = mutableListOf<String>()
        tokens.forEach { t -> args.add("%$t%"); args.add("%$t%") }
        args.add(limit.toString())
        return db.rawQuery(
            """
            SELECT conversation_id, conversation_title, message_id, role, substr(text, 1, 220), timestamp_ms
            FROM $TABLE_CHAT_FALLBACK
            WHERE $where
            ORDER BY timestamp_ms DESC
            LIMIT ?
            """.trimIndent(),
            args.toTypedArray()
        ).use(::readChatHits)
    }

    fun readMemories(cursor: Cursor): List<MemoryItem> {
        val list = mutableListOf<MemoryItem>()
        while (cursor.moveToNext()) list.add(readMemoryRow(cursor))
        return list
    }

    fun readMemoryRow(cursor: Cursor): MemoryItem = MemoryItem(
        id = cursor.getString(0),
        topicKey = cursor.getString(1),
        title = cursor.getString(2),
        l0Summary = cursor.getString(3),
        l1Overview = cursor.getString(4),
        l2Content = cursor.getString(5),
        validFromMs = cursor.getLong(6),
        supersededAtMs = if (cursor.isNull(7)) null else cursor.getLong(7),
        updatedAtMs = cursor.getLong(8)
    )

    fun readChatHits(cursor: Cursor): List<ChatSearchHit> {
        val list = mutableListOf<ChatSearchHit>()
        while (cursor.moveToNext()) {
            list.add(
                ChatSearchHit(
                    conversationId = cursor.getString(0),
                    conversationTitle = cursor.getString(1),
                    messageId = cursor.getString(2),
                    role = cursor.getString(3),
                    snippet = cursor.getString(4),
                    timestampMs = cursor.getLong(5)
                )
            )
        }
        return list
    }
}
