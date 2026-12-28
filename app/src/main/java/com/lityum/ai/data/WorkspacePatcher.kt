package com.lityum.ai.data

object WorkspacePatcher {
    private val SEARCH_MARKER = "<<<<<<< SEARCH"
    private val SEP_MARKER = "======="
    private val REPLACE_MARKER = ">>>>>>> REPLACE"
    private val HUNK_HEADER = Regex("""^@@\s+-(\d+)(?:,(\d+))?\s+\+(\d+)(?:,(\d+))?\s+@@.*$""")

    fun applyPatch(original: String, patch: String, fileLabel: String = "file"): PatchResult {
        val normOrig = original.replace("\r\n", "\n")
        val normPatch = patch.replace("\r\n", "\n")
        if (normPatch.isBlank()) {
            return PatchResult(ok = false, error = "Patch içeriği boş.")
        }
        val result = when {
            normPatch.contains(SEARCH_MARKER) -> applySearchReplace(normOrig, normPatch)
            normPatch.lineSequence().any { HUNK_HEADER.matches(it.trim()) } -> applyUnifiedDiff(normOrig, normPatch)
            else -> PatchResult(
                ok = false,
                error = "Tanınmayan patch formatı. '<<<<<<< SEARCH ... ======= ... >>>>>>> REPLACE' veya unified diff ('@@ -a,b +c,d @@') kullanın."
            )
        }
        return if (result.ok) {
            result.copy(diffText = generateUnifiedDiff(normOrig, result.updatedContent, fileLabel))
        } else {
            result
        }
    }

    private fun applySearchReplace(original: String, patch: String): PatchResult {
        val blocks = mutableListOf<Pair<String, String>>()
        var cursor = 0
        while (true) {
            val sStart = patch.indexOf(SEARCH_MARKER, cursor)
            if (sStart < 0) break
            val searchBodyStart = patch.indexOf('\n', sStart).let { if (it < 0) sStart + SEARCH_MARKER.length else it + 1 }
            val sepPos = patch.indexOf("\n$SEP_MARKER", searchBodyStart)
            if (sepPos < 0) return PatchResult(ok = false, error = "SEARCH bloğunda '=======' ayracı eksik.")
            val searchText = patch.substring(searchBodyStart, sepPos)
            val repLineEnd = patch.indexOf('\n', sepPos + 1).let { if (it < 0) patch.length else it + 1 }
            val endPos = patch.indexOf(REPLACE_MARKER, repLineEnd)
            if (endPos < 0) return PatchResult(ok = false, error = "REPLACE bloğunda '>>>>>>> REPLACE' sonu eksik.")
            val rawReplace = patch.substring(repLineEnd, endPos)
            val replaceText = rawReplace.removeSuffix("\n")
            blocks.add(searchText to replaceText)
            cursor = endPos + REPLACE_MARKER.length
        }
        if (blocks.isEmpty()) {
            return PatchResult(ok = false, error = "Geçerli SEARCH/REPLACE bloğu bulunamadı.")
        }

        var updated = original
        blocks.forEachIndexed { idx, (search, replace) ->
            val firstIdx = updated.indexOf(search)
            if (firstIdx >= 0) {
                val secondIdx = updated.indexOf(search, firstIdx + 1)
                if (secondIdx >= 0) {
                    return PatchResult(ok = false, error = "Blok #${idx + 1}: SEARCH metni birden fazla yerde eşleşti; daha fazla bağlam ekleyin.")
                }
                updated = updated.substring(0, firstIdx) + replace + updated.substring(firstIdx + search.length)
            } else {
                val trimmedApplied = tryTrimmedLineMatch(updated, search, replace)
                    ?: return PatchResult(ok = false, error = "Blok #${idx + 1}: SEARCH metni dosyada bulunamadı.")
                updated = trimmedApplied
            }
        }
        return PatchResult(ok = true, updatedContent = updated, summary = "${blocks.size} SEARCH/REPLACE bloğu uygulandı.")
    }

    private fun tryTrimmedLineMatch(content: String, search: String, replace: String): String? {
        val contentLines = content.split("\n")
        val searchLines = search.split("\n").map { it.trim() }
        if (searchLines.isEmpty() || searchLines.size > contentLines.size) return null
        val matches = mutableListOf<Int>()
        for (i in 0..contentLines.size - searchLines.size) {
            var ok = true
            for (j in searchLines.indices) {
                if (contentLines[i + j].trim() != searchLines[j]) { ok = false; break }
            }
            if (ok) matches.add(i)
        }
        if (matches.size != 1) return null
        val pos = matches.first()
        val next = contentLines.toMutableList()
        repeat(searchLines.size) { next.removeAt(pos) }
        next.addAll(pos, replace.split("\n"))
        return next.joinToString("\n")
    }

    private fun applyUnifiedDiff(original: String, patch: String): PatchResult {
        val origLines = original.split("\n").toMutableList()
        val patchLines = patch.split("\n")
        var lineOffset = 0
        var hunkCount = 0
        var i = 0

        while (i < patchLines.size) {
            val match = HUNK_HEADER.matchEntire(patchLines[i].trim())
            if (match == null) { i++; continue }
            val startOld = (match.groupValues[1].toIntOrNull() ?: 1).coerceAtLeast(1) - 1
            i++
            val ops = mutableListOf<Pair<Char, String>>()
            while (i < patchLines.size) {
                val pLine = patchLines[i]
                if (HUNK_HEADER.matches(pLine.trim()) || pLine.startsWith("diff ") || pLine.startsWith("--- ") || pLine.startsWith("+++ ")) {
                    break
                }
                if (pLine.startsWith("\\")) { i++; continue }
                val prefix = pLine.firstOrNull()
                if (prefix == ' ' || prefix == '-' || prefix == '+') {
                    ops.add(prefix to pLine.drop(1))
                }
                i++
            }
            val expectedOld = ops.filter { it.first != '+' }.map { it.second }
            val replacement = ops.filter { it.first != '-' }.map { it.second }
            val targetIdx = findHunkPosition(origLines, expectedOld, (startOld + lineOffset).coerceIn(0, origLines.size))
                ?: return PatchResult(ok = false, error = "Hunk #${hunkCount + 1}: beklenen bağlam satırları bulunamadı.")
            repeat(expectedOld.size) { origLines.removeAt(targetIdx) }
            origLines.addAll(targetIdx, replacement)
            lineOffset += replacement.size - expectedOld.size
            hunkCount++
        }
        if (hunkCount == 0) {
            return PatchResult(ok = false, error = "Unified diff hunk bulunamadı.")
        }
        return PatchResult(ok = true, updatedContent = origLines.joinToString("\n"), summary = "$hunkCount unified diff hunk uygulandı.")
    }

    private fun findHunkPosition(lines: List<String>, expected: List<String>, preferred: Int): Int? {
        if (expected.isEmpty()) return preferred
        fun matchesAt(pos: Int): Boolean {
            if (pos < 0 || pos + expected.size > lines.size) return false
            for (k in expected.indices) if (lines[pos + k] != expected[k]) return false
            return true
        }
        if (matchesAt(preferred)) return preferred
        val maxWindow = 25
        for (delta in 1..maxWindow) {
            if (matchesAt(preferred - delta)) return preferred - delta
            if (matchesAt(preferred + delta)) return preferred + delta
        }
        for (pos in 0..lines.size - expected.size) {
            if (matchesAt(pos)) return pos
        }
        return null
    }

    fun generateUnifiedDiff(oldText: String, newText: String, fileLabel: String = "file", contextLines: Int = 2): String {
        val a = oldText.replace("\r\n", "\n").split("\n")
        val b = newText.replace("\r\n", "\n").split("\n")
        if (a == b) return ""
        val ops = buildDiffOps(a, b)
        val changed = ops.mapIndexedNotNull { idx, op -> if (op.first != ' ') idx else null }
        if (changed.isEmpty()) return ""

        val out = StringBuilder()
        out.appendLine("--- a/$fileLabel")
        out.appendLine("+++ b/$fileLabel")
        var idx = 0
        while (idx < changed.size) {
            val start = (changed[idx] - contextLines).coerceAtLeast(0)
            var end = (changed[idx] + contextLines).coerceAtMost(ops.lastIndex)
            while (idx + 1 < changed.size && changed[idx + 1] - contextLines <= end + 1) {
                idx++
                end = (changed[idx] + contextLines).coerceAtMost(ops.lastIndex)
            }
            val oldStart = ops.take(start).count { it.first != '+' } + 1
            val newStart = ops.take(start).count { it.first != '-' } + 1
            val hunk = ops.subList(start, end + 1)
            val oldCount = hunk.count { it.first != '+' }
            val newCount = hunk.count { it.first != '-' }
            out.appendLine("@@ -$oldStart,$oldCount +$newStart,$newCount @@")
            hunk.forEach { (kind, text) -> out.append(kind).appendLine(text) }
            idx++
        }
        return out.toString().trimEnd()
    }

    private fun buildDiffOps(a: List<String>, b: List<String>): List<Pair<Char, String>> {
        // Guard against huge quadratic DP on mobile by trimming common prefix/suffix first
        var p = 0
        while (p < a.size && p < b.size && a[p] == b[p]) p++
        var sA = a.size - 1
        var sB = b.size - 1
        while (sA >= p && sB >= p && a[sA] == b[sB]) { sA--; sB-- }
        val midA = a.subList(p, sA + 1)
        val midB = b.subList(p, sB + 1)

        val out = mutableListOf<Pair<Char, String>>()
        for (k in 0 until p) out.add(' ' to a[k])
        if (midA.size * midB.size <= 160_000) {
            val m = midA.size
            val n = midB.size
            val dp = Array(m + 1) { IntArray(n + 1) }
            for (i in m - 1 downTo 0) {
                for (j in n - 1 downTo 0) {
                    dp[i][j] = if (midA[i] == midB[j]) dp[i + 1][j + 1] + 1 else maxOf(dp[i + 1][j], dp[i][j + 1])
                }
            }
            var i = 0
            var j = 0
            while (i < m && j < n) {
                when {
                    midA[i] == midB[j] -> { out.add(' ' to midA[i]); i++; j++ }
                    dp[i + 1][j] >= dp[i][j + 1] -> { out.add('-' to midA[i]); i++ }
                    else -> { out.add('+' to midB[j]); j++ }
                }
            }
            while (i < m) out.add('-' to midA[i++])
            while (j < n) out.add('+' to midB[j++])
        } else {
            midA.forEach { out.add('-' to it) }
            midB.forEach { out.add('+' to it) }
        }
        for (k in sA + 1 until a.size) out.add(' ' to a[k])
        return out
    }
}
