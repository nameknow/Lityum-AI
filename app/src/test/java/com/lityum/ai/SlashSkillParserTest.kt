package com.lityum.ai

import com.lityum.ai.data.LityumSkill
import com.lityum.ai.data.SkillInvocationMode
import com.lityum.ai.data.SlashSkillParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SlashSkillParserTest {

    private val skills = listOf(
        LityumSkill(
            id = "research",
            name = "Derin Araştırma",
            description = "Kaynak doğrulamalı araştırma",
            instructions = "Araştır",
            enabled = true,
            invocationMode = SkillInvocationMode.MODEL_AUTO
        ),
        LityumSkill(
            id = "developer",
            name = "Kod Geliştirici",
            description = "Temiz kod yazar",
            instructions = "Kodla",
            enabled = true,
            invocationMode = SkillInvocationMode.MODEL_AUTO
        ),
        LityumSkill(
            id = "ozet",
            name = "Hızlı Özet",
            description = "3 maddelik özet",
            instructions = "Özetle",
            enabled = true,
            invocationMode = SkillInvocationMode.SLASH_ONLY
        ),
        LityumSkill(
            id = "pasif",
            name = "Pasif Beceri",
            description = "Kapalı",
            instructions = "Kapalı",
            enabled = false,
            invocationMode = SkillInvocationMode.SLASH_ONLY
        )
    )

    @Test
    fun parseMatchesExactCaseInsensitiveAndCleansPrompt() {
        val match = SlashSkillParser.parse("/DEVELOPER   Kotlin coroutines açıkla", skills)
        assertNotNull(match)
        assertEquals("developer", match!!.skill.id)
        assertEquals("Kotlin coroutines açıkla", match.cleanedPrompt)
    }

    @Test
    fun parseMatchesBareSlashCommandWithEmptyPrompt() {
        val match = SlashSkillParser.parse("/ozet", skills)
        assertNotNull(match)
        assertEquals("ozet", match!!.skill.id)
        assertEquals("", match.cleanedPrompt)
    }

    @Test
    fun parseIgnoresDisabledUnknownOrMidSentenceSlash() {
        assertNull(SlashSkillParser.parse("/pasif test", skills))
        assertNull(SlashSkillParser.parse("/bilinmeyen test", skills))
        assertNull(SlashSkillParser.parse("Merhaba /developer test", skills))
        assertNull(SlashSkillParser.parse("/ ", skills))
    }

    @Test
    fun suggestPrioritizesSlashOnlyOnBareSlashAndFiltersByPrefix() {
        val allSuggestions = SlashSkillParser.suggest("/", skills)
        assertEquals(3, allSuggestions.size)
        assertEquals("ozet", allSuggestions.first().id)

        val devSuggestions = SlashSkillParser.suggest("/dev", skills)
        assertEquals(listOf("developer"), devSuggestions.map { it.id })

        assertTrue(SlashSkillParser.suggest("/dev ekstra metin", skills).isEmpty())
        assertTrue(SlashSkillParser.suggest("normal mesaj", skills).isEmpty())
    }
}
