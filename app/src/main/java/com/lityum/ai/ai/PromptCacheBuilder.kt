package com.lityum.ai.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.lityum.ai.data.LityumSkill
import com.lityum.ai.tools.StaticSystemPrompt
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

object PromptCacheBuilder {
    fun buildStaticSystemPrefix(): String = StaticSystemPrompt.BASE_PREFIX

    fun buildDynamicContextSuffix(
        customMemory: String,
        enabledSkills: List<LityumSkill> = emptyList(),
        activeSlashSkill: LityumSkill? = null,
        memoryIndex: String = "",
        mcpIndex: String = ""
    ): String {
        val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm z", Locale.US)
        val nowText = ZonedDateTime.now().format(formatter)
        val sb = StringBuilder()
        sb.append("[Runtime Context]\n")
        sb.append("Current time: ").append(nowText)
        val trimmedMemory = customMemory.trim()
        if (trimmedMemory.isNotEmpty()) {
            sb.append("\nUser memory:\n").append(trimmedMemory)
        }
        val trimmedMemoryIndex = memoryIndex.trim()
        if (trimmedMemoryIndex.isNotEmpty()) {
            sb.append("\nStructured memory index (L0 — call memory_tool action=read for L1/L2):\n")
                .append(trimmedMemoryIndex)
        }
        if (activeSlashSkill != null) {
            sb.append("\n[Active Slash Skill: /").append(activeSlashSkill.id)
                .append(" (").append(activeSlashSkill.name).append(")]\n")
                .append("Follow these explicit user-invoked instructions for this turn:\n")
                .append(activeSlashSkill.instructions)
        }
        val remainingAutoSkills = if (activeSlashSkill != null) {
            enabledSkills.filterNot { it.id == activeSlashSkill.id }
        } else {
            enabledSkills
        }
        if (remainingAutoSkills.isNotEmpty()) {
            sb.append("\nEnabled skills (call manage_skills action=read for full instructions):")
            remainingAutoSkills.forEach { skill ->
                sb.append("\n- ").append(skill.id).append(" (").append(skill.name).append("): ").append(skill.description)
            }
        }
        val trimmedMcp = mcpIndex.trim()
        if (trimmedMcp.isNotEmpty()) {
            sb.append("\n").append(trimmedMcp)
        }
        return sb.toString()
    }

    /**
     * Layer-1 compact tool declarations only (keeps cached prefix tiny).
     * Detailed parameter guides are loaded on demand via load_tool_guide.
     */
    fun buildCompactToolSpecs(webSearchEnabled: Boolean = true): List<LlmToolSpec> {
        val availableToolsText = if (webSearchEnabled) {
            "One of: web_search, generate_image, manage_skills, memory_tool, mcp_tool"
        } else {
            "One of: generate_image, manage_skills, memory_tool, mcp_tool"
        }
        return buildList {
            add(
                LlmToolSpec(
                    name = "load_tool_guide",
                    description = "Load detailed usage instructions for one specific tool on demand.",
                    parametersSchemaJson = """{"type":"object","properties":{"tool_name":{"type":"string","description":"$availableToolsText"}},"required":["tool_name"]}"""
                )
            )
            if (webSearchEnabled) {
                add(
                    LlmToolSpec(
                        name = "web_search",
                        description = "Search the web ONLY when needed for current/live facts or unknown info using 1-3 focused queries you write yourself.",
                        parametersSchemaJson = """{"type":"object","properties":{"queries":{"type":"array","items":{"type":"string"}},"fetch_urls":{"type":"array","items":{"type":"string"}}},"required":["queries"]}"""
                    )
                )
            }
            add(
                LlmToolSpec(
                    name = "generate_image",
                    description = "Generate an image via the user's configured Image API and show it inline.",
                    parametersSchemaJson = """{"type":"object","properties":{"prompt":{"type":"string"},"aspect_ratio":{"type":"string"}},"required":["prompt"]}"""
                )
            )
            add(
                LlmToolSpec(
                    name = "manage_skills",
                    description = "Read enabled skill instructions on demand, or create/update/toggle/delete skills ONLY when the user explicitly requests it.",
                    parametersSchemaJson = """{"type":"object","properties":{"action":{"type":"string"},"id":{"type":"string"},"name":{"type":"string"},"description":{"type":"string"},"instructions":{"type":"string"},"enabled":{"type":"boolean"},"invocation_mode":{"type":"string"}},"required":["action"]}"""
                )
            )
            add(
                LlmToolSpec(
                    name = "memory_tool",
                    description = "Search past chats and layered memories (L0/L1/L2), or save/supersede durable personal facts.",
                    parametersSchemaJson = """{"type":"object","properties":{"action":{"type":"string"},"query":{"type":"string"},"id":{"type":"string"},"topic_key":{"type":"string"},"level":{"type":"string"},"title":{"type":"string"},"l0":{"type":"string"},"l1":{"type":"string"},"l2":{"type":"string"},"limit":{"type":"integer"}},"required":["action"]}"""
                )
            )
            add(
                LlmToolSpec(
                    name = "mcp_tool",
                    description = "List, inspect, or call tools from configured remote MCP servers.",
                    parametersSchemaJson = """{"type":"object","properties":{"action":{"type":"string"},"server":{"type":"string"},"tool_name":{"type":"string"},"arguments":{"type":"object"}},"required":["action"]}"""
                )
            )
        }
    }

    fun encodeImageForLlm(
        localPath: String,
        mimeType: String = "image/jpeg",
        maxDim: Int = 1024
    ): LlmImage? {
        val file = File(localPath)
        if (!file.exists() || !file.isFile) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(localPath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sample = 1
            while (bounds.outWidth / sample > maxDim * 2 || bounds.outHeight / sample > maxDim * 2) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded = BitmapFactory.decodeFile(localPath, decodeOpts) ?: return null
            val scaled = scaleDownIfNeeded(decoded, maxDim)
            val output = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 82, output)
            if (scaled !== decoded) decoded.recycle()
            scaled.recycle()
            val encoded = Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
            LlmImage(base64 = encoded, mimeType = "image/jpeg")
        }.getOrNull()
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        val longest = maxOf(width, height)
        if (longest <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / longest.toFloat()
        val targetW = (width * ratio).toInt().coerceAtLeast(1)
        val targetH = (height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }
}
