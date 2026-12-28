package com.lityum.ai.components

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.unit.sp

internal sealed interface MathToken {
    data class Plain(val latex: String) : MathToken
    data class Fraction(val numerator: String, val denominator: String) : MathToken
}

internal fun findInlineMathEnd(text: String, start: Int): Int {
    if (start >= text.length || text[start] != '$') return -1
    if (start + 1 < text.length && (text[start + 1] == '$' || text[start + 1].isWhitespace())) return -1

    var i = start + 1
    while (i < text.length) {
        val ch = text[i]
        if (ch == '\n' && i + 1 < text.length && text[i + 1] == '\n') return -1
        if (ch == '\\' && i + 1 < text.length) {
            i += 2
            continue
        }
        if (ch == '$') {
            if (i == start + 1 || text[i - 1].isWhitespace()) return -1
            val inner = text.substring(start + 1, i)
            if (isLikelyCurrencySpan(inner, text, i)) return -1
            return i
        }
        i++
    }
    return -1
}

private fun isLikelyCurrencySpan(inner: String, full: String, closeIdx: Int): Boolean {
    if (inner.all { it.isDigit() || it == '.' || it == ',' }) {
        val nextChar = full.getOrNull(closeIdx + 1)
        if (nextChar != null && nextChar.isLetter()) return true
    }
    val hasMathSignal = inner.any { it in "\\^_=<>+-*/()[]{}" } || inner.length <= 24
    return !hasMathSignal
}

internal fun splitMathBlockLines(rawLatex: String): List<String> =
    rawLatex.trim()
        .replace("\\begin{aligned}", "").replace("\\end{aligned}", "")
        .replace("\\begin{align*}", "").replace("\\end{align*}", "")
        .replace("\\begin{align}", "").replace("\\end{align}", "")
        .replace("&=", " = ").replace("&", " ")
        .split("\\\\")
        .map { it.trim() }
        .filter { it.isNotEmpty() }

internal fun splitMathTokensForBlock(line: String): List<MathToken> {
    val tokens = mutableListOf<MathToken>()
    val buf = StringBuilder()
    var i = 0
    while (i < line.length) {
        if (line.startsWith("\\frac", i) || line.startsWith("\\dfrac", i) || line.startsWith("\\tfrac", i)) {
            val cmdLen = if (line.startsWith("\\frac", i)) 5 else 6
            val (num, afterNum) = readBraceGroup(line, i + cmdLen)
            val (den, afterDen) = if (num != null) readBraceGroup(line, afterNum) else (null to afterNum)
            if (num != null && den != null) {
                if (buf.isNotEmpty()) {
                    tokens.add(MathToken.Plain(buf.toString()))
                    buf.clear()
                }
                tokens.add(MathToken.Fraction(num, den))
                i = afterDen
                continue
            }
        }
        buf.append(line[i])
        i++
    }
    if (buf.isNotEmpty()) tokens.add(MathToken.Plain(buf.toString()))
    return tokens
}

internal fun formatInlineLatex(rawLatex: String): AnnotatedString = buildAnnotatedString {
    val normalized = rawLatex.replace('\n', ' ').trim()
    pushStyle(SpanStyle(fontFamily = FontFamily.Serif, color = ClaudeColors.TextPrimary))
    appendLatexInto(this, normalized, bold = false)
    pop()
}

private fun appendLatexInto(builder: AnnotatedString.Builder, src: String, bold: Boolean) {
    var i = 0
    while (i < src.length) {
        val ch = src[i]
        when {
            ch == '\\' -> {
                val (cmd, nextIdx) = readCommand(src, i)
                i = handleCommand(builder, src, cmd, nextIdx, bold)
            }
            ch == '^' || ch == '_' -> {
                val (arg, nextIdx) = readScriptArg(src, i + 1)
                val shift = if (ch == '^') BaselineShift.Superscript else BaselineShift.Subscript
                builder.pushStyle(SpanStyle(baselineShift = shift, fontSize = 11.5.sp))
                appendLatexInto(builder, arg, bold)
                builder.pop()
                i = nextIdx
            }
            ch == '{' || ch == '}' -> i++
            ch.isLetter() -> {
                var end = i + 1
                while (end < src.length && src[end].isLetter()) end++
                val word = src.substring(i, end)
                val style = when {
                    bold -> SpanStyle(fontWeight = FontWeight.Bold)
                    word.length == 1 -> SpanStyle(fontStyle = FontStyle.Italic)
                    else -> SpanStyle(fontStyle = FontStyle.Normal)
                }
                builder.pushStyle(style)
                builder.append(word)
                builder.pop()
                i = end
            }
            else -> {
                if (bold) {
                    builder.pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                    builder.append(ch)
                    builder.pop()
                } else {
                    builder.append(ch)
                }
                i++
            }
        }
    }
}

private fun handleCommand(
    builder: AnnotatedString.Builder,
    src: String,
    cmd: String,
    afterCmd: Int,
    bold: Boolean
): Int = when (cmd) {
    "frac", "dfrac", "tfrac" -> {
        val (num, afterNum) = readBraceGroup(src, afterCmd)
        val (den, afterDen) = if (num != null) readBraceGroup(src, afterNum) else (null to afterNum)
        if (num != null && den != null) {
            val wrapNum = needsParens(num)
            val wrapDen = needsParens(den)
            if (wrapNum) builder.append('(')
            appendLatexInto(builder, num, bold)
            if (wrapNum) builder.append(')')
            builder.append(" / ")
            if (wrapDen) builder.append('(')
            appendLatexInto(builder, den, bold)
            if (wrapDen) builder.append(')')
            afterDen
        } else afterCmd
    }
    "sqrt" -> {
        var idx = skipSpaces(src, afterCmd)
        var rootIndex: String? = null
        if (idx < src.length && src[idx] == '[') {
            val close = src.indexOf(']', idx + 1)
            if (close > idx) {
                rootIndex = src.substring(idx + 1, close)
                idx = close + 1
            }
        }
        val (radicand, afterRad) = readBraceGroup(src, idx)
        if (!rootIndex.isNullOrBlank()) {
            builder.pushStyle(SpanStyle(baselineShift = BaselineShift.Superscript, fontSize = 10.sp))
            builder.append(rootIndex)
            builder.pop()
        }
        builder.append('√')
        if (radicand != null) {
            val clean = radicand.trim()
            val wrap = clean.length > 1 && !(clean.startsWith("\\") && !clean.contains(' '))
            if (wrap) builder.append('(')
            appendLatexInto(builder, clean, bold)
            if (wrap) builder.append(')')
            afterRad
        } else idx
    }
    "mathbf", "textbf", "boldsymbol", "bm" -> {
        val (arg, next) = readBraceGroup(src, afterCmd)
        if (arg != null) {
            builder.pushStyle(SpanStyle(fontWeight = FontWeight.Bold, color = ClaudeColors.AccentText))
            appendLatexInto(builder, arg, bold = true)
            builder.pop()
            next
        } else afterCmd
    }
    "text", "mathrm", "operatorname", "rm" -> {
        val (arg, next) = readBraceGroup(src, afterCmd)
        if (arg != null) {
            builder.pushStyle(SpanStyle(fontStyle = FontStyle.Normal))
            builder.append(arg)
            builder.pop()
            next
        } else afterCmd
    }
    "mathbb" -> {
        val (arg, next) = readBraceGroup(src, afterCmd)
        if (arg != null) {
            builder.append(BLACKBOARD_MAP[arg.trim()] ?: arg)
            next
        } else afterCmd
    }
    "left", "right", "big", "Big", "bigg", "Bigg" -> afterCmd
    ",", ";", ":", "!", "quad", "qquad" -> { builder.append(' '); afterCmd }
    "\\" -> { builder.append('\n'); afterCmd }
    "{", "}", "%", "$", "&", "#", "_" -> { builder.append(cmd); afterCmd }
    else -> {
        val mapped = SYMBOL_MAP[cmd]
        when {
            mapped != null -> builder.append(mapped)
            cmd in MATH_FUNCTIONS -> {
                builder.pushStyle(SpanStyle(fontStyle = FontStyle.Normal))
                builder.append(cmd)
                builder.pop()
            }
            cmd.isNotEmpty() -> builder.append(cmd)
        }
        afterCmd
    }
}

private fun needsParens(expr: String): Boolean {
    val t = expr.trim()
    return t.contains(' ') || t.contains('+') || t.contains('-') || t.contains("\\pm") || t.contains("\\mp")
}

private fun readCommand(src: String, slashIdx: Int): Pair<String, Int> {
    if (slashIdx + 1 >= src.length) return "" to src.length
    val next = src[slashIdx + 1]
    if (!next.isLetter()) return next.toString() to (slashIdx + 2)
    var end = slashIdx + 2
    while (end < src.length && src[end].isLetter()) end++
    return src.substring(slashIdx + 1, end) to end
}

private fun readBraceGroup(src: String, start: Int): Pair<String?, Int> {
    val idx = skipSpaces(src, start)
    if (idx >= src.length || src[idx] != '{') return null to idx
    var depth = 0
    var i = idx
    while (i < src.length) {
        if (src[i] == '\\' && i + 1 < src.length) { i += 2; continue }
        if (src[i] == '{') depth++
        else if (src[i] == '}') {
            depth--
            if (depth == 0) return src.substring(idx + 1, i) to (i + 1)
        }
        i++
    }
    return src.substring(idx + 1) to src.length
}

private fun readScriptArg(src: String, start: Int): Pair<String, Int> {
    val idx = skipSpaces(src, start)
    if (idx >= src.length) return "" to idx
    if (src[idx] == '{') {
        val (group, next) = readBraceGroup(src, idx)
        return (group ?: "") to next
    }
    if (src[idx] == '\\') {
        val (cmd, next) = readCommand(src, idx)
        return "\\$cmd" to next
    }
    return src[idx].toString() to (idx + 1)
}

private fun skipSpaces(src: String, start: Int): Int {
    var i = start
    while (i < src.length && src[i] == ' ') i++
    return i
}

private val BLACKBOARD_MAP = mapOf("R" to "ℝ", "N" to "ℕ", "Z" to "ℤ", "Q" to "ℚ", "C" to "ℂ")

private val MATH_FUNCTIONS = setOf(
    "sin", "cos", "tan", "cot", "sec", "csc", "arcsin", "arccos", "arctan",
    "sinh", "cosh", "tanh", "log", "ln", "exp", "lim", "min", "max", "det", "mod"
)

private val SYMBOL_MAP = mapOf(
    "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ", "epsilon" to "ε", "varepsilon" to "ε",
    "zeta" to "ζ", "eta" to "η", "theta" to "θ", "iota" to "ι", "kappa" to "κ", "lambda" to "λ",
    "mu" to "μ", "nu" to "ν", "xi" to "ξ", "pi" to "π", "rho" to "ρ", "sigma" to "σ", "tau" to "τ",
    "upsilon" to "υ", "phi" to "φ", "varphi" to "φ", "chi" to "χ", "psi" to "ψ", "omega" to "ω",
    "Gamma" to "Γ", "Delta" to "Δ", "Theta" to "Θ", "Lambda" to "Λ", "Xi" to "Ξ",
    "Pi" to "Π", "Sigma" to "Σ", "Phi" to "Φ", "Psi" to "Ψ", "Omega" to "Ω",
    "pm" to "±", "mp" to "∓", "cdot" to "·", "times" to "×", "div" to "÷", "ast" to "∗",
    "le" to "≤", "leq" to "≤", "ge" to "≥", "geq" to "≥", "ne" to "≠", "neq" to "≠",
    "approx" to "≈", "equiv" to "≡", "sim" to "∼", "propto" to "∝",
    "to" to "→", "rightarrow" to "→", "leftarrow" to "←", "leftrightarrow" to "↔",
    "Rightarrow" to "⇒", "Leftarrow" to "⇐", "iff" to "⇔", "Leftrightarrow" to "⇔",
    "in" to "∈", "notin" to "∉", "subset" to "⊂", "subseteq" to "⊆", "supset" to "⊃", "supseteq" to "⊇",
    "cup" to "∪", "cap" to "∩", "emptyset" to "∅", "varnothing" to "∅",
    "infty" to "∞", "partial" to "∂", "nabla" to "∇", "forall" to "∀", "exists" to "∃",
    "therefore" to "∴", "because" to "∵", "angle" to "∠", "circ" to "°", "degree" to "°",
    "perp" to "⊥", "parallel" to "∥", "int" to "∫", "iint" to "∬", "oint" to "∮",
    "sum" to "∑", "prod" to "∏", "ldots" to "…", "cdots" to "⋯", "dots" to "…"
)
