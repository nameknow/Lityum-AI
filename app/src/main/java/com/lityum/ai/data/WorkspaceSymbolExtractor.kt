package com.lityum.ai.data

import java.util.Locale

/**
 * Zero-token structural outline extractor for Kotlin, Java, JS/TS, Python, HTML, CSS, SQL, and JSON.
 * Lets agents map files in ~10x fewer tokens than reading whole files verbatim.
 */
object WorkspaceSymbolExtractor {
    private val ktJavaRegex = Regex(
        """^\s*(?:(?:public|private|protected|internal|open|abstract|sealed|data|enum|override|suspend|inline|final|static)\s+)*(class|interface|object|fun|enum\s+class)\s+([A-Za-z_][A-Za-z0-9_]*)(?:<[^>]+>)?(?:\s*\([^)]{0,72}\))?"""
    )
    private val jsClassRegex = Regex("""^\s*(?:export\s+(?:default\s+)?)?(class|interface|type)\s+([A-Za-z_$][A-Za-z0-9_$]*)""")
    private val jsFnRegex = Regex("""^\s*(?:export\s+(?:default\s+)?)?(?:async\s+)?function\s+([A-Za-z_$][A-Za-z0-9_$]*)\s*\([^)]{0,64}\)""")
    private val jsArrowRegex = Regex("""^\s*(?:export\s+)?(?:const|let|var)\s+([A-Za-z_$][A-Za-z0-9_$]*)\s*=\s*(?:async\s+)?(?:\([^)]{0,48}\)|[A-Za-z_$][A-Za-z0-9_$]*)\s*=>""")
    private val pyRegex = Regex("""^\s*(?:async\s+)?(def|class)\s+([A-Za-z_][A-Za-z0-9_]*)\s*(?:\([^)]{0,64}\))?""")
    private val htmlHeadingOrId = Regex("""(?:<(h[1-3]|section|main|header|footer|form|canvas|svg)[^>]*id=["']([^"']+)["']|id=["']([^"']+)["'])""", RegexOption.IGNORE_CASE)
    private val cssSelector = Regex("""^\s*([.#@][A-Za-z0-9_\-:]+(?:\s*,\s*[.#][A-Za-z0-9_\-:]+)?)\s*\{""")
    private val sqlRegex = Regex("""^\s*CREATE\s+(?:OR\s+REPLACE\s+)?(?:TABLE|VIEW|INDEX|FUNCTION|TRIGGER)\s+(?:IF\s+NOT\s+EXISTS\s+)?([A-Za-z0-9_."]+)""", RegexOption.IGNORE_CASE)
    private val jsonTopKey = Regex("""^  "([^"]+)"\s*:""")

    fun extract(relativePath: String, content: String, maxSymbols: Int = 80): List<SymbolEntry> {
        val ext = relativePath.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val lines = content.replace("\r\n", "\n").split("\n")
        val out = mutableListOf<SymbolEntry>()

        for ((idx, line) in lines.withIndex()) {
            if (out.size >= maxSymbols) break
            val lineNo = idx + 1
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("//") || trimmed.startsWith("#")) continue

            val symbol: Pair<String, String>? = when (ext) {
                "kt", "kts", "java" -> ktJavaRegex.find(line)?.let { m ->
                    m.groupValues[1] to m.value.trim().take(90)
                }
                "js", "jsx", "ts", "tsx", "mjs" -> {
                    jsClassRegex.find(line)?.let { it.groupValues[1] to it.value.trim().take(90) }
                        ?: jsFnRegex.find(line)?.let { "fn" to it.value.trim().take(90) }
                        ?: jsArrowRegex.find(line)?.let { "fn" to "${it.groupValues[1]} => ..." }
                }
                "py" -> pyRegex.find(line)?.let { m ->
                    m.groupValues[1] to m.value.trim().take(90)
                }
                "html", "htm", "svg" -> htmlHeadingOrId.find(line)?.let { m ->
                    val id = m.groupValues[2].ifBlank { m.groupValues[3] }
                    val tag = m.groupValues[1].ifBlank { "id" }
                    if (id.isNotBlank()) tag to "#$id" else null
                }
                "css" -> cssSelector.find(line)?.let { "rule" to it.groupValues[1].trim() }
                "sql" -> sqlRegex.find(line)?.let { "sql" to it.value.trim().take(90) }
                "json" -> if (line.startsWith("  \"") && !line.startsWith("    ")) {
                    jsonTopKey.find(line)?.let { "key" to it.groupValues[1] }
                } else null
                else -> ktJavaRegex.find(line)?.let { it.groupValues[1] to it.value.trim().take(90) }
                    ?: jsFnRegex.find(line)?.let { "fn" to it.value.trim().take(90) }
                    ?: pyRegex.find(line)?.let { it.groupValues[1] to it.value.trim().take(90) }
            }

            if (symbol != null) {
                out.add(SymbolEntry(relativePath, lineNo, symbol.first, symbol.second))
            }
        }
        return out
    }

    fun formatCompactOutline(entries: List<SymbolEntry>): String {
        if (entries.isEmpty()) return "(Sembol bulunamadı)"
        return entries.groupBy { it.relativePath }.entries.joinToString("\n") { (path, items) ->
            val header = "$path:"
            val body = items.joinToString("\n") { "  L${it.lineNumber}: ${it.signature}" }
            "$header\n$body"
        }
    }
}
