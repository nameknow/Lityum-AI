package com.lityum.ai.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.sp

internal sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class CodeBlock(val language: String, val code: String) : MdBlock
    data class MathBlock(val latex: String) : MdBlock
    data class BulletItem(val text: String) : MdBlock
    data class NumberedItem(val number: String, val text: String) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MdBlock
    data object Divider : MdBlock
}

internal fun parseMarkdownBlocks(raw: String): List<MdBlock> {
    val lines = raw.replace("\r\n", "\n").split("\n")
    val out = mutableListOf<MdBlock>()
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()
        if (trimmed.isEmpty()) {
            i++
            continue
        }
        if (trimmed.startsWith("```")) {
            val lang = trimmed.removePrefix("```").trim()
            val codeBuf = StringBuilder()
            i++
            while (i < lines.size && !lines[i].trim().startsWith("```")) {
                if (codeBuf.isNotEmpty()) codeBuf.append('\n')
                codeBuf.append(lines[i])
                i++
            }
            if (i < lines.size) i++
            out.add(MdBlock.CodeBlock(lang, codeBuf.toString()))
            continue
        }
        if (trimmed.startsWith("$$") || trimmed.startsWith("\\[")) {
            val isBracket = trimmed.startsWith("\\[")
            val openDelim = if (isBracket) "\\[" else "$$"
            val closeDelim = if (isBracket) "\\]" else "$$"
            val rest = trimmed.removePrefix(openDelim).trim()
            if (rest.endsWith(closeDelim) && rest.length > closeDelim.length) {
                out.add(MdBlock.MathBlock(rest.removeSuffix(closeDelim).trim()))
                i++
                continue
            }
            val mathBuf = StringBuilder()
            if (rest.isNotEmpty()) mathBuf.append(rest)
            i++
            while (i < lines.size) {
                val cur = lines[i].trim()
                if (cur.endsWith(closeDelim)) {
                    val beforeClose = cur.removeSuffix(closeDelim).trim()
                    if (beforeClose.isNotEmpty()) {
                        if (mathBuf.isNotEmpty()) mathBuf.append('\n')
                        mathBuf.append(beforeClose)
                    }
                    i++
                    break
                }
                if (mathBuf.isNotEmpty()) mathBuf.append('\n')
                mathBuf.append(lines[i])
                i++
            }
            if (mathBuf.isNotEmpty()) {
                out.add(MdBlock.MathBlock(mathBuf.toString().trim()))
            }
            continue
        }
        if (trimmed == "---" || trimmed == "***" || trimmed == "___") {
            out.add(MdBlock.Divider)
            i++
            continue
        }
        val headingMatch = HEADING_REGEX.matchEntire(trimmed)
        if (headingMatch != null) {
            out.add(MdBlock.Heading(headingMatch.groupValues[1].length, headingMatch.groupValues[2]))
            i++
            continue
        }
        if (trimmed.startsWith("|") && i + 1 < lines.size && TABLE_SEP_REGEX.matches(lines[i + 1].trim())) {
            val headers = splitTableRow(trimmed)
            i += 2
            val rows = mutableListOf<List<String>>()
            while (i < lines.size && lines[i].trim().startsWith("|")) {
                rows.add(splitTableRow(lines[i].trim()))
                i++
            }
            out.add(MdBlock.Table(headers, rows))
            continue
        }
        if (trimmed.startsWith(">")) {
            val quoteLines = mutableListOf<String>()
            while (i < lines.size && lines[i].trim().startsWith(">")) {
                quoteLines.add(lines[i].trim().removePrefix(">").trim())
                i++
            }
            out.add(MdBlock.Quote(quoteLines.joinToString("\n")))
            continue
        }
        if (trimmed.startsWith("- ") || trimmed.startsWith("* ")) {
            out.add(MdBlock.BulletItem(trimmed.drop(2).trim()))
            i++
            continue
        }
        val numberedMatch = NUMBERED_REGEX.matchEntire(trimmed)
        if (numberedMatch != null) {
            out.add(MdBlock.NumberedItem("${numberedMatch.groupValues[1]}.", numberedMatch.groupValues[2]))
            i++
            continue
        }
        val para = StringBuilder(line)
        i++
        while (i < lines.size) {
            val next = lines[i].trim()
            if (next.isEmpty() || next.startsWith("```") || next.startsWith("$$") ||
                next.startsWith("\\[") || next.startsWith("#") || next.startsWith(">") ||
                next.startsWith("- ") || next.startsWith("* ") || next.startsWith("|") ||
                next == "---" || NUMBERED_REGEX.matches(next)
            ) break
            para.append('\n').append(lines[i])
            i++
        }
        out.add(MdBlock.Paragraph(para.toString()))
    }
    return out
}

private fun splitTableRow(row: String): List<String> =
    row.trim().removePrefix("|").removeSuffix("|").split("|").map { it.trim() }

private val LINK_STYLES = TextLinkStyles(
    style = SpanStyle(
        color = ClaudeColors.AccentText,
        textDecoration = TextDecoration.Underline
    )
)

internal fun parseInlineMarkdown(text: String): AnnotatedString = buildAnnotatedString {
    var idx = 0
    while (idx < text.length) {
        when {
            text.startsWith("\\(", idx) -> {
                val end = text.indexOf("\\)", idx + 2)
                if (end > idx + 2) {
                    append(formatInlineLatex(text.substring(idx + 2, end)))
                    idx = end + 2
                } else {
                    append("\\("); idx += 2
                }
            }
            text[idx] == '$' -> {
                val end = findInlineMathEnd(text, idx)
                if (end > idx + 1) {
                    append(formatInlineLatex(text.substring(idx + 1, end)))
                    idx = end + 1
                } else {
                    append('$'); idx++
                }
            }
            text.startsWith("**", idx) -> {
                val end = text.indexOf("**", idx + 2)
                if (end > idx + 2) {
                    pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                    append(parseInlineMarkdown(text.substring(idx + 2, end)))
                    pop()
                    idx = end + 2
                } else {
                    append("**"); idx += 2
                }
            }
            text.startsWith("~~", idx) -> {
                val end = text.indexOf("~~", idx + 2)
                if (end > idx + 2) {
                    pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough, color = ClaudeColors.TextMuted))
                    append(text.substring(idx + 2, end))
                    pop()
                    idx = end + 2
                } else {
                    append("~~"); idx += 2
                }
            }
            text[idx] == '`' -> {
                val end = text.indexOf('`', idx + 1)
                if (end > idx + 1) {
                    pushStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = ClaudeColors.SurfaceElevated,
                            color = ClaudeColors.AccentText,
                            fontSize = 13.5.sp
                        )
                    )
                    append(" ${text.substring(idx + 1, end)} ")
                    pop()
                    idx = end + 1
                } else {
                    append('`'); idx++
                }
            }
            text[idx] == '*' && !text.startsWith("**", idx) -> {
                val end = text.indexOf('*', idx + 1)
                if (end > idx + 1 && !text.substring(idx + 1, end).contains('\n')) {
                    pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                    append(text.substring(idx + 1, end))
                    pop()
                    idx = end + 1
                } else {
                    append('*'); idx++
                }
            }
            text[idx] == '[' -> {
                val closeBracket = text.indexOf("](", idx + 1)
                val closeParen = if (closeBracket > 0) text.indexOf(')', closeBracket + 2) else -1
                if (closeBracket > idx + 1 && closeParen > closeBracket + 2) {
                    val label = text.substring(idx + 1, closeBracket)
                    val url = text.substring(closeBracket + 2, closeParen).trim()
                    if (url.startsWith("http://") || url.startsWith("https://")) {
                        withLink(LinkAnnotation.Url(url = url, styles = LINK_STYLES)) {
                            append(label)
                        }
                    } else {
                        pushStyle(SpanStyle(color = ClaudeColors.AccentText, textDecoration = TextDecoration.Underline))
                        append(label)
                        pop()
                    }
                    idx = closeParen + 1
                } else {
                    append('['); idx++
                }
            }
            text.startsWith("https://", idx) || text.startsWith("http://", idx) -> {
                var end = idx
                while (end < text.length && !text[end].isWhitespace() && text[end] !in ")]}>\"'") end++
                while (end > idx && text[end - 1] in ".,;:!?") end--
                val url = text.substring(idx, end)
                withLink(LinkAnnotation.Url(url = url, styles = LINK_STYLES)) {
                    append(url)
                }
                idx = end
            }
            else -> {
                append(text[idx])
                idx++
            }
        }
    }
}

internal fun highlightCode(code: String): AnnotatedString = buildAnnotatedString {
    val lines = code.split("\n")
    lines.forEachIndexed { lineIdx, line ->
        if (lineIdx > 0) append('\n')
        val trimmed = line.trimStart()
        if (trimmed.startsWith("//") || trimmed.startsWith("#")) {
            pushStyle(SpanStyle(color = Color(0xFF7F8578), fontStyle = FontStyle.Italic))
            append(line)
            pop()
        } else {
            var pos = 0
            while (pos < line.length) {
                val ch = line[pos]
                if (ch == '"' || ch == '\'') {
                    val end = findQuoteEnd(line, pos, ch)
                    pushStyle(SpanStyle(color = Color(0xFF98C379)))
                    append(line.substring(pos, end))
                    pop()
                    pos = end
                } else if (ch.isLetter() || ch == '_') {
                    var end = pos + 1
                    while (end < line.length && (line[end].isLetterOrDigit() || line[end] == '_')) end++
                    val word = line.substring(pos, end)
                    if (word in CODE_KEYWORDS) {
                        pushStyle(SpanStyle(color = Color(0xFFE08D6F), fontWeight = FontWeight.Medium))
                        append(word)
                        pop()
                    } else {
                        pushStyle(SpanStyle(color = ClaudeColors.TextPrimary))
                        append(word)
                        pop()
                    }
                    pos = end
                } else if (ch.isDigit()) {
                    var end = pos + 1
                    while (end < line.length && (line[end].isDigit() || line[end] == '.')) end++
                    pushStyle(SpanStyle(color = Color(0xFFD19A66)))
                    append(line.substring(pos, end))
                    pop()
                    pos = end
                } else {
                    pushStyle(SpanStyle(color = ClaudeColors.TextSecondary))
                    append(ch)
                    pop()
                    pos++
                }
            }
        }
    }
}

private fun findQuoteEnd(line: String, start: Int, quote: Char): Int {
    var i = start + 1
    while (i < line.length) {
        if (line[i] == '\\' && i + 1 < line.length) {
            i += 2
            continue
        }
        if (line[i] == quote) return i + 1
        i++
    }
    return line.length
}

private val HEADING_REGEX = Regex("^(#{1,4})\\s+(.+)$")
private val NUMBERED_REGEX = Regex("^(\\d+)\\.\\s+(.+)$")
private val TABLE_SEP_REGEX = Regex("^\\|?(\\s*:?-+:?\\s*\\|)+\\s*:?-+:?\\s*\\|?$")
private val CODE_KEYWORDS = setOf(
    "fun", "val", "var", "class", "object", "interface", "return", "if", "else", "when", "for",
    "while", "import", "package", "private", "public", "suspend", "override", "data", "sealed",
    "def", "async", "await", "from", "try", "except", "finally", "const", "let", "function",
    "export", "default", "true", "false", "null", "None", "SELECT", "FROM", "WHERE"
)
