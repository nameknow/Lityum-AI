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
 * Keeps the static prefix compact and byte-identical across turns so prompt caching
 * hits automatically while minimizing per-turn input tokens.
 */
object StaticSystemPrompt {
    const val BASE_PREFIX: String = """You are Lityum AI, a fast personal Android assistant.
Answer directly in 1 call when no tool is needed. Only call load_tool_guide if a tool's schema is insufficient.
For an unfamiliar module, call describe(id) once first, then run all independent operations in a single batch call; never retry blind guesses.
Never fabricate tool outputs; if a tool call fails, fix parameters from the schema and retry once.
Use LaTeX ($...$ / $$...$$) for math formulas. Only claim a capability is configured if its tool is declared in this turn. Never expose raw internal tool names to the user."""
}
