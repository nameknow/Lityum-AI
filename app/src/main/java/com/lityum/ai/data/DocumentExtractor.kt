package com.lityum.ai.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.zip.InflaterInputStream

data class ExtractedDocument(
    val savedPath: String,
    val mimeType: String,
    val displayName: String,
    val extractedText: String?,
    val fallbackPreviewImagePath: String? = null
)

object DocumentExtractor {
    const val MAX_FILE_BYTES = 15L * 1024L * 1024L
    const val MAX_EXTRACTED_CHARS = 18_000
    private const val MIN_PDF_TEXT_CHARS = 80
    private const val MAX_STREAM_INFLATE_BYTES = 2 * 1024 * 1024
    private const val MAX_TOTAL_INFLATE_BYTES = 8 * 1024 * 1024
    private const val MAX_PREVIEW_WIDTH = 1280

    private val textExtensions = setOf(
        "txt", "md", "markdown", "json", "csv", "tsv", "xml", "html", "htm",
        "yaml", "yml", "kt", "kts", "java", "py", "js", "jsx", "ts", "tsx",
        "c", "cpp", "h", "hpp", "rs", "go", "rb", "php", "sql", "sh", "bash",
        "gradle", "properties", "toml", "ini", "cfg", "conf", "log", "env"
    )

    private val extToMime = mapOf(
        "pdf" to "application/pdf",
        "txt" to "text/plain",
        "md" to "text/markdown",
        "markdown" to "text/markdown",
        "json" to "application/json",
        "csv" to "text/csv",
        "xml" to "application/xml",
        "html" to "text/html",
        "htm" to "text/html",
        "yaml" to "application/x-yaml",
        "yml" to "application/x-yaml",
        "kt" to "text/x-kotlin",
        "kts" to "text/x-kotlin",
        "java" to "text/x-java-source",
        "py" to "text/x-python",
        "js" to "text/javascript",
        "ts" to "text/typescript"
    )

    fun extract(context: Context, uri: Uri): ExtractedDocument? {
        val displayName = resolveDisplayName(context, uri)
        val ext = displayName.substringAfterLast('.', "").lowercase(Locale.US)
        val resolvedMime = context.contentResolver.getType(uri)
            ?.takeIf { it.isNotBlank() && it != "application/octet-stream" }
            ?: extToMime[ext]
            ?: if (ext in textExtensions) "text/plain" else "application/octet-stream"

        val docsDir = File(context.filesDir, "documents").apply { mkdirs() }
        val safeExt = ext.filter { it.isLetterOrDigit() }.take(10).ifBlank { "bin" }
        val target = File(docsDir, "doc_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.$safeExt")

        if (!copyWithSizeGuard(context, uri, target)) {
            target.delete()
            return null
        }

        val isPdf = resolvedMime.equals("application/pdf", true) || ext == "pdf"
        if (isPdf) {
            val rawText = runCatching { extractPdfText(target.readBytes()) }.getOrNull().orEmpty().trim()
            if (rawText.length >= MIN_PDF_TEXT_CHARS) {
                return ExtractedDocument(
                    savedPath = target.absolutePath,
                    mimeType = "application/pdf",
                    displayName = displayName,
                    extractedText = truncateWithNote(rawText)
                )
            }
            val previewPath = renderPdfFirstPage(target, docsDir)
            val fallbackNote = if (previewPath != null) {
                "[Not: Bu PDF taranmış veya metin katmanı zayıf görünüyor; ilk sayfa görsel olarak eklendi.]"
            } else {
                "[Not: Bu PDF içinden okunabilir metin çıkarılamadı (taranmış veya şifreli olabilir).]"
            }
            val combined = if (rawText.isNotEmpty()) "$rawText\n\n$fallbackNote" else fallbackNote
            return ExtractedDocument(
                savedPath = target.absolutePath,
                mimeType = "application/pdf",
                displayName = displayName,
                extractedText = truncateWithNote(combined),
                fallbackPreviewImagePath = previewPath
            )
        }

        val isText = resolvedMime.startsWith("text/", true) ||
            resolvedMime in setOf("application/json", "application/xml", "application/x-yaml", "application/javascript") ||
            ext in textExtensions

        val text = if (isText) runCatching { readUtf8Limited(target, MAX_EXTRACTED_CHARS) }.getOrNull() else null
        return ExtractedDocument(target.absolutePath, resolvedMime, displayName, text)
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) c.getString(idx)?.takeIf { it.isNotBlank() }?.let { return it }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "belge"
    }

    private fun copyWithSizeGuard(context: Context, uri: Uri, target: File): Boolean = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { output ->
                val buf = ByteArray(16 * 1024)
                var total = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > MAX_FILE_BYTES) return@runCatching false
                    output.write(buf, 0, n)
                }
                total > 0L
            }
        } ?: false
    }.getOrDefault(false)

    private fun readUtf8Limited(file: File, maxChars: Int): String =
        file.bufferedReader(Charsets.UTF_8).use { reader ->
            val buf = CharArray(4096)
            val sb = StringBuilder()
            var truncated = false
            while (sb.length <= maxChars) {
                val n = reader.read(buf)
                if (n <= 0) break
                val remaining = (maxChars + 1) - sb.length
                if (n >= remaining) {
                    sb.append(buf, 0, remaining)
                    truncated = true
                    break
                }
                sb.append(buf, 0, n)
            }
            if (truncated || sb.length > maxChars) {
                sb.substring(0, maxChars) + "\n\n[Not: Dosya $maxChars karakterde kesildi.]"
            } else {
                sb.toString()
            }
        }

    private fun truncateWithNote(text: String): String =
        if (text.length > MAX_EXTRACTED_CHARS) {
            text.take(MAX_EXTRACTED_CHARS) + "\n\n[Not: Belge metni $MAX_EXTRACTED_CHARS karakterde kesildi.]"
        } else {
            text
        }

    private fun extractPdfText(pdfBytes: ByteArray): String {
        val raw = String(pdfBytes, Charsets.ISO_8859_1)
        val out = StringBuilder()
        var pos = 0
        var totalInflated = 0

        while (pos < raw.length && out.length < MAX_EXTRACTED_CHARS + 512) {
            val streamIdx = raw.indexOf("stream", pos)
            if (streamIdx < 0) break
            val headerStart = (streamIdx - 320).coerceAtLeast(0)
            val dict = raw.substring(headerStart, streamIdx)
            val dataStart = when {
                raw.startsWith("\r\n", streamIdx + 6) -> streamIdx + 8
                raw.startsWith("\n", streamIdx + 6) || raw.startsWith("\r", streamIdx + 6) -> streamIdx + 7
                else -> { pos = streamIdx + 6; continue }
            }
            val endIdx = raw.indexOf("endstream", dataStart)
            if (endIdx < 0) break
            val trimmedEnd = if (endIdx > dataStart && raw[endIdx - 1] == '\n') {
                if (endIdx - 1 > dataStart && raw[endIdx - 2] == '\r') endIdx - 2 else endIdx - 1
            } else {
                endIdx
            }
            pos = endIdx + 9

            val isFlate = dict.contains("/FlateDecode") || dict.contains("/Fl ") || dict.contains("/Fl\n")
            val chunkBytes = pdfBytes.copyOfRange(dataStart, trimmedEnd.coerceAtLeast(dataStart))
            val decoded = if (isFlate) {
                if (totalInflated >= MAX_TOTAL_INFLATE_BYTES) continue
                inflateSafe(chunkBytes, MAX_STREAM_INFLATE_BYTES)?.also { totalInflated += it.size }
            } else {
                chunkBytes
            } ?: continue

            val content = String(decoded, Charsets.ISO_8859_1)
            if (content.contains("BT") && content.contains("ET")) {
                appendPdfOperators(content, out)
            }
        }
        return out.toString().replace(Regex("[ \\t]+"), " ").replace(Regex("\n{3,}"), "\n\n").trim()
    }

    private fun inflateSafe(data: ByteArray, maxBytes: Int): ByteArray? = runCatching {
        InflaterInputStream(ByteArrayInputStream(data)).use { zis ->
            val baos = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            while (true) {
                val n = zis.read(buf)
                if (n <= 0) break
                if (baos.size() + n > maxBytes) return@runCatching null
                baos.write(buf, 0, n)
            }
            baos.toByteArray()
        }
    }.getOrNull()

    private fun appendPdfOperators(stream: String, out: StringBuilder) {
        var i = 0
        while (i < stream.length && out.length < MAX_EXTRACTED_CHARS + 512) {
            val bt = stream.indexOf("BT", i)
            if (bt < 0) return
            val et = stream.indexOf("ET", bt + 2)
            val blockEnd = if (et >= 0) et else stream.length
            parseTextBlock(stream.substring(bt + 2, blockEnd), out)
            if (out.isNotEmpty() && out.last() != '\n') out.append('\n')
            i = if (et >= 0) et + 2 else stream.length
        }
    }

    private fun parseTextBlock(block: String, out: StringBuilder) {
        var i = 0
        while (i < block.length) {
            when (block[i]) {
                '(' -> {
                    val (str, next) = readLiteralString(block, i)
                    if (str.isNotEmpty()) out.append(str)
                    i = next
                }
                '<' -> {
                    if (i + 1 < block.length && block[i + 1] != '<') {
                        val end = block.indexOf('>', i + 1)
                        if (end > i) {
                            out.append(decodeHexString(block.substring(i + 1, end)))
                            i = end + 1
                            continue
                        }
                    }
                    i++
                }
                'T' -> {
                    if (i + 1 < block.length && block[i + 1] in charArrayOf('d', 'D', '*', 'm')) {
                        if (out.isNotEmpty() && out.last() != '\n' && out.last() != ' ') out.append('\n')
                        i += 2
                    } else i++
                }
                '-' -> {
                    val start = i
                    i++
                    while (i < block.length && (block[i].isDigit() || block[i] == '.')) i++
                    val num = block.substring(start, i).toDoubleOrNull()
                    if (num != null && num <= -120.0 && out.isNotEmpty() && out.last() != ' ' && out.last() != '\n') {
                        out.append(' ')
                    }
                }
                else -> i++
            }
        }
    }

    private fun readLiteralString(s: String, start: Int): Pair<String, Int> {
        val sb = StringBuilder()
        var i = start + 1
        var depth = 1
        while (i < s.length && depth > 0) {
            val ch = s[i]
            if (ch == '\\' && i + 1 < s.length) {
                when (val esc = s[i + 1]) {
                    'n' -> { sb.append('\n'); i += 2 }
                    'r' -> { sb.append('\r'); i += 2 }
                    't' -> { sb.append('\t'); i += 2 }
                    '(', ')', '\\' -> { sb.append(esc); i += 2 }
                    '\r', '\n' -> i += if (esc == '\r' && i + 2 < s.length && s[i + 2] == '\n') 3 else 2
                    in '0'..'7' -> {
                        var oct = ""
                        var k = i + 1
                        while (k < s.length && k < i + 4 && s[k] in '0'..'7') { oct += s[k]; k++ }
                        sb.append(oct.toInt(8).toChar())
                        i = k
                    }
                    else -> { sb.append(esc); i += 2 }
                }
            } else if (ch == '(') {
                depth++; sb.append(ch); i++
            } else if (ch == ')') {
                depth--; if (depth > 0) sb.append(ch); i++
            } else {
                sb.append(ch); i++
            }
        }
        return sb.toString() to i
    }

    private fun decodeHexString(hexRaw: String): String {
        val clean = hexRaw.filter { !it.isWhitespace() }.let { if (it.length % 2 == 1) "${it}0" else it }
        if (clean.isEmpty()) return ""
        val bytes = ByteArray(clean.length / 2) { idx ->
            clean.substring(idx * 2, idx * 2 + 2).toIntOrNull(16)?.toByte() ?: 0
        }
        return if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        } else {
            String(bytes, Charsets.ISO_8859_1)
        }
    }

    private fun renderPdfFirstPage(pdfFile: File, outDir: File): String? = runCatching {
        ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            val renderer = PdfRenderer(pfd)
            try {
                if (renderer.pageCount <= 0) return@runCatching null
                val page = renderer.openPage(0)
                try {
                    val scale = (MAX_PREVIEW_WIDTH.toFloat() / page.width.coerceAtLeast(1)).coerceAtMost(2f)
                    val w = (page.width * scale).toInt().coerceAtLeast(1)
                    val h = (page.height * scale).toInt().coerceAtLeast(1)
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.RENDER_MODE_FOR_DISPLAY)
                    val outFile = File(outDir, "${pdfFile.nameWithoutExtension}_p1.jpg")
                    outFile.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
                    bmp.recycle()
                    outFile.absolutePath.takeIf { outFile.exists() && outFile.length() > 0L }
                } finally { page.close() }
            } finally { renderer.close() }
        }
    }.getOrNull()
}
