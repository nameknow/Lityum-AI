package com.lityum.ai.data

import java.util.Locale

object MemoryQuerySanitizer {

    private const val MAX_FTS_TOKENS = 6
    private const val MAX_TOPIC_KEY_LENGTH = 48
    private const val MAX_PROMPT_INDEX_CHARS = 1800
    private const val MAX_LINE_SUMMARY_CHARS = 140

    private val TOKEN_REGEX = Regex("[\\p{L}\\p{N}]+")
    private val NON_SLUG_REGEX = Regex("[^a-z0-9]+")
    private val WHITESPACE_REGEX = Regex("\\s+")
    private val RESERVED_FTS_KEYWORDS = setOf("AND", "OR", "NOT", "NEAR")

    fun extractTokens(raw: String, maxTokens: Int = MAX_FTS_TOKENS): List<String> {
        if (raw.isBlank() || maxTokens <= 0) return emptyList()
        return TOKEN_REGEX.findAll(raw)
            .map { it.value }
            .filter { it.uppercase(Locale.ROOT) !in RESERVED_FTS_KEYWORDS }
            .distinctBy { it.lowercase(Locale.ROOT) }
            .take(maxTokens)
            .toList()
    }

    fun toSafeFtsQuery(raw: String): String {
        val tokens = extractTokens(raw, MAX_FTS_TOKENS)
        if (tokens.isEmpty()) return ""
        return tokens.joinToString(separator = " OR ") { token -> "\"$token\"*" }
    }

    fun normalizeTopicKey(raw: String): String {
        if (raw.isBlank()) return "genel"
        val folded = buildString(raw.length) {
            for (ch in raw) {
                when (ch) {
                    'ç', 'Ç' -> append('c')
                    'ğ', 'Ğ' -> append('g')
                    'ı', 'I', 'İ' -> append('i')
                    'ö', 'Ö' -> append('o')
                    'ş', 'Ş' -> append('s')
                    'ü', 'Ü' -> append('u')
                    else -> append(ch.lowercaseChar())
                }
            }
        }
        val slug = folded
            .lowercase(Locale.ROOT)
            .replace(NON_SLUG_REGEX, "-")
            .trim('-')
        if (slug.isEmpty()) return "genel"
        return if (slug.length <= MAX_TOPIC_KEY_LENGTH) {
            slug
        } else {
            slug.take(MAX_TOPIC_KEY_LENGTH).trimEnd('-')
        }
    }

    fun formatPromptIndex(items: List<MemoryItem>, maxItems: Int = 12): String {
        if (items.isEmpty() || maxItems <= 0) return ""
        val activeItems = items.asSequence()
            .filter { it.supersededAtMs == null }
            .take(maxItems)
            .toList()
        if (activeItems.isEmpty()) return ""

        val sb = StringBuilder()
        for (item in activeItems) {
            val cleanTitle = item.title.replace(WHITESPACE_REGEX, " ").trim()
            val cleanSummary = item.l0Summary
                .replace(WHITESPACE_REGEX, " ")
                .trim()
                .let { truncate(it, MAX_LINE_SUMMARY_CHARS) }
            val line = "- [${item.topicKey}] $cleanTitle: $cleanSummary"
            val nextLen = if (sb.isEmpty()) line.length else sb.length + 1 + line.length
            if (nextLen > MAX_PROMPT_INDEX_CHARS) break
            if (sb.isNotEmpty()) sb.append('\n')
            sb.append(line)
        }
        return sb.toString()
    }

    fun formatMemoryAtLevel(item: MemoryItem, level: MemoryLevel): String {
        val statusSuffix = if (item.supersededAtMs != null) " (eski sürüm)" else ""
        val header = "[${item.topicKey}] ${item.title}$statusSuffix"
        return when (level) {
            MemoryLevel.L0 -> "$header\nL0: ${item.l0Summary.ifBlank { item.title }}"
            MemoryLevel.L1 -> {
                val body = item.l1Overview.ifBlank { item.l0Summary.ifBlank { item.l2Content } }
                "$header\nL1: $body"
            }
            MemoryLevel.L2 -> {
                val body = item.l2Content.ifBlank { item.l1Overview.ifBlank { item.l0Summary } }
                "$header\nL2: $body"
            }
        }
    }

    private fun truncate(text: String, maxChars: Int): String {
        if (text.length <= maxChars) return text
        if (maxChars <= 3) return text.take(maxChars)
        return text.take(maxChars - 3).trimEnd() + "..."
    }
}
