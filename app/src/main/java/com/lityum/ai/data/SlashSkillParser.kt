package com.lityum.ai.data

import java.util.Locale

data class SlashSkillMatch(
    val skill: LityumSkill,
    val cleanedPrompt: String
)

object SlashSkillParser {

    fun parse(input: String, enabledSkills: List<LityumSkill>): SlashSkillMatch? {
        val trimmed = input.trimStart()
        if (!trimmed.startsWith("/") || trimmed.length < 2) return null

        val firstSpaceIndex = trimmed.indexOfFirst { it.isWhitespace() }
        val token = if (firstSpaceIndex == -1) {
            trimmed.substring(1)
        } else {
            trimmed.substring(1, firstSpaceIndex)
        }
        if (token.isEmpty()) return null

        val normalizedToken = token.lowercase(Locale.ROOT)
        val matched = enabledSkills.firstOrNull {
            it.enabled && it.id.lowercase(Locale.ROOT) == normalizedToken
        } ?: return null

        val remainder = if (firstSpaceIndex == -1) {
            ""
        } else {
            trimmed.substring(firstSpaceIndex).trim()
        }
        return SlashSkillMatch(skill = matched, cleanedPrompt = remainder)
    }

    fun suggest(
        input: String,
        enabledSkills: List<LityumSkill>,
        limit: Int = 5
    ): List<LityumSkill> {
        if (limit <= 0) return emptyList()
        val trimmed = input.trimStart()
        if (!trimmed.startsWith("/")) return emptyList()
        if (trimmed.any { it.isWhitespace() }) return emptyList()

        val query = trimmed.substring(1).lowercase(Locale.ROOT)
        val candidates = enabledSkills.filter { it.enabled }

        val filtered = if (query.isEmpty()) {
            candidates
        } else {
            candidates.filter { skill ->
                skill.id.lowercase(Locale.ROOT).contains(query) ||
                    skill.name.lowercase(Locale.ROOT).contains(query)
            }
        }

        return filtered
            .sortedWith(
                compareBy<LityumSkill>(
                    { rank(it, query) },
                    { if (it.invocationMode == SkillInvocationMode.SLASH_ONLY) 0 else 1 },
                    { it.id.lowercase(Locale.ROOT) }
                )
            )
            .take(limit)
    }

    private fun rank(skill: LityumSkill, query: String): Int {
        if (query.isEmpty()) return 0
        val id = skill.id.lowercase(Locale.ROOT)
        val name = skill.name.lowercase(Locale.ROOT)
        return when {
            id == query -> 0
            id.startsWith(query) -> 1
            name.startsWith(query) -> 2
            id.contains(query) -> 3
            else -> 4
        }
    }
}
