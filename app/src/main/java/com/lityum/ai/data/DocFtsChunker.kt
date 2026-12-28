package com.lityum.ai.data

import java.security.MessageDigest
import java.util.Locale

data class DocChunk(
    val docId: String,
    val chunkIndex: Int,
    val startLine: Int,
    val endLine: Int,
    val text: String
)

data class DocRecord(
    val docId: String,
    val displayName: String,
    val mimeType: String,
    val charCount: Int,
    val lineCount: Int,
    val chunkCount: Int,
    val preview: String,
    val indexedAtMs: Long = System.currentTimeMillis()
)

data class DocSearchHit(
    val docId: String,
    val displayName: String,
    val chunkIndex: Int,
    val startLine: Int,
    val endLine: Int,
    val snippet: String
)

interface DocIndexStore {
    fun indexDocument(displayName: String, mimeType: String, fullText: String, preferredDocId: String? = null): DocRecord
    fun search(query: String, docId: String? = null, limit: Int = 5): List<DocSearchHit>
    fun readChunk(docId: String, chunkIndex: Int): DocChunk?
    fun readLines(docId: String, startLine: Int, endLine: Int): String?
    fun listDocuments(limit: Int = 20): List<DocRecord>
    fun getDocument(docId: String): DocRecord?
    fun deleteDocument(docId: String): Boolean
}

object DocFtsChunker {
    const val LARGE_DOC_THRESHOLD_CHARS = 3_000
    const val DEFAULT_CHUNK_CHARS = 900
    const val DEFAULT_OVERLAP_CHARS = 120
    private const val PREVIEW_CHARS = 240

    fun shouldIndex(text: String?): Boolean =
        !text.isNullOrBlank() && text.length > LARGE_DOC_THRESHOLD_CHARS

    fun stableDocId(displayName: String, fullText: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$displayName:${fullText.length}:${fullText.take(512)}".toByteArray(Charsets.UTF_8))
        val hex = digest.take(6).joinToString("") { "%02x".format(it) }
        return "doc_$hex"
    }

    fun chunkText(
        docId: String,
        fullText: String,
        targetChars: Int = DEFAULT_CHUNK_CHARS,
        overlapChars: Int = DEFAULT_OVERLAP_CHARS
    ): List<DocChunk> {
        val normalized = fullText.replace("\r\n", "\n")
        if (normalized.isBlank()) return emptyList()
        val lines = normalized.split("\n")
        val chunks = mutableListOf<DocChunk>()
        var startIdx = 0
        var chunkIdx = 0

        while (startIdx < lines.size) {
            val sb = StringBuilder()
            var endIdx = startIdx
            while (endIdx < lines.size) {
                val line = lines[endIdx]
                val nextLen = if (sb.isEmpty()) line.length else sb.length + 1 + line.length
                if (sb.isNotEmpty() && nextLen > targetChars) break
                if (sb.isNotEmpty()) sb.append('\n')
                sb.append(line)
                endIdx++
            }
            val chunkText = sb.toString()
            if (chunkText.isNotEmpty()) {
                chunks.add(
                    DocChunk(
                        docId = docId,
                        chunkIndex = chunkIdx++,
                        startLine = startIdx + 1,
                        endLine = endIdx,
                        text = chunkText
                    )
                )
            }
            if (endIdx >= lines.size) break
            var overlapAcc = 0
            var nextStart = endIdx
            while (nextStart > startIdx + 1 && overlapAcc < overlapChars) {
                nextStart--
                overlapAcc += lines[nextStart].length + 1
            }
            startIdx = nextStart.coerceAtLeast(startIdx + 1)
        }
        return chunks
    }

    fun buildPreview(fullText: String): String {
        val cleaned = fullText.replace(Regex("\\s+"), " ").trim()
        return if (cleaned.length <= PREVIEW_CHARS) cleaned else cleaned.take(PREVIEW_CHARS - 3).trimEnd() + "..."
    }

    fun buildCompactStub(record: DocRecord): String = buildString {
        append("[İndekslenmiş Belge: ").append(record.displayName)
        append(" | doc_id=").append(record.docId)
        append(" | ").append(record.charCount).append(" karakter, ")
        append(record.lineCount).append(" satır, ")
        append(record.chunkCount).append(" parça]\n")
        append("Önizleme: ").append(record.preview).append('\n')
        append("Not: İlgili bölümleri çekmek için doc_search(action=\"search\"|\"read_chunk\"|\"read_lines\", doc_id=\"")
        append(record.docId).append("\") aracını kullan.")
    }

    fun formatPromptIndex(docs: List<DocRecord>, maxItems: Int = 8): String {
        if (docs.isEmpty()) return ""
        return docs.take(maxItems).joinToString("\n") { d ->
            "- ${d.docId}: ${d.displayName} (${d.lineCount} satır, ${d.chunkCount} parça)"
        }
    }
}

class InMemoryDocIndexStore : DocIndexStore {
    private val records = LinkedHashMap<String, DocRecord>()
    private val chunksByDoc = LinkedHashMap<String, List<DocChunk>>()
    private val linesByDoc = LinkedHashMap<String, List<String>>()

    override fun indexDocument(
        displayName: String,
        mimeType: String,
        fullText: String,
        preferredDocId: String?
    ): DocRecord {
        val docId = preferredDocId?.takeIf { it.isNotBlank() } ?: DocFtsChunker.stableDocId(displayName, fullText)
        val normalized = fullText.replace("\r\n", "\n")
        val lines = normalized.split("\n")
        val chunks = DocFtsChunker.chunkText(docId, normalized)
        val record = DocRecord(
            docId = docId,
            displayName = displayName.ifBlank { "belge" },
            mimeType = mimeType,
            charCount = normalized.length,
            lineCount = lines.size,
            chunkCount = chunks.size,
            preview = DocFtsChunker.buildPreview(normalized)
        )
        records[docId] = record
        chunksByDoc[docId] = chunks
        linesByDoc[docId] = lines
        return record
    }

    override fun search(query: String, docId: String?, limit: Int): List<DocSearchHit> {
        val tokens = MemoryQuerySanitizer.extractTokens(query).map { it.lowercase(Locale.ROOT) }
        if (tokens.isEmpty()) return emptyList()
        val targetDocs = if (docId.isNullOrBlank()) records.keys.toList() else listOf(docId)
        val scored = mutableListOf<Pair<Int, DocSearchHit>>()

        for (id in targetDocs) {
            val rec = records[id] ?: continue
            val chunks = chunksByDoc[id].orEmpty()
            for (chunk in chunks) {
                val lower = chunk.text.lowercase(Locale.ROOT)
                var score = 0
                for (tok in tokens) {
                    if (lower.contains(tok)) score += 1
                }
                if (score > 0) {
                    val snippet = chunk.text.replace(Regex("\\s+"), " ").trim().take(220)
                    scored.add(score to DocSearchHit(id, rec.displayName, chunk.chunkIndex, chunk.startLine, chunk.endLine, snippet))
                }
            }
        }
        return scored.sortedByDescending { it.first }.take(limit.coerceIn(1, 20)).map { it.second }
    }

    override fun readChunk(docId: String, chunkIndex: Int): DocChunk? =
        chunksByDoc[docId]?.firstOrNull { it.chunkIndex == chunkIndex }

    override fun readLines(docId: String, startLine: Int, endLine: Int): String? {
        val lines = linesByDoc[docId] ?: return null
        if (lines.isEmpty()) return ""
        val from = startLine.coerceIn(1, lines.size)
        val to = endLine.coerceIn(from, minOf(lines.size, from + 199))
        return (from..to).joinToString("\n") { ln -> "$ln: ${lines[ln - 1]}" }
    }

    override fun listDocuments(limit: Int): List<DocRecord> =
        records.values.sortedByDescending { it.indexedAtMs }.take(limit.coerceIn(1, 50))

    override fun getDocument(docId: String): DocRecord? = records[docId]

    override fun deleteDocument(docId: String): Boolean {
        chunksByDoc.remove(docId)
        linesByDoc.remove(docId)
        return records.remove(docId) != null
    }
}
