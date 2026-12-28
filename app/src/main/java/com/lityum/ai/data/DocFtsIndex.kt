package com.lityum.ai.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class DocFtsIndex(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION),
    DocIndexStore {

    private val lock = Any()
    private val _indexedDocs = MutableStateFlow<List<DocRecord>>(emptyList())
    val indexedDocs: StateFlow<List<DocRecord>> = _indexedDocs.asStateFlow()

    @Volatile
    private var hasFts5: Boolean = false

    init {
        synchronized(lock) {
            runCatching {
                val db = readableDatabase
                hasFts5 = tableExists(db, TABLE_CHUNKS_FTS)
                refreshDocsLocked(db)
            }
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_DOC_META (
                doc_id TEXT PRIMARY KEY,
                display_name TEXT NOT NULL,
                mime_type TEXT NOT NULL,
                char_count INTEGER NOT NULL,
                line_count INTEGER NOT NULL,
                chunk_count INTEGER NOT NULL,
                preview TEXT NOT NULL,
                indexed_at_ms INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_DOC_CHUNKS (
                doc_id TEXT NOT NULL,
                chunk_index INTEGER NOT NULL,
                start_line INTEGER NOT NULL,
                end_line INTEGER NOT NULL,
                text TEXT NOT NULL,
                PRIMARY KEY (doc_id, chunk_index)
            )
            """.trimIndent()
        )
        hasFts5 = runCatching {
            db.execSQL(
                """
                CREATE VIRTUAL TABLE IF NOT EXISTS $TABLE_CHUNKS_FTS USING fts5(
                    doc_id UNINDEXED,
                    chunk_index UNINDEXED,
                    start_line UNINDEXED,
                    end_line UNINDEXED,
                    text
                )
                """.trimIndent()
            )
            true
        }.getOrDefault(false)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        onCreate(db)
    }

    override fun indexDocument(
        displayName: String,
        mimeType: String,
        fullText: String,
        preferredDocId: String?
    ): DocRecord = synchronized(lock) {
        val db = writableDatabase
        val normalized = fullText.replace("\r\n", "\n")
        val docId = preferredDocId?.takeIf { it.isNotBlank() } ?: DocFtsChunker.stableDocId(displayName, normalized)
        val lines = normalized.split("\n")
        val chunks = DocFtsChunker.chunkText(docId, normalized)
        val now = System.currentTimeMillis()
        val record = DocRecord(
            docId = docId,
            displayName = displayName.ifBlank { "belge" },
            mimeType = mimeType,
            charCount = normalized.length,
            lineCount = lines.size,
            chunkCount = chunks.size,
            preview = DocFtsChunker.buildPreview(normalized),
            indexedAtMs = now
        )

        db.beginTransaction()
        try {
            db.delete(TABLE_DOC_CHUNKS, "doc_id = ?", arrayOf(docId))
            if (hasFts5) {
                runCatching { db.delete(TABLE_CHUNKS_FTS, "doc_id = ?", arrayOf(docId)) }
            }
            val metaCv = ContentValues().apply {
                put("doc_id", record.docId)
                put("display_name", record.displayName)
                put("mime_type", record.mimeType)
                put("char_count", record.charCount)
                put("line_count", record.lineCount)
                put("chunk_count", record.chunkCount)
                put("preview", record.preview)
                put("indexed_at_ms", record.indexedAtMs)
            }
            db.insertWithOnConflict(TABLE_DOC_META, null, metaCv, SQLiteDatabase.CONFLICT_REPLACE)

            chunks.forEach { chunk ->
                val cv = ContentValues().apply {
                    put("doc_id", chunk.docId)
                    put("chunk_index", chunk.chunkIndex)
                    put("start_line", chunk.startLine)
                    put("end_line", chunk.endLine)
                    put("text", chunk.text)
                }
                db.insertWithOnConflict(TABLE_DOC_CHUNKS, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
                if (hasFts5) {
                    runCatching { db.insert(TABLE_CHUNKS_FTS, null, cv) }
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        refreshDocsLocked(db)
        record
    }

    override fun search(query: String, docId: String?, limit: Int): List<DocSearchHit> = synchronized(lock) {
        val safeLimit = limit.coerceIn(1, 20)
        val ftsQuery = MemoryQuerySanitizer.toSafeFtsQuery(query)
        if (ftsQuery.isEmpty()) return@synchronized emptyList()
        val db = readableDatabase

        if (hasFts5) {
            val ftsHits = runCatching {
                val docClause = if (!docId.isNullOrBlank()) "AND f.doc_id = ?" else ""
                val sql = """
                    SELECT f.doc_id, m.display_name, f.chunk_index, f.start_line, f.end_line,
                           snippet($TABLE_CHUNKS_FTS, 4, '[', ']', '...', 20)
                    FROM $TABLE_CHUNKS_FTS f
                    INNER JOIN $TABLE_DOC_META m ON m.doc_id = f.doc_id
                    WHERE $TABLE_CHUNKS_FTS MATCH ? $docClause
                    ORDER BY bm25($TABLE_CHUNKS_FTS)
                    LIMIT ?
                """.trimIndent()
                val args = buildList {
                    add(ftsQuery)
                    if (!docId.isNullOrBlank()) add(docId)
                    add(safeLimit.toString())
                }.toTypedArray()
                db.rawQuery(sql, args).use(::readHits)
            }.getOrNull()
            if (ftsHits != null) return@synchronized ftsHits
        }
        searchLike(db, query, docId, safeLimit)
    }

    override fun readChunk(docId: String, chunkIndex: Int): DocChunk? = synchronized(lock) {
        readableDatabase.rawQuery(
            """
            SELECT doc_id, chunk_index, start_line, end_line, text
            FROM $TABLE_DOC_CHUNKS WHERE doc_id = ? AND chunk_index = ? LIMIT 1
            """.trimIndent(),
            arrayOf(docId, chunkIndex.toString())
        ).use { c ->
            if (!c.moveToFirst()) null
            else DocChunk(c.getString(0), c.getInt(1), c.getInt(2), c.getInt(3), c.getString(4))
        }
    }

    override fun readLines(docId: String, startLine: Int, endLine: Int): String? = synchronized(lock) {
        val from = startLine.coerceAtLeast(1)
        val to = endLine.coerceIn(from, from + 199)
        val rows = readableDatabase.rawQuery(
            """
            SELECT start_line, text FROM $TABLE_DOC_CHUNKS
            WHERE doc_id = ? AND end_line >= ? AND start_line <= ?
            ORDER BY chunk_index ASC
            """.trimIndent(),
            arrayOf(docId, from.toString(), to.toString())
        ).use { c ->
            val list = mutableListOf<Pair<Int, String>>()
            while (c.moveToNext()) list.add(c.getInt(0) to c.getString(1))
            list
        }
        if (rows.isEmpty()) return@synchronized null
        val lineMap = sortedMapOf<Int, String>()
        rows.forEach { (chunkStart, text) ->
            text.split("\n").forEachIndexed { idx, line ->
                val ln = chunkStart + idx
                if (ln in from..to) lineMap.putIfAbsent(ln, line)
            }
        }
        if (lineMap.isEmpty()) return@synchronized null
        lineMap.entries.joinToString("\n") { (ln, text) -> "$ln: $text" }
    }

    override fun listDocuments(limit: Int): List<DocRecord> = synchronized(lock) {
        queryDocs(readableDatabase, limit.coerceIn(1, 50))
    }

    override fun getDocument(docId: String): DocRecord? = synchronized(lock) {
        readableDatabase.rawQuery(
            """
            SELECT doc_id, display_name, mime_type, char_count, line_count, chunk_count, preview, indexed_at_ms
            FROM $TABLE_DOC_META WHERE doc_id = ? LIMIT 1
            """.trimIndent(),
            arrayOf(docId)
        ).use { c -> if (c.moveToFirst()) readRecord(c) else null }
    }

    override fun deleteDocument(docId: String): Boolean = synchronized(lock) {
        val db = writableDatabase
        db.delete(TABLE_DOC_CHUNKS, "doc_id = ?", arrayOf(docId))
        if (hasFts5) runCatching { db.delete(TABLE_CHUNKS_FTS, "doc_id = ?", arrayOf(docId)) }
        val deleted = db.delete(TABLE_DOC_META, "doc_id = ?", arrayOf(docId)) > 0
        refreshDocsLocked(db)
        deleted
    }

    private fun searchLike(db: SQLiteDatabase, query: String, docId: String?, limit: Int): List<DocSearchHit> {
        val tokens = MemoryQuerySanitizer.extractTokens(query)
        if (tokens.isEmpty()) return emptyList()
        val whereTokens = tokens.joinToString(" OR ") { "c.text LIKE ?" }
        val docClause = if (!docId.isNullOrBlank()) "AND c.doc_id = ?" else ""
        val args = buildList {
            tokens.forEach { add("%$it%") }
            if (!docId.isNullOrBlank()) add(docId)
            add(limit.toString())
        }.toTypedArray()
        return db.rawQuery(
            """
            SELECT c.doc_id, m.display_name, c.chunk_index, c.start_line, c.end_line, substr(c.text, 1, 220)
            FROM $TABLE_DOC_CHUNKS c
            INNER JOIN $TABLE_DOC_META m ON m.doc_id = c.doc_id
            WHERE ($whereTokens) $docClause
            LIMIT ?
            """.trimIndent(),
            args
        ).use(::readHits)
    }

    private fun queryDocs(db: SQLiteDatabase, limit: Int): List<DocRecord> =
        db.rawQuery(
            """
            SELECT doc_id, display_name, mime_type, char_count, line_count, chunk_count, preview, indexed_at_ms
            FROM $TABLE_DOC_META ORDER BY indexed_at_ms DESC LIMIT ?
            """.trimIndent(),
            arrayOf(limit.toString())
        ).use { c ->
            val list = mutableListOf<DocRecord>()
            while (c.moveToNext()) list.add(readRecord(c))
            list
        }

    private fun refreshDocsLocked(db: SQLiteDatabase) {
        _indexedDocs.value = queryDocs(db, 30)
    }

    private fun readRecord(c: Cursor) = DocRecord(
        c.getString(0), c.getString(1), c.getString(2), c.getInt(3),
        c.getInt(4), c.getInt(5), c.getString(6), c.getLong(7)
    )

    private fun readHits(c: Cursor): List<DocSearchHit> {
        val list = mutableListOf<DocSearchHit>()
        while (c.moveToNext()) {
            list.add(DocSearchHit(c.getString(0), c.getString(1), c.getInt(2), c.getInt(3), c.getInt(4), c.getString(5)))
        }
        return list
    }

    private fun tableExists(db: SQLiteDatabase, name: String): Boolean =
        db.rawQuery("SELECT 1 FROM sqlite_master WHERE name = ? LIMIT 1", arrayOf(name))
            .use { it.moveToFirst() }

    private companion object {
        const val DB_NAME = "lityum_docs_fts.db"
        const val DB_VERSION = 1
        const val TABLE_DOC_META = "doc_meta"
        const val TABLE_DOC_CHUNKS = "doc_chunks"
        const val TABLE_CHUNKS_FTS = "doc_chunks_fts"
    }
}
