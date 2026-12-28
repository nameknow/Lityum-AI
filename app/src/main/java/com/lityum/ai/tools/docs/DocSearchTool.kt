package com.lityum.ai.tools.docs

import com.lityum.ai.ai.JsonSafe
import com.lityum.ai.ai.int
import com.lityum.ai.ai.str
import com.lityum.ai.data.DocIndexStore
import com.lityum.ai.tools.LityumTool
import com.lityum.ai.tools.ToolExecutionResult
import java.util.Locale

class DocSearchTool(
    private val docStore: DocIndexStore
) : LityumTool {

    override val name: String = "doc_search"
    override val oneLineSummary: String =
        "Search or read line/chunk ranges from large attached documents indexed in local SQLite FTS5."

    override val detailedGuide: String = """Tool: doc_search
Retrieves targeted sections from large attached documents (>3,000 chars) stored in local SQLite FTS5.
Actions:
- action="list": List indexed documents with doc_id, line count, chunk count.
- action="search", query="<keywords>", doc_id="<optional>", limit=<1..10>: Search chunks via FTS5.
- action="read_chunk", doc_id="<id>", chunk_index=<int>: Read a specific chunk verbatim.
- action="read_lines", doc_id="<id>", start_line=<int>, end_line=<int>: Read up to 200 lines."""

    override suspend fun execute(argumentsJson: String): ToolExecutionResult {
        val obj = JsonSafe.parseObjectOrNull(argumentsJson)
            ?: return err("Geçersiz JSON parametreleri.")
        val action = obj.str("action")?.trim()?.lowercase(Locale.ROOT).orEmpty()

        return when (action) {
            "list" -> handleList()
            "search" -> handleSearch(
                query = obj.str("query").orEmpty().trim(),
                docId = obj.str("doc_id")?.trim()?.takeIf { it.isNotEmpty() },
                limit = (obj.int("limit") ?: 5).coerceIn(1, 10)
            )
            "read_chunk" -> handleReadChunk(
                docId = obj.str("doc_id").orEmpty().trim(),
                chunkIndex = obj.int("chunk_index") ?: 0
            )
            "read_lines" -> handleReadLines(
                docId = obj.str("doc_id").orEmpty().trim(),
                startLine = obj.int("start_line") ?: 1,
                endLine = obj.int("end_line") ?: 80
            )
            else -> err("Geçersiz action '$action'. Kullanım: list, search, read_chunk, read_lines.")
        }
    }

    private fun handleList(): ToolExecutionResult {
        val docs = docStore.listDocuments(20)
        if (docs.isEmpty()) return ok("İndekslenmiş büyük belge yok.")
        val text = docs.joinToString("\n") { d ->
            "- ${d.docId} | ${d.displayName} (${d.charCount} karakter, ${d.lineCount} satır, ${d.chunkCount} parça)"
        }
        return ok(text)
    }

    private fun handleSearch(query: String, docId: String?, limit: Int): ToolExecutionResult {
        if (query.isBlank()) return err("search için query parametresi gerekli.")
        val hits = docStore.search(query, docId, limit)
        if (hits.isEmpty()) return ok("'$query' için belge eşleşmesi bulunamadı.")
        val text = buildString {
            appendLine("Belge Eşleşmeleri (${hits.size} parça):")
            hits.forEachIndexed { idx, hit ->
                appendLine("${idx + 1}. [${hit.docId} · parça #${hit.chunkIndex} · satır ${hit.startLine}-${hit.endLine}] ${hit.displayName}")
                appendLine("   ${hit.snippet.replace("\n", " ")}")
            }
        }.trimEnd()
        return ok(cap(text))
    }

    private fun handleReadChunk(docId: String, chunkIndex: Int): ToolExecutionResult {
        if (docId.isBlank()) return err("read_chunk için doc_id gerekli.")
        val chunk = docStore.readChunk(docId, chunkIndex)
            ?: return err("Parça bulunamadı: $docId #$chunkIndex")
        val header = "[$docId · parça #${chunk.chunkIndex} · satır ${chunk.startLine}-${chunk.endLine}]"
        return ok(cap("$header\n${chunk.text}"))
    }

    private fun handleReadLines(docId: String, startLine: Int, endLine: Int): ToolExecutionResult {
        if (docId.isBlank()) return err("read_lines için doc_id gerekli.")
        val body = docStore.readLines(docId, startLine, endLine)
            ?: return err("Belge veya satır aralığı bulunamadı: $docId ($startLine-$endLine)")
        return ok(cap("[$docId · satır $startLine-${endLine.coerceAtLeast(startLine)}]\n$body"))
    }

    private fun cap(text: String): String =
        if (text.length <= MAX_OUT) text else text.take(MAX_OUT) + "\n...[kırpıldı]"

    private fun ok(text: String) = ToolExecutionResult("", name, text, isError = false)
    private fun err(text: String) = ToolExecutionResult("", name, "Hata: $text", isError = true)

    private companion object {
        const val MAX_OUT = 3_600
    }
}
