package com.lityum.ai.data

import com.lityum.ai.ai.JsonSafe
import java.util.Locale

class WorkspaceVerifier(
    private val workspaceManager: WorkspaceManager,
    private val jsRunner: (suspend (script: String, inputJson: String) -> ModuleRunResult)? = null
) {
    suspend fun verifyWorkspace(workspaceId: String, focusPaths: List<String> = emptyList()): VerifyReport {
        val entries = workspaceManager.listFiles(workspaceId, maxDepth = 5).filterNot { it.isDirectory }
        val targets = if (focusPaths.isNotEmpty()) {
            val wanted = focusPaths.toSet()
            entries.filter { it.relativePath in wanted }.ifEmpty { entries }
        } else {
            entries
        }
        val issues = mutableListOf<VerifyIssue>()
        var jsTestsRun = 0
        var lastRuntimeOut: String? = null

        for (entry in targets.take(25)) {
            val content = workspaceManager.readFile(workspaceId, entry.relativePath).getOrNull() ?: continue
            val ext = entry.relativePath.substringAfterLast('.', "").lowercase(Locale.ROOT)
            when (ext) {
                "json" -> checkJson(entry.relativePath, content, issues)
                "html", "htm", "svg" -> checkHtmlOrSvg(entry.relativePath, content, issues)
                "kt", "kts", "java", "js", "jsx", "ts", "tsx", "css" -> {
                    checkBrackets(entry.relativePath, content, issues)
                }
            }
            if (jsRunner != null && (entry.relativePath.endsWith(".test.js") || entry.relativePath.endsWith("_verify.js"))) {
                jsTestsRun++
                val res = jsRunner.invoke(content, "{}")
                lastRuntimeOut = res.output.take(400)
                if (!res.ok) {
                    issues.add(VerifyIssue(entry.relativePath, null, res.output.take(240)))
                }
            }
        }

        val errorCount = issues.count { !it.isWarning }
        val summary = buildString {
            append("${targets.size} dosya kontrol edildi")
            if (jsTestsRun > 0) append(", $jsTestsRun JS testi çalıştırıldı")
            append(if (errorCount == 0) " — hata yok." else " — $errorCount hata bulundu.")
        }
        return VerifyReport(
            ok = errorCount == 0,
            checkedFiles = targets.size,
            jsTestsRun = jsTestsRun,
            summary = summary,
            issues = issues.take(15),
            runtimeOutput = lastRuntimeOut
        )
    }

    internal fun checkJson(path: String, content: String, out: MutableList<VerifyIssue>) {
        if (content.isBlank()) {
            out.add(VerifyIssue(path, 1, "Boş JSON dosyası."))
            return
        }
        val parsed = runCatching { JsonSafe.lenient.parseToJsonElement(content) }.exceptionOrNull()
        if (parsed != null) {
            out.add(VerifyIssue(path, null, "JSON sözdizimi hatası: ${parsed.message?.take(120)}"))
        }
    }

    internal fun checkHtmlOrSvg(path: String, content: String, out: MutableList<VerifyIssue>) {
        val voidTags = setOf("meta", "link", "br", "hr", "img", "input", "source", "area", "base", "col", "embed", "param", "track", "wbr", "path", "circle", "rect", "line", "ellipse", "polygon", "polyline", "stop", "use")
        val tagRegex = Regex("""<(/?)([a-zA-Z][a-zA-Z0-9\-]*)\b[^>]*?(/?)>""")
        val stack = ArrayDeque<String>()
        val sanitized = content
            .replace(Regex("""<!--[\s\S]*?-->"""), "")
            .replace(Regex("""<script[\s\S]*?</script>""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""<style[\s\S]*?</style>""", RegexOption.IGNORE_CASE), "")
        for (m in tagRegex.findAll(sanitized)) {
            val isClosing = m.groupValues[1] == "/"
            val tag = m.groupValues[2].lowercase(Locale.ROOT)
            val isSelf = m.groupValues[3] == "/" || tag in voidTags
            if (isSelf) continue
            if (!isClosing) {
                stack.addLast(tag)
            } else {
                val idx = stack.lastIndexOf(tag)
                if (idx < 0) {
                    out.add(VerifyIssue(path, null, "Eşleşmeyen kapanış etiketi: </$tag>", isWarning = true))
                } else {
                    while (stack.size > idx) stack.removeLast()
                }
            }
        }
        if (stack.isNotEmpty()) {
            out.add(VerifyIssue(path, null, "Kapatılmamış etiket(ler): ${stack.takeLast(3).joinToString(", ")}", isWarning = true))
        }
    }

    internal fun checkBrackets(path: String, content: String, out: MutableList<VerifyIssue>) {
        val stack = ArrayDeque<Pair<Char, Int>>()
        var line = 1
        var inSingle = false
        var inDouble = false
        var inTripleDouble = false
        var inTemplate = false
        var inLineComment = false
        var inBlockComment = false
        var i = 0

        while (i < content.length) {
            val ch = content[i]
            val next = if (i + 1 < content.length) content[i + 1] else '\u0000'
            if (ch == '\n') { line++; inLineComment = false; i++; continue }
            if (inLineComment) { i++; continue }
            if (inBlockComment) {
                if (ch == '*' && next == '/') { inBlockComment = false; i += 2 } else i++
                continue
            }
            if (inTripleDouble) {
                if (ch == '"' && i + 2 < content.length && content[i + 1] == '"' && content[i + 2] == '"') {
                    while (i + 3 < content.length && content[i + 3] == '"') i++
                    inTripleDouble = false
                    i += 3
                } else {
                    i++
                }
                continue
            }
            if (inSingle || inDouble || inTemplate) {
                if (ch == '\\') { i += 2; continue }
                if (inSingle && ch == '\'') inSingle = false
                else if (inDouble && ch == '"') inDouble = false
                else if (inTemplate && ch == '`') inTemplate = false
                i++; continue
            }
            if (ch == '/' && next == '/') { inLineComment = true; i += 2; continue }
            if (ch == '/' && next == '*') { inBlockComment = true; i += 2; continue }
            if (ch == '"' && i + 2 < content.length && content[i + 1] == '"' && content[i + 2] == '"') {
                inTripleDouble = true
                i += 3
                continue
            }
            when (ch) {
                '\'' -> inSingle = true
                '"' -> inDouble = true
                '`' -> inTemplate = true
                '(', '[', '{' -> stack.addLast(ch to line)
                ')', ']', '}' -> {
                    val expected = when (ch) { ')' -> '('; ']' -> '['; else -> '{' }
                    if (stack.isEmpty() || stack.last().first != expected) {
                        out.add(VerifyIssue(path, line, "Eşleşmeyen '$ch' karakteri (satır $line)."))
                        return
                    }
                    stack.removeLast()
                }
            }
            i++
        }
        if (stack.isNotEmpty()) {
            val (open, openLine) = stack.last()
            out.add(VerifyIssue(path, openLine, "Kapatılmamış '$open' karakteri (satır $openLine)."))
        }
    }
}
