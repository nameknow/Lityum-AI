package com.lityum.ai.ai

import com.lityum.ai.data.AgentTaskItem
import com.lityum.ai.data.ChatMessage
import com.lityum.ai.data.MessageRole

data class ContextBreakdown(
    val systemAndToolsTokens: Int,
    val anchorTokens: Int,
    val historyTextTokens: Int,
    val imagesTokens: Int,
    val toolObsTokens: Int,
    val totalEstimatedTokens: Int,
    val budgetTokens: Int,
    val usageRatio: Float,
    val shouldCompact: Boolean,
    val maskedSavedTokens: Int = 0
)

data class CompactionSurvivalState(
    val activePlan: String? = null,
    val tasks: List<AgentTaskItem> = emptyList(),
    val workspacePaths: List<String> = emptyList(),
    val userConstraints: List<String> = emptyList(),
    val pinnedRefs: List<String> = emptyList()
)

data class CompactionResult(
    val anchorSummary: String,
    val compactedUpToMessageId: String,
    val beforeTokens: Int,
    val afterTokens: Int,
    val compactedMessageCount: Int
)

object ContextCompactor {
    const val DEFAULT_BUDGET_TOKENS = 24_000
    const val COMPACTION_THRESHOLD = 0.80f
    const val DEFAULT_KEEP_RECENT_MESSAGES = 4
    private const val CHARS_PER_TOKEN = 4
    private const val IMAGE_TOKEN_ESTIMATE = 768
    private const val MAX_ANCHOR_CHARS = 3_600
    private val CONSTRAINT_HINTS = listOf(
        "zorunlu", "asla", "kullanma", "yasak", "yalnızca", "sadece", "kısıt",
        "must", "never", "do not", "don't", "only", "strict", "limit", "max"
    )

    fun estimateTokens(text: String): Int =
        if (text.isEmpty()) 0 else (text.length + CHARS_PER_TOKEN - 1) / CHARS_PER_TOKEN

    fun estimateBreakdown(
        staticSystemPrefix: String,
        dynamicContextSuffix: String,
        tools: List<LlmToolSpec>,
        llmMessages: List<LlmMessage>,
        anchorSummary: String? = null,
        budgetTokens: Int = DEFAULT_BUDGET_TOKENS,
        maskedSavedChars: Int = 0
    ): ContextBreakdown {
        val toolChars = tools.sumOf { it.name.length + it.description.length + it.parametersSchemaJson.length }
        val systemAndTools = estimateTokens(staticSystemPrefix) + estimateTokens(dynamicContextSuffix) +
            ((toolChars + CHARS_PER_TOKEN - 1) / CHARS_PER_TOKEN)
        val anchorTok = estimateTokens(anchorSummary.orEmpty())
        var historyText = 0
        var imagesTok = 0
        var toolObs = 0

        for (msg in llmMessages) {
            if (msg.role == LlmRole.USER && msg.text.startsWith(ANCHOR_HEADER)) {
                continue
            }
            when (msg.role) {
                LlmRole.TOOL -> toolObs += estimateTokens(msg.text)
                else -> {
                    historyText += estimateTokens(msg.text)
                    historyText += msg.toolCalls.sumOf { estimateTokens(it.name) + estimateTokens(it.argumentsJson) }
                    imagesTok += msg.images.size * IMAGE_TOKEN_ESTIMATE
                }
            }
        }
        val effectiveAnchor = if (anchorTok > 0) anchorTok else llmMessages
            .firstOrNull { it.role == LlmRole.USER && it.text.startsWith(ANCHOR_HEADER) }
            ?.let { estimateTokens(it.text) } ?: 0

        val total = systemAndTools + effectiveAnchor + historyText + imagesTok + toolObs
        val safeBudget = budgetTokens.coerceAtLeast(1_000)
        val ratio = (total.toFloat() / safeBudget.toFloat()).coerceIn(0f, 1.5f)
        return ContextBreakdown(
            systemAndToolsTokens = systemAndTools,
            anchorTokens = effectiveAnchor,
            historyTextTokens = historyText,
            imagesTokens = imagesTok,
            toolObsTokens = toolObs,
            totalEstimatedTokens = total,
            budgetTokens = safeBudget,
            usageRatio = ratio,
            shouldCompact = ratio >= COMPACTION_THRESHOLD,
            maskedSavedTokens = maskedSavedChars / CHARS_PER_TOKEN
        )
    }

    fun compactHistory(
        messages: List<ChatMessage>,
        existingAnchor: String? = null,
        existingCompactedUpToId: String? = null,
        survivalState: CompactionSurvivalState = CompactionSurvivalState(),
        keepRecentMessages: Int = DEFAULT_KEEP_RECENT_MESSAGES
    ): CompactionResult? {
        val valid = messages.filterNot { it.isError }
        val startIndex = if (!existingCompactedUpToId.isNullOrBlank()) {
            val found = valid.indexOfFirst { it.id == existingCompactedUpToId }
            if (found >= 0) found + 1 else 0
        } else {
            0
        }
        val activeSlice = if (startIndex < valid.size) valid.subList(startIndex, valid.size) else emptyList()
        if (activeSlice.size <= keepRecentMessages) return null

        val cutCount = activeSlice.size - keepRecentMessages
        val toCompact = activeSlice.take(cutCount)
        val kept = activeSlice.drop(cutCount)
        val lastCompacted = toCompact.lastOrNull() ?: return null

        val mergedConstraints = (survivalState.userConstraints + extractUserConstraints(toCompact))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(8)
        val mergedPinned = (survivalState.pinnedRefs + extractPinnedRefs(valid))
            .distinct()
            .take(10)

        val digestLines = buildDigestLines(toCompact)
        val previousNotes = extractPreviousDigestBody(existingAnchor)
        val combinedDigest = buildString {
            if (previousNotes.isNotBlank()) appendLine(previousNotes)
            digestLines.forEach { appendLine(it) }
        }.trim().let { clipKeepingTail(it, MAX_ANCHOR_CHARS - 900) }

        val anchor = formatAnchor(
            survival = survivalState.copy(userConstraints = mergedConstraints, pinnedRefs = mergedPinned),
            digest = combinedDigest
        )

        val beforeTok = estimateTokens(existingAnchor.orEmpty()) + activeSlice.sumOf { estimateTokens(it.text) + it.attachments.count { a -> a.isImage } * IMAGE_TOKEN_ESTIMATE }
        val afterTok = estimateTokens(anchor) + kept.sumOf { estimateTokens(it.text) + it.attachments.count { a -> a.isImage } * IMAGE_TOKEN_ESTIMATE }

        return CompactionResult(
            anchorSummary = anchor,
            compactedUpToMessageId = lastCompacted.id,
            beforeTokens = beforeTok,
            afterTokens = afterTok,
            compactedMessageCount = toCompact.size
        )
    }

    fun compactInLoopMessages(
        messages: List<LlmMessage>,
        survivalState: CompactionSurvivalState,
        keepRecentMessages: Int = 6
    ): List<LlmMessage> {
        if (messages.size <= keepRecentMessages + 1) return messages
        val firstNonAnchor = if (messages.first().role == LlmRole.USER && messages.first().text.startsWith(ANCHOR_HEADER)) 1 else 0
        val existingAnchor = if (firstNonAnchor == 1) messages.first().text else null
        val middleEnd = (messages.size - keepRecentMessages).coerceAtLeast(firstNonAnchor)
        var safeCut = middleEnd
        while (safeCut < messages.size && messages[safeCut].role == LlmRole.TOOL) {
            safeCut++
        }
        if (safeCut <= firstNonAnchor) return messages

        val oldSlice = messages.subList(firstNonAnchor, safeCut)
        val keptSlice = messages.subList(safeCut, messages.size)
        val digest = buildString {
            val prevBody = extractPreviousDigestBody(existingAnchor)
            if (prevBody.isNotBlank()) appendLine(prevBody)
            oldSlice.forEach { msg ->
                val tag = when (msg.role) {
                    LlmRole.USER -> "U"
                    LlmRole.ASSISTANT -> "A"
                    LlmRole.TOOL -> "T(${msg.toolName ?: "tool"})"
                }
                val oneLine = msg.text.replace(Regex("\\s+"), " ").trim().take(120)
                if (oneLine.isNotEmpty()) appendLine("- $tag: $oneLine")
            }
        }.trim().let { clipKeepingTail(it, MAX_ANCHOR_CHARS - 900) }

        val anchorMsg = LlmMessage(
            role = LlmRole.USER,
            text = "$ANCHOR_HEADER\n${formatAnchor(survivalState, digest)}"
        )
        return listOf(anchorMsg) + keptSlice
    }

    fun formatAnchor(survival: CompactionSurvivalState, digest: String): String = buildString {
        appendLine("[SURVIVAL STATE]")
        if (!survival.activePlan.isNullOrBlank()) {
            appendLine("Plan: ${survival.activePlan.trim().take(420)}")
        }
        if (survival.tasks.isNotEmpty()) {
            appendLine("Görevler:")
            survival.tasks.take(12).forEach { t ->
                val note = t.note?.takeIf { it.isNotBlank() }?.let { " (${it.take(60)})" }.orEmpty()
                appendLine("- [${t.status.name}] ${t.id}: ${t.title}$note")
            }
        }
        if (survival.workspacePaths.isNotEmpty()) {
            appendLine("Dosyalar: ${survival.workspacePaths.distinct().take(15).joinToString(", ")}")
        }
        if (survival.pinnedRefs.isNotEmpty()) {
            appendLine("Sabitlenenler: ${survival.pinnedRefs.distinct().take(10).joinToString(", ")}")
        }
        if (survival.userConstraints.isNotEmpty()) {
            appendLine("Kısıtlar:")
            survival.userConstraints.distinct().take(8).forEach { appendLine("- $it") }
        }
        appendLine("[CONVERSATION ANCHOR]")
        append(digest.ifBlank { "(Önceki turlar özetlendi.)" })
    }.trim()

    private fun buildDigestLines(messages: List<ChatMessage>): List<String> =
        messages.mapNotNull { msg ->
            val roleTag = if (msg.role == MessageRole.USER) "Kullanıcı" else "Asistan"
            val snippet = msg.text.replace(Regex("\\s+"), " ").trim().take(140)
            val attNote = if (msg.attachments.isNotEmpty()) " [ek:${msg.attachments.size}]" else ""
            if (snippet.isBlank() && attNote.isBlank()) null else "- $roleTag$attNote: $snippet"
        }

    private fun extractUserConstraints(messages: List<ChatMessage>): List<String> =
        messages.filter { it.role == MessageRole.USER }
            .flatMap { it.text.split("\n", ".", ";") }
            .map { it.trim() }
            .filter { line ->
                line.length in 10..150 && CONSTRAINT_HINTS.any { hint -> line.contains(hint, ignoreCase = true) }
            }
            .take(6)

    private fun extractPinnedRefs(messages: List<ChatMessage>): List<String> =
        messages.flatMap { it.attachments }
            .filter { it.isPinned }
            .map { it.displayName?.ifBlank { it.localPath.substringAfterLast('/') } ?: it.localPath.substringAfterLast('/') }

    private fun extractPreviousDigestBody(existingAnchor: String?): String {
        if (existingAnchor.isNullOrBlank()) return ""
        val marker = "[CONVERSATION ANCHOR]"
        return if (existingAnchor.contains(marker)) existingAnchor.substringAfter(marker).trim() else existingAnchor.trim()
    }

    private fun clipKeepingTail(text: String, maxChars: Int): String =
        if (text.length <= maxChars) text else "...\n" + text.takeLast(maxChars)

    const val ANCHOR_HEADER = "[Anchor Summary — Sıkıştırılmış Bağlam]"
}
