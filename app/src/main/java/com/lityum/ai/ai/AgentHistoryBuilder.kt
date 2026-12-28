package com.lityum.ai.ai

import com.lityum.ai.data.ChatAttachment
import com.lityum.ai.data.ChatMessage
import com.lityum.ai.data.DocFtsChunker
import com.lityum.ai.data.DocIndexStore
import com.lityum.ai.data.MessageRole
import com.lityum.ai.tools.LityumTool

internal object AgentHistoryBuilder {
    const val ACTIVE_IMAGE_TURNS = 2
    private const val PINNED_DOC_INLINE_CHARS = 2_800

    fun convertHistory(
        history: List<ChatMessage>,
        anchorSummary: String? = null,
        compactedUpToMessageId: String? = null,
        docIndexStore: DocIndexStore? = null,
        imageEncoder: (String, String) -> LlmImage? = { path, mime ->
            PromptCacheBuilder.encodeImageForLlm(path, mime)
        }
    ): List<LlmMessage> {
        val valid = history.filterNot { it.isError }
        val startIdx = if (!compactedUpToMessageId.isNullOrBlank()) {
            val found = valid.indexOfFirst { it.id == compactedUpToMessageId }
            if (found >= 0) found + 1 else 0
        } else {
            0
        }
        val slice = if (startIdx < valid.size) valid.subList(startIdx, valid.size) else emptyList()
        val userIndices = slice.mapIndexedNotNull { idx, m -> if (m.role == MessageRole.USER) idx else null }
        val activeImageUserIndices = userIndices.takeLast(ACTIVE_IMAGE_TURNS).toSet()

        val result = mutableListOf<LlmMessage>()
        if (!anchorSummary.isNullOrBlank()) {
            result.add(
                LlmMessage(
                    role = LlmRole.USER,
                    text = "${ContextCompactor.ANCHOR_HEADER}\n$anchorSummary"
                )
            )
        }

        slice.forEachIndexed { idx, msg ->
            when (msg.role) {
                MessageRole.USER -> {
                    val allowUnpinnedImages = idx in activeImageUserIndices
                    val encodedImages = mutableListOf<LlmImage>()
                    val mediaNotes = mutableListOf<String>()

                    for (att in msg.attachments.filter { it.isImage }) {
                        if (allowUnpinnedImages || att.isPinned) {
                            val img = imageEncoder(att.localPath, att.mimeType)
                            if (img != null) {
                                encodedImages.add(img)
                            } else {
                                mediaNotes.add("[Görsel yüklenemedi: ${labelFor(att)}]")
                            }
                        } else {
                            mediaNotes.add("[Görsel bağlamdan çıkarıldı (token tasarrufu): ${labelFor(att)}]")
                        }
                    }

                    val docBlocks = msg.attachments
                        .filter { !it.isImage && (!it.extractedText.isNullOrBlank() || !it.indexedDocId.isNullOrBlank()) }
                        .joinToString("\n\n") { att -> formatDocumentBlock(att, docIndexStore) }

                    val parts = buildList {
                        if (docBlocks.isNotEmpty()) add(docBlocks)
                        if (mediaNotes.isNotEmpty()) add(mediaNotes.joinToString("\n"))
                        if (msg.text.isNotBlank()) add(msg.text)
                    }
                    result.add(
                        LlmMessage(
                            role = LlmRole.USER,
                            text = parts.joinToString("\n\n"),
                            images = encodedImages
                        )
                    )
                }
                MessageRole.ASSISTANT -> {
                    if (msg.text.isNotBlank() || msg.attachments.isNotEmpty()) {
                        result.add(LlmMessage(role = LlmRole.ASSISTANT, text = msg.text))
                    }
                }
                MessageRole.TOOL -> Unit
            }
        }
        return result
    }

    private fun formatDocumentBlock(att: ChatAttachment, docIndexStore: DocIndexStore?): String {
        val label = labelFor(att)
        val rawText = att.extractedText.orEmpty()
        val existingId = att.indexedDocId

        if (!existingId.isNullOrBlank() && docIndexStore != null) {
            val rec = docIndexStore.getDocument(existingId)
                ?: if (rawText.isNotBlank()) docIndexStore.indexDocument(label, att.mimeType, rawText, existingId) else null
            if (rec != null) {
                return if (att.isPinned && rawText.isNotBlank()) {
                    "[Sabitlenen Belge: $label | doc_id=${rec.docId}]\n${rawText.take(PINNED_DOC_INLINE_CHARS)}\n...\n${DocFtsChunker.buildCompactStub(rec)}"
                } else {
                    DocFtsChunker.buildCompactStub(rec)
                }
            }
        }

        if (DocFtsChunker.shouldIndex(rawText)) {
            if (docIndexStore != null) {
                val rec = docIndexStore.indexDocument(label, att.mimeType, rawText, existingId)
                return if (att.isPinned) {
                    "[Sabitlenen Belge: $label | doc_id=${rec.docId}]\n${rawText.take(PINNED_DOC_INLINE_CHARS)}\n...\n${DocFtsChunker.buildCompactStub(rec)}"
                } else {
                    DocFtsChunker.buildCompactStub(rec)
                }
            }
            val preview = DocFtsChunker.buildPreview(rawText)
            return "[Büyük Belge: $label | ${rawText.length} karakter]\nÖnizleme: $preview\n(Tam metin token tasarrufu için bağlama eklenmedi.)"
        }

        if (!existingId.isNullOrBlank()) {
            return "[İndekslenmiş Belge: $label | doc_id=$existingId]\nNot: doc_search(doc_id=\"$existingId\") ile sorgula."
        }
        return "[Ekli Belge: $label]\n$rawText"
    }

    private fun labelFor(att: ChatAttachment): String =
        att.displayName?.ifBlank { null }
            ?: att.localPath.substringAfterLast('/').ifBlank { if (att.isImage) "Görsel" else "Belge" }

    fun resolveToolGuide(argsJson: String, tools: Map<String, LityumTool>): String {
        val toolName = JsonSafe.parseObjectOrNull(argsJson)?.str("tool_name")?.trim().orEmpty()
        val tool = tools[toolName]
            ?: return "Bilinmeyen araç: '$toolName'. Mevcut araçlar: ${tools.keys.joinToString(", ")}"
        return tool.detailedGuide
    }

    fun toolLabel(name: String): String = when (name) {
        "web_search" -> "Web'de aranıyor..."
        "research_batch" -> "Paralel araştırma yürütülüyor..."
        "doc_search" -> "Belge indeksi taranıyor..."
        "workspace_tool" -> "Çalışma alanı işleniyor..."
        "task_update" -> "Görev planı güncelleniyor..."
        "generate_image" -> "Görsel oluşturuluyor..."
        "manage_skills" -> "Beceriler güncelleniyor..."
        "memory_tool" -> "Hafıza taranıyor..."
        "mcp_tool" -> "MCP aracı çalıştırılıyor..."
        "module_tool" -> "Modül motoru çalıştırılıyor..."
        else -> "$name çalıştırılıyor..."
    }

    fun mimeForPath(path: String): String = when {
        path.endsWith(".jpg", true) || path.endsWith(".jpeg", true) -> "image/jpeg"
        path.endsWith(".webp", true) -> "image/webp"
        else -> "image/png"
    }
}
