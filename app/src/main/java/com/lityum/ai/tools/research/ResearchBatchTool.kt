package com.lityum.ai.tools.research

import com.lityum.ai.ai.JsonSafe
import com.lityum.ai.ai.arr
import com.lityum.ai.ai.asObj
import com.lityum.ai.ai.asPrim
import com.lityum.ai.ai.str
import com.lityum.ai.data.DocIndexStore
import com.lityum.ai.data.MemoryDatabase
import com.lityum.ai.data.WebSource
import com.lityum.ai.tools.LityumTool
import com.lityum.ai.tools.ToolExecutionResult
import com.lityum.ai.tools.mcp.McpTool
import com.lityum.ai.tools.web.WebSearchTool
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.Locale

/**
 * Parallel read-only fan-out across web search, URL fetch (guarded by WebUrlGuard inside WebSearchTool),
 * local SQLite FTS5 documents, memory FTS5, and read-only MCP list_tools/inspect calls.
 */
class ResearchBatchTool(
    private val webSearchTool: WebSearchTool,
    private val docStore: DocIndexStore,
    private val memoryDb: MemoryDatabase,
    private val mcpTool: McpTool,
    private val webSearchEnabled: () -> Boolean = { true }
) : LityumTool {

    override val name: String = "research_batch"
    override val oneLineSummary: String =
        "Execute multiple read-only web, document FTS5, memory, and MCP inspection queries in parallel and return compact cited digests."

    override val detailedGuide: String = """Tool: research_batch
Parallel read-only research fan-out. Returns compact structured digests instead of raw HTML.
Parameters (JSON):
- web_queries (array, max 4): Focused web search queries.
- fetch_urls (array, max 2): Specific HTTP(S) URLs to extract readable text.
- doc_queries (array, max 3): Keywords to search inside local FTS5-indexed documents.
- memory_queries (array, max 2): Keywords to search memory + past chats.
- mcp_reads (array, max 3): Read-only MCP specs: {"action":"list_tools"|"inspect","server":"...","tool_name":"..."}."""

    private data class BranchResult(
        val heading: String,
        val body: String,
        val sources: List<WebSource> = emptyList(),
        val isError: Boolean = false
    )

    override suspend fun execute(argumentsJson: String): ToolExecutionResult = coroutineScope {
        val obj = JsonSafe.parseObjectOrNull(argumentsJson)
            ?: return@coroutineScope err("Geçersiz JSON parametreleri.")

        val webQueries = if (webSearchEnabled()) {
            obj.arr("web_queries")?.mapNotNull { it.asPrim()?.content?.trim()?.takeIf(String::isNotEmpty) }?.take(4).orEmpty()
        } else emptyList()
        val fetchUrls = if (webSearchEnabled()) {
            obj.arr("fetch_urls")?.mapNotNull { it.asPrim()?.content?.trim()?.takeIf { u -> u.startsWith("http") } }?.take(2).orEmpty()
        } else emptyList()
        val docQueries = obj.arr("doc_queries")?.mapNotNull { it.asPrim()?.content?.trim()?.takeIf(String::isNotEmpty) }?.take(3).orEmpty()
        val memQueries = obj.arr("memory_queries")?.mapNotNull { it.asPrim()?.content?.trim()?.takeIf(String::isNotEmpty) }?.take(2).orEmpty()
        val mcpReads = obj.arr("mcp_reads")?.mapNotNull { it.asObj() }?.take(3).orEmpty()

        if (webQueries.isEmpty() && fetchUrls.isEmpty() && docQueries.isEmpty() && memQueries.isEmpty() && mcpReads.isEmpty()) {
            return@coroutineScope err("En az 1 araştırma görevi girilmelidir (web_queries, fetch_urls, doc_queries, memory_queries, mcp_reads).")
        }

        val deferreds = buildList {
            webQueries.forEach { q ->
                add(async {
                    val payload = buildJsonObject { put("queries", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive(q)) }) }.toString()
                    val res = runCatching { webSearchTool.execute(payload) }.getOrNull()
                    if (res == null || res.isError) BranchResult("Web: $q", res?.output?.take(180) ?: "Arama başarısız", isError = true)
                    else BranchResult("Web: $q", compactDigest(res.output, 700), res.webSources)
                })
            }
            fetchUrls.forEach { url ->
                add(async {
                    val payload = buildJsonObject {
                        put("queries", buildJsonArray {})
                        put("fetch_urls", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive(url)) })
                    }.toString()
                    val res = runCatching { webSearchTool.execute(payload) }.getOrNull()
                    if (res == null || res.isError) BranchResult("URL: $url", res?.output?.take(180) ?: "Sayfa okunamadı", isError = true)
                    else BranchResult("URL: $url", compactDigest(res.output, 800), res.webSources)
                })
            }
            docQueries.forEach { q ->
                add(async {
                    val hits = docStore.search(q, limit = 4)
                    val body = if (hits.isEmpty()) "Eşleşme yok." else hits.joinToString("\n") { h ->
                        "- [${h.docId} #${h.chunkIndex} L${h.startLine}-${h.endLine}] ${h.snippet.take(180)}"
                    }
                    BranchResult("Belge FTS5: $q", body)
                })
            }
            memQueries.forEach { q ->
                add(async {
                    val mems = memoryDb.searchMemories(q, limit = 3)
                    val chats = memoryDb.searchChats(q, limit = 3)
                    val body = buildString {
                        mems.forEach { appendLine("- [Hafıza/${it.topicKey}] ${it.l0Summary.take(140)}") }
                        chats.forEach { appendLine("- [Sohbet/${it.conversationTitle}] ${it.snippet.take(140)}") }
                    }.trim().ifBlank { "Eşleşme yok." }
                    BranchResult("Hafıza: $q", body)
                })
            }
            mcpReads.forEach { reqObj ->
                add(async {
                    val act = reqObj.str("action")?.trim()?.lowercase(Locale.ROOT).orEmpty()
                    if (act !in setOf("list_tools", "inspect")) {
                        BranchResult("MCP Okuma", "Güvenlik: research_batch yalnızca list_tools veya inspect destekler.", isError = true)
                    } else {
                        val res = runCatching { mcpTool.execute(reqObj.toString()) }.getOrNull()
                        if (res == null || res.isError) BranchResult("MCP: $act", res?.output?.take(180) ?: "MCP hatası", isError = true)
                        else BranchResult("MCP: $act", compactDigest(res.output, 600))
                    }
                })
            }
        }

        val results = deferreds.awaitAll()
        val allSources = LinkedHashMap<String, WebSource>()
        results.forEach { branch -> branch.sources.forEach { allSources.putIfAbsent(it.url, it) } }
        val okCount = results.count { !it.isError }
        val combined = buildString {
            appendLine("[research_batch: $okCount/${results.size} başarılı]")
            results.forEach { branch ->
                appendLine("\n## ${branch.heading}")
                appendLine(branch.body)
            }
        }.trim().let { if (it.length <= MAX_OUT) it else it.take(MAX_OUT) + "\n...[kırpıldı]" }

        ToolExecutionResult(
            invocationId = "",
            toolName = name,
            output = combined,
            webSources = allSources.values.take(8),
            isError = okCount == 0
        )
    }

    private fun compactDigest(raw: String, maxChars: Int): String {
        val cleaned = raw.replace(Regex("[ \\t]+"), " ").replace(Regex("\n{3,}"), "\n\n").trim()
        return if (cleaned.length <= maxChars) cleaned else cleaned.take(maxChars - 3).trimEnd() + "..."
    }

    private fun err(text: String) = ToolExecutionResult("", name, "Hata: $text", isError = true)

    private companion object {
        const val MAX_OUT = 4_200
    }
}
