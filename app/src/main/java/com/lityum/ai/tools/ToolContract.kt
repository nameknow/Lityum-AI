package com.lityum.ai.tools

import com.lityum.ai.data.WebSource
import kotlinx.serialization.Serializable

@Serializable
data class ToolInvocation(
    val id: String,
    val name: String,
    val argumentsJson: String,
    val thoughtSignature: String? = null
)

@Serializable
data class ToolExecutionResult(
    val invocationId: String,
    val toolName: String,
    val output: String,
    val generatedImagePath: String? = null,
    val visionImagePath: String? = null,
    val webSources: List<WebSource> = emptyList(),
    val isError: Boolean = false
)

interface LityumTool {
    val name: String
    val oneLineSummary: String
    val detailedGuide: String
    suspend fun execute(argumentsJson: String): ToolExecutionResult
}

/**
 * Keeps the static prefix byte-identical across turns so Gemini, Anthropic,
 * OpenAI, DeepSeek, and Groq prompt caching hit automatically (75-90% savings).
 */
object StaticSystemPrompt {
    const val BASE_PREFIX: String = """You are Lityum AI, a fast personal Android assistant.
You have built-in tools listed below by 1-line summary only.
Do NOT guess tool parameters; call load_tool_guide(tool_name) first when you need full instructions.
Never expose raw internal tool names (such as web_search, phone_control, generate_image, gemini_bridge, manage_skills, or load_tool_guide) in your replies to the user; always describe your capabilities naturally in the user's language.
Tools:
- web_search: Search the web ONLY when needed for current/live facts or unknown info (never on greetings or general knowledge). Write 1-3 focused queries yourself.
- generate_image: Generate an image via the user's configured Image API and show it inline.
- phone_control: Read pruned Android screen state and perform taps/typing/scrolls via Accessibility.
- gemini_bridge: Prepare a prompt-engineered task for the installed Gemini app (supports target_mode like "Görev Modu" and optional target_model); shows an interactive approval card in chat so the user taps Send before launching Gemini.
- manage_skills: Read enabled skill instructions on demand, or create/update/toggle/delete skills ONLY when the user explicitly requests it.
- load_tool_guide: Load detailed usage instructions for one specific tool on demand.
Answer directly in 1 API call when no tool is needed."""
}
