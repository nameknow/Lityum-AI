package com.lityum.ai.ai

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

sealed interface LoopGuardDecision {
    data object Allow : LoopGuardDecision
    data class WarnModel(val fingerprint: String, val repeatCount: Int, val hint: String) : LoopGuardDecision
    data class PauseForUser(val fingerprint: String, val toolName: String, val repeatCount: Int, val previewArgs: String) : LoopGuardDecision
}

/**
 * Fingerprints `(toolName, canonicalArgs)` pairs so repeated identical calls trigger:
 * - 1st call: Allow
 * - 2nd call: WarnModel with a targeted hint
 * - 3rd+ call: PauseForUser until explicitly allowed once or aborted
 */
class CallLoopGuard(
    private val warnAtCount: Int = 2,
    private val pauseAtCount: Int = 3
) {
    private val counts = mutableMapOf<String, Int>()
    private val allowedOnce = mutableSetOf<String>()

    fun recordAndCheck(toolName: String, rawArgsJson: String): LoopGuardDecision {
        val canonical = canonicalizeArgs(rawArgsJson)
        val fingerprint = "$toolName::$canonical"
        if (allowedOnce.remove(fingerprint)) {
            return LoopGuardDecision.Allow
        }
        val nextCount = (counts[fingerprint] ?: 0) + 1
        counts[fingerprint] = nextCount
        return when {
            nextCount >= pauseAtCount -> LoopGuardDecision.PauseForUser(
                fingerprint = fingerprint,
                toolName = toolName,
                repeatCount = nextCount,
                previewArgs = canonical.take(280)
            )
            nextCount >= warnAtCount -> LoopGuardDecision.WarnModel(
                fingerprint = fingerprint,
                repeatCount = nextCount,
                hint = "Uyarı (Döngü Kırıcı): '$toolName' aracı birebir aynı parametrelerle $nextCount. kez çağrıldı. Kör tekrar yapma; parametreleri değiştir, önce sonucu oku veya farklı bir yol dene."
            )
            else -> LoopGuardDecision.Allow
        }
    }

    fun allowOnce(fingerprint: String) {
        allowedOnce.add(fingerprint)
    }

    fun reset() {
        counts.clear()
        allowedOnce.clear()
    }

    fun countFor(toolName: String, rawArgsJson: String): Int =
        counts["$toolName::${canonicalizeArgs(rawArgsJson)}"] ?: 0

    companion object {
        fun canonicalizeArgs(rawJson: String): String {
            val trimmed = rawJson.trim()
            if (trimmed.isEmpty()) return "{}"
            val parsed = runCatching { JsonSafe.lenient.parseToJsonElement(trimmed) }.getOrNull()
                ?: return trimmed
            return canonicalElement(parsed)
        }

        private fun canonicalElement(el: JsonElement): String = when (el) {
            is JsonObject -> el.keys.sorted().joinToString(",", "{", "}") { k ->
                "\"$k\":${el[k]?.let(::canonicalElement) ?: "null"}"
            }
            is JsonArray -> el.joinToString(",", "[", "]") { canonicalElement(it) }
            is JsonNull -> "null"
            is JsonPrimitive -> el.toString()
        }
    }
}
