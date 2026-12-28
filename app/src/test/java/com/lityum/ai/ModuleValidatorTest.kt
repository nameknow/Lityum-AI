package com.lityum.ai

import com.lityum.ai.data.InstalledModule
import com.lityum.ai.data.LityumModuleManifest
import com.lityum.ai.data.ModuleValidator
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ModuleValidatorTest {

    @Test
    fun parseAndValidateManifestAcceptsValidJsAndWasmManifest() {
        val raw = """
            {
              "id": "Loan_Calc-1",
              "name": "Kredi Motoru",
              "version": "1.2.0",
              "description": "Faiz ve taksit hesaplar.",
              "entry": "engine.js",
              "wasmFile": "core.wasm",
              "timeoutMs": 999999,
              "inputSchema": {"type": "object"}
            }
        """.trimIndent()
        val parsed = ModuleValidator.parseAndValidateManifest(raw).getOrThrow()
        assertEquals("loan_calc-1", parsed.id)
        assertEquals("engine.js", parsed.entry)
        assertEquals("core.wasm", parsed.wasmFile)
        assertEquals(ModuleValidator.MAX_TIMEOUT_MS, parsed.timeoutMs)
    }

    @Test
    fun parseAndValidateManifestRejectsBadIdOrTraversalEntry() {
        val badId = """{"id":"../evil","name":"X","description":"Y","entry":"engine.js"}"""
        assertTrue(ModuleValidator.parseAndValidateManifest(badId).isFailure)

        val badEntry = """{"id":"valid_mod","name":"X","description":"Y","entry":"../outside.js"}"""
        assertTrue(ModuleValidator.parseAndValidateManifest(badEntry).isFailure)

        val nonJsEntry = """{"id":"valid_mod","name":"X","description":"Y","entry":"engine.py"}"""
        assertTrue(ModuleValidator.parseAndValidateManifest(nonJsEntry).isFailure)
    }

    @Test
    fun resolveSafeEntryPathBlocksZipSlip() {
        val root = File("/tmp/lityum_mod_test_root")
        assertNotNull(ModuleValidator.resolveSafeEntryPath(root, "manifest.json"))
        assertNotNull(ModuleValidator.resolveSafeEntryPath(root, "lib/helper.js"))
        assertNull(ModuleValidator.resolveSafeEntryPath(root, "../escape.js"))
        assertNull(ModuleValidator.resolveSafeEntryPath(root, "/etc/passwd"))
        assertNull(ModuleValidator.resolveSafeEntryPath(root, "sub/../../escape.js"))
    }

    @Test
    fun formatPromptIndexOmitsDisabledModulesAndIncludesParamHints() {
        val schema = Json.parseToJsonElement(
            """{"type":"object","required":["operation"],"properties":{"operation":{"type":"string","enum":["equation.quadratic","expression.evaluate"]},"steps":{"type":"boolean"}}}"""
        ).jsonObject
        val enabled = InstalledModule(
            manifest = LityumModuleManifest(id = "calc", name = "Calc", description = "Fast math"),
            enabled = true
        )
        val withSchema = InstalledModule(
            manifest = LityumModuleManifest(
                id = "lityum-math",
                name = "Math",
                description = "Solves math",
                inputSchema = schema
            ),
            enabled = true
        )
        val disabled = InstalledModule(
            manifest = LityumModuleManifest(id = "off", name = "Off", description = "Disabled"),
            enabled = false
        )
        assertEquals("", ModuleValidator.formatPromptIndex(listOf(disabled)))
        assertEquals("- calc: Fast math", ModuleValidator.formatPromptIndex(listOf(enabled, disabled)))
        assertEquals(
            "- lityum-math: Solves math | params: operation*, steps",
            ModuleValidator.formatPromptIndex(listOf(withSchema))
        )

        val compact = ModuleValidator.formatCompactSchema(schema)
        assertTrue(compact.contains("operation*:string[equation.quadratic|expression.evaluate]"))
        assertTrue(compact.contains("steps:boolean"))
    }

    @Test
    fun truncateOutputClipsAtLimit() {
        val (shortText, shortFlag) = ModuleValidator.truncateOutput("abc", 10)
        assertEquals("abc", shortText)
        assertFalse(shortFlag)

        val (longText, longFlag) = ModuleValidator.truncateOutput("a".repeat(20), 10)
        assertEquals(10, longText.length)
        assertTrue(longFlag)
    }
}
