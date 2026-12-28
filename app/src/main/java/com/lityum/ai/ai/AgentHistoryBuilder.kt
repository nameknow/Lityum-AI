package com.lityum.ai.ai

import com.lityum.ai.data.ChatMessage
import com.lityum.ai.data.MessageRole
import com.lityum.ai.tools.LityumTool

internal object AgentHistoryBuilder {
    fun convertHistory(history: List<ChatMessage>): List<LlmMessage> =
        history.filterNot { it.isError }.mapNotNull { msg ->
            when (msg.role) {
                MessageRole.USER -> {
                    val encodedImages = msg.attachments
                        .filter { it.isImage }
                        .mapNotNull { att -> PromptCacheBuilder.encodeImageForLlm(att.localPath, att.mimeType) }
                    val docBlocks = msg.attachments
                        .filter { !it.isImage && !it.extractedText.isNullOrBlank() }
                        .joinToString("\n\n") { att ->
                            val label = att.displayName?.ifBlank { "Belge" } ?: "Belge"
                            "[Ekli Belge: $label]\n${att.extractedText}"
                        }
                    val combinedText = when {
                        docBlocks.isNotEmpty() && msg.text.isNotBlank() -> "$docBlocks\n\n${msg.text}"
                        docBlocks.isNotEmpty() -> docBlocks
                        else -> msg.text
                    }
                    LlmMessage(role = LlmRole.USER, text = combinedText, images = encodedImages)
                }
                MessageRole.ASSISTANT -> {
                    if (msg.text.isBlank() && msg.attachments.isEmpty()) null
                    else LlmMessage(role = LlmRole.ASSISTANT, text = msg.text)
                }
                MessageRole.TOOL -> null
            }
        }

    fun resolveToolGuide(argsJson: String, tools: Map<String, LityumTool>): String {
        val toolName = JsonSafe.parseObjectOrNull(argsJson)?.str("tool_name")?.trim().orEmpty()
        val tool = tools[toolName]
            ?: return "Bilinmeyen araç: '$toolName'. Mevcut araçlar: ${tools.keys.joinToString(", ")}"
        return tool.detailedGuide
    }

    fun toolLabel(name: String): String = when (name) {
        "web_search" -> "Web'de aranıyor..."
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
