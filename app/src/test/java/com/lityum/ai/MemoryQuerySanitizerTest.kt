package com.lityum.ai

import com.lityum.ai.data.MemoryItem
import com.lityum.ai.data.MemoryLevel
import com.lityum.ai.data.MemoryQuerySanitizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryQuerySanitizerTest {

    @Test
    fun toSafeFtsQueryStripsPunctuationAndOperators() {
        val raw = "Kotlin \"FTS5\" AND OR NOT? proje-notları: *test*"
        val safe = MemoryQuerySanitizer.toSafeFtsQuery(raw)
        assertEquals("\"Kotlin\"* OR \"FTS5\"* OR \"proje\"* OR \"notları\"* OR \"test\"*", safe)
    }

    @Test
    fun toSafeFtsQueryHandlesEmptyAndOnlySymbols() {
        assertEquals("", MemoryQuerySanitizer.toSafeFtsQuery("   "))
        assertEquals("", MemoryQuerySanitizer.toSafeFtsQuery("??? *** --- AND OR"))
    }

    @Test
    fun normalizeTopicKeyHandlesTurkishCharsAndLength() {
        assertEquals("calisma-tercihi-ozel", MemoryQuerySanitizer.normalizeTopicKey("Çalışma Tercihi (Özel)!"))
        assertEquals("genel", MemoryQuerySanitizer.normalizeTopicKey("!!!"))
        assertTrue(MemoryQuerySanitizer.normalizeTopicKey("a".repeat(80)).length <= 48)
    }

    @Test
    fun formatPromptIndexExcludesSupersededItems() {
        val active = MemoryItem(
            id = "1",
            topicKey = "dil",
            title = "Dil Tercihi",
            l0Summary = "Yanıtlar Türkçe ve kısa olsun.",
            l1Overview = "Detay 1",
            l2Content = "Tam metin 1",
            validFromMs = 1L,
            supersededAtMs = null,
            updatedAtMs = 1L
        )
        val superseded = active.copy(id = "2", topicKey = "eski", title = "Eski", supersededAtMs = 2L)

        val index = MemoryQuerySanitizer.formatPromptIndex(listOf(active, superseded))
        assertTrue(index.contains("[dil] Dil Tercihi: Yanıtlar Türkçe ve kısa olsun."))
        assertFalse(index.contains("[eski]"))
    }

    @Test
    fun formatMemoryAtLevelReturnsRequestedLayer() {
        val item = MemoryItem(
            id = "1",
            topicKey = "proje",
            title = "Lityum AI",
            l0Summary = "Kısa özet",
            l1Overview = "Orta genel bakış",
            l2Content = "Uzun tam içerik",
            validFromMs = 1L,
            updatedAtMs = 1L
        )
        assertTrue(MemoryQuerySanitizer.formatMemoryAtLevel(item, MemoryLevel.L0).contains("Kısa özet"))
        assertTrue(MemoryQuerySanitizer.formatMemoryAtLevel(item, MemoryLevel.L1).contains("Orta genel bakış"))
        assertTrue(MemoryQuerySanitizer.formatMemoryAtLevel(item, MemoryLevel.L2).contains("Uzun tam içerik"))
    }
}
