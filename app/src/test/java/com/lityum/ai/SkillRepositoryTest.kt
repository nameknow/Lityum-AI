package com.lityum.ai

import com.lityum.ai.data.SkillRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SkillRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun seedsBuiltInSkillsAndPersistsCrudChanges() {
        val file = File(tempFolder.root, "skills.json")
        val repo = SkillRepository(file)

        assertEquals(3, repo.list().size)
        assertNotNull(repo.find("research"))
        assertNotNull(repo.find("Derin Araştırma"))

        val created = repo.upsert(
            id = "Türkçe Özet",
            name = "Türkçe Özet",
            description = "Kısa maddeli özet",
            instructions = "Her yanıtı 3 maddede özetle."
        )
        assertEquals("turkce-ozet", created.id)
        assertEquals(4, repo.list().size)

        repo.setEnabled("turkce-ozet", false)
        assertFalse(repo.find("turkce-ozet")!!.enabled)

        // Reload from disk to verify persistence
        val reloaded = SkillRepository(file)
        assertEquals(4, reloaded.list().size)
        assertFalse(reloaded.find("turkce-ozet")!!.enabled)

        assertTrue(reloaded.delete("turkce-ozet"))
        assertNull(reloaded.find("turkce-ozet"))
    }
}
