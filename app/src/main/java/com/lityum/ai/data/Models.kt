package com.lityum.ai.data

import kotlinx.serialization.Serializable

@Serializable
enum class ProviderId(
    val displayName: String,
    val baseUrl: String,
    val showInModelCatalog: Boolean,
    val supportsPromptCaching: Boolean
) {
    GEMINI("Gemini", "https://generativelanguage.googleapis.com/v1beta", true, true),
    ANTHROPIC("Anthropic", "https://api.anthropic.com/v1", true, true),
    DEEPSEEK("DeepSeek", "https://api.deepseek.com/v1", true, true),
    OPENAI("OpenAI", "https://api.openai.com/v1", true, true),
    GROQ("Groq", "https://api.groq.com/openai/v1", true, true),
    OPENROUTER("OpenRouter", "https://openrouter.ai/api/v1", false, true),
    HUGGINGFACE("Hugging Face", "https://router.huggingface.co/v1", false, false)
}

@Serializable
enum class ThinkingEffort(
    val label: String,
    val description: String
) {
    OFF("Kapalı", "Hızlı ve doğrudan yanıt"),
    LOW("Düşük", "Hafif akıl yürütme"),
    MEDIUM("Orta", "Dengeli derin düşünme"),
    HIGH("Yüksek", "Maksimum akıl yürütme")
}

@Serializable
enum class WakeWordOption(val phrase: String) {
    LITYUM("Lityum"),
    AETHER("Aether")
}

@Serializable
enum class WakeWordEngineMode(val label: String) {
    SYSTEM_OFFLINE("Sistem Cevrimdisi"),
    SHERPA_ONNX("Sherpa-ONNX KWS")
}

@Serializable
data class ApiProfile(
    val id: String,
    val label: String,
    val provider: ProviderId,
    val modelId: String,
    val isDefault: Boolean = false
)

@Serializable
data class ImageApiConfig(
    val provider: ProviderId = ProviderId.GEMINI,
    val modelId: String = "imagen-4.0-generate-001",
    val hasKey: Boolean = false
)

@Serializable
data class AppSettings(
    val wakeWord: WakeWordOption = WakeWordOption.LITYUM,
    val wakeWordEnabled: Boolean = false,
    val wakeWordEngineMode: WakeWordEngineMode = WakeWordEngineMode.SYSTEM_OFFLINE,
    val customMemory: String = "",
    val activeProfileId: String? = null,
    val activeConversationId: String? = null,
    val thinkingEffort: ThinkingEffort = ThinkingEffort.OFF,
    val webSearchEnabled: Boolean = true
)

@Serializable
data class ModelCatalogItem(
    val provider: ProviderId,
    val displayName: String,
    val modelId: String,
    val inputPerMillionUsd: String,
    val outputPerMillionUsd: String,
    val cachedInputUsd: String,
    val tierTag: String
)

@Serializable
enum class MessageRole { USER, ASSISTANT, TOOL }

@Serializable
data class ChatAttachment(
    val localPath: String,
    val mimeType: String = "image/png",
    val isAiGenerated: Boolean = false
)

@Serializable
data class ChatMessage(
    val id: String,
    val role: MessageRole,
    val text: String,
    val thinkingText: String? = null,
    val attachments: List<ChatAttachment> = emptyList(),
    val timestampMs: Long = System.currentTimeMillis(),
    val isError: Boolean = false
)

@Serializable
data class Conversation(
    val id: String,
    val title: String,
    val messages: List<ChatMessage> = emptyList(),
    val updatedAtMs: Long = System.currentTimeMillis()
)
