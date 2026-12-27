package com.lityum.ai.ai

import com.lityum.ai.data.ChatMessage
import com.lityum.ai.data.GeminiHandoffDraft
import com.lityum.ai.data.MessageRole
import com.lityum.ai.tools.LityumTool
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal object AgentHistoryBuilder {
    private val json = Json { ignoreUnknownKeys = true }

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

    fun parseGeminiDraft(argsJson: String): GeminiHandoffDraft? {
        val obj = runCatching { json.parseToJsonElement(argsJson).jsonObject }.getOrNull() ?: return null
        val prompt = obj["prompt"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (prompt.isEmpty()) return null
        val mode = obj["target_mode"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val model = obj["target_model"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        return GeminiHandoffDraft(prompt = prompt, targetMode = mode, targetModel = model)
    }

    fun resolveToolGuide(argsJson: String, tools: Map<String, LityumTool>): String {
        val toolName = runCatching {
            json.parseToJsonElement(argsJson).jsonObject["tool_name"]?.jsonPrimitive?.contentOrNull
        }.getOrNull()?.trim().orEmpty()
        val tool = tools[toolName]
            ?: return "Bilinmeyen araç: '$toolName'. Mevcut araçlar: ${tools.keys.joinToString(", ")}"
        return tool.detailedGuide
    }

    fun toolLabel(name: String): String = when (name) {
        "web_search" -> "Web'de aranıyor..."
        "generate_image" -> "Görsel oluşturuluyor..."
        "phone_control" -> "Ekran kontrol ediliyor..."
        "gemini_bridge" -> "Gemini promptu hazırlanıyor..."
        "manage_skills" -> "Beceriler güncelleniyor..."
        else -> "$name çalıştırılıyor..."
    }

    fun mimeForPath(path: String): String = when {
        path.endsWith(".jpg", true) || path.endsWith(".jpeg", true) -> "image/jpeg"
        path.endsWith(".webp", true) -> "image/webp"
        else -> "image/png"
    }
}
