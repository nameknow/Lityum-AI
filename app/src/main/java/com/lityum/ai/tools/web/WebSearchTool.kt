package com.lityum.ai.tools.web

import android.net.Uri
import android.text.Html
import com.lityum.ai.data.WebSource
import com.lityum.ai.tools.LityumTool
import com.lityum.ai.tools.ToolExecutionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class WebSearchTool(
    private val httpClient: OkHttpClient
) : LityumTool {
    private val json = Json { ignoreUnknownKeys = true }

    override val name: String = "web_search"
    override val oneLineSummary: String =
        "Search the web using 1-3 focused queries you write yourself (never copy-paste raw user prompts)."

    override val detailedGuide: String = """Tool: web_search
Formulate 1-3 short, keyword-focused search queries yourself. NEVER pass the user's raw sentence verbatim.
Parameters (JSON):
- queries (required, array of 1-3 strings): Focused web search queries.
- fetch_urls (optional, array of up to 2 URLs): Specific HTTP(S) URLs to fetch and read as clean text.
Returns: Numbered search results (title, URL, snippet) plus extracted readable page text if fetch_urls provided."""

    private data class SearchHit(val title: String, val url: String, val snippet: String)

    override suspend fun execute(argumentsJson: String): ToolExecutionResult = withContext(Dispatchers.IO) {
        val obj = runCatching { json.parseToJsonElement(argumentsJson).jsonObject }.getOrNull()
            ?: return@withContext ToolExecutionResult("", name, "Hata: Geçersiz JSON parametreleri.", isError = true)

        val queries = obj["queries"]?.jsonArray
            ?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }
            ?.take(3)
            .orEmpty()
        val fetchUrls = obj["fetch_urls"]?.jsonArray
            ?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf { u -> u.startsWith("http://") || u.startsWith("https://") } }
            ?.take(2)
            .orEmpty()

        if (queries.isEmpty() && fetchUrls.isEmpty()) {
            return@withContext ToolExecutionResult(
                invocationId = "",
                toolName = name,
                output = "Hata: En az 1 odaklanmış arama sorgusu (queries) veya URL (fetch_urls) girilmelidir.",
                isError = true
            )
        }

        val sb = StringBuilder()
        var successCount = 0
        val errors = mutableListOf<String>()
        val collectedSources = LinkedHashMap<String, WebSource>()

        for (query in queries) {
            runCatching { searchDuckDuckGo(query) }
                .onSuccess { hits ->
                    successCount++
                    sb.append("## Sorgu: ").append(query).append('\n')
                    if (hits.isEmpty()) {
                        sb.append("(Sonuç bulunamadı)\n\n")
                    } else {
                        hits.forEachIndexed { idx, hit ->
                            sb.append(idx + 1).append(". ").append(hit.title).append('\n')
                            sb.append("   URL: ").append(hit.url).append('\n')
                            if (hit.snippet.isNotBlank()) {
                                sb.append("   Özet: ").append(hit.snippet).append('\n')
                            }
                            collectedSources.putIfAbsent(
                                hit.url,
                                WebSource(
                                    title = hit.title.ifBlank { extractDomain(hit.url) },
                                    url = hit.url,
                                    domain = extractDomain(hit.url)
                                )
                            )
                        }
                        sb.append('\n')
                    }
                }
                .onFailure { err -> errors.add("'$query' araması başarısız: ${err.message}") }
        }

        for (targetUrl in fetchUrls) {
            runCatching { fetchReadablePage(targetUrl) }
                .onSuccess { text ->
                    successCount++
                    sb.append("## Sayfa İçeriği: ").append(targetUrl).append('\n')
                    sb.append(text).append("\n\n")
                    val domain = extractDomain(targetUrl)
                    collectedSources.putIfAbsent(targetUrl, WebSource(title = domain, url = targetUrl, domain = domain))
                }
                .onFailure { err -> errors.add("'$targetUrl' okunamadı: ${err.message}") }
        }

        if (successCount == 0) {
            return@withContext ToolExecutionResult(
                invocationId = "",
                toolName = name,
                output = "Web araması başarısız oldu: ${errors.joinToString("; ")}",
                isError = true
            )
        }

        if (errors.isNotEmpty()) sb.append("Not: ").append(errors.joinToString("; "))
        ToolExecutionResult(
            invocationId = "",
            toolName = name,
            output = sb.toString().trim(),
            webSources = collectedSources.values.take(8),
            isError = false
        )
    }

    private fun extractDomain(url: String): String =
        runCatching { Uri.parse(url).host?.removePrefix("www.").orEmpty() }
            .getOrDefault("")
            .ifBlank { url.removePrefix("https://").removePrefix("http://").substringBefore("/") }

    private fun searchDuckDuckGo(query: String): List<SearchHit> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val primaryHtml = runCatching { fetchRaw("https://html.duckduckgo.com/html/?q=$encoded") }.getOrNull()
        val primaryHits = primaryHtml?.let(::parseDdgHtml).orEmpty()
        if (primaryHits.isNotEmpty()) return primaryHits.take(6)

        val liteHtml = fetchRaw("https://lite.duckduckgo.com/lite/?q=$encoded")
        return parseDdgLite(liteHtml).take(6)
    }

    private fun fetchRaw(url: String): String {
        val client = httpClient.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .callTimeout(12, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()

        var currentUrl = url
        repeat(MAX_REDIRECTS + 1) { hop ->
            val check = WebUrlGuard.validate(currentUrl, resolveDns = true)
            if (!check.allowed) {
                throw SecurityException(check.reason ?: "URL güvenlik nedeniyle engellendi.")
            }

            val request = Request.Builder()
                .url(currentUrl)
                .addHeader("User-Agent", USER_AGENT)
                .addHeader("Accept-Language", "tr-TR,tr;q=0.9,en-US;q=0.8,en;q=0.7")
                .get()
                .build()

            client.newCall(request).execute().use { resp ->
                if (resp.code in 300..399) {
                    val location = resp.header("Location")?.trim()
                        ?: throw IllegalStateException("Redirect Location başlığı eksik (HTTP ${resp.code}).")
                    if (hop >= MAX_REDIRECTS) throw IllegalStateException("Çok fazla yönlendirme ($MAX_REDIRECTS).")
                    currentUrl = URI(currentUrl).resolve(location).toString()
                    return@use
                }
                if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                val bytes = resp.body?.source()?.let { src ->
                    src.request(MAX_BYTES)
                    val len = minOf(src.buffer.size, MAX_BYTES)
                    src.buffer.readByteArray(len)
                } ?: ByteArray(0)
                return String(bytes, Charsets.UTF_8)
            }
        }
        throw IllegalStateException("Yönlendirme sınırı aşıldı.")
    }

    private fun parseDdgHtml(html: String): List<SearchHit> {
        val linkRegex = Regex("""<a[^>]*class="[^"]*result__a[^"]*"[^>]*href="([^"]+)"[^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val snippetRegex = Regex("""class="[^"]*result__snippet[^"]*"[^>]*>(.*?)</(?:a|div)>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val links = linkRegex.findAll(html).toList()
        val snippets = snippetRegex.findAll(html).toList()
        return links.mapIndexedNotNull { idx, match ->
            val cleanUrl = decodeDdgRedirect(cleanHtmlText(match.groupValues[1]))
            if (!cleanUrl.startsWith("http")) return@mapIndexedNotNull null
            SearchHit(cleanHtmlText(match.groupValues[2]), cleanUrl, snippets.getOrNull(idx)?.groupValues?.get(1)?.let(::cleanHtmlText).orEmpty())
        }
    }

    private fun parseDdgLite(html: String): List<SearchHit> {
        val linkRegex = Regex("""<a[^>]*class=['"]result-link['"][^>]*href=['"]([^'"]+)['"][^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val snippetRegex = Regex("""<td[^>]*class=['"]result-snippet['"][^>]*>(.*?)</td>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val links = linkRegex.findAll(html).toList()
        val snippets = snippetRegex.findAll(html).toList()
        return links.mapIndexedNotNull { idx, match ->
            val cleanUrl = decodeDdgRedirect(cleanHtmlText(match.groupValues[1]))
            if (!cleanUrl.startsWith("http")) return@mapIndexedNotNull null
            SearchHit(cleanHtmlText(match.groupValues[2]), cleanUrl, snippets.getOrNull(idx)?.groupValues?.get(1)?.let(::cleanHtmlText).orEmpty())
        }
    }

    private fun fetchReadablePage(url: String): String {
        val html = fetchRaw(url)
        val stripped = html
            .replace(Regex("""<script[\s\S]*?</script>""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""<style[\s\S]*?</style>""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""<svg[\s\S]*?</svg>""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""<nav[\s\S]*?</nav>""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""<footer[\s\S]*?</footer>""", RegexOption.IGNORE_CASE), " ")
        return cleanHtmlText(stripped).take(MAX_PAGE_CHARS).ifBlank { "(Metin içeriği çıkarılamadı)" }
    }

    private fun decodeDdgRedirect(url: String): String {
        if (!url.contains("uddg=")) return if (url.startsWith("//")) "https:$url" else url
        val param = url.substringAfter("uddg=").substringBefore("&")
        return runCatching { URLDecoder.decode(param, "UTF-8") }.getOrDefault(url)
    }

    private fun cleanHtmlText(raw: String): String {
        val withoutTags = raw.replace(Regex("""<[^>]+>"""), " ")
        val decoded = Html.fromHtml(withoutTags, Html.FROM_HTML_MODE_LEGACY).toString()
        return decoded.replace(Regex("""\s+"""), " ").trim()
    }

    private companion object {
        const val USER_AGENT = "Mozilla/5.0 (Linux; Android 15; Pixel 9) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        const val MAX_BYTES = 250_000L
        const val MAX_PAGE_CHARS = 3500
        const val MAX_REDIRECTS = 5
    }
}
