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
        mcpIndex: String = "",
        modulesIndex: String = ""
    ): String {
        val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm z", Locale.US)
        val nowText = ZonedDateTime.now().format(formatter)
        val sb = StringBuilder()
        sb.append("[Context]\nTime: ").append(nowText)
        val trimmedMemory = customMemory.trim()
        if (trimmedMemory.isNotEmpty()) {
            sb.append("\nMemory:\n").append(trimmedMemory)
        }
        val trimmedMemoryIndex = memoryIndex.trim()
        if (trimmedMemoryIndex.isNotEmpty()) {
            sb.append("\nL0 Memory:\n").append(trimmedMemoryIndex)
        }
        if (activeSlashSkill != null) {
            sb.append("\n[Active Skill /").append(activeSlashSkill.id).append("]\n")
                .append(activeSlashSkill.instructions)
        }
        val remainingAutoSkills = if (activeSlashSkill != null) {
            enabledSkills.filterNot { it.id == activeSlashSkill.id }
        } else {
            enabledSkills
        }
        if (remainingAutoSkills.isNotEmpty()) {
            sb.append("\nSkills:")
            remainingAutoSkills.forEach { skill ->
                sb.append("\n- ").append(skill.id).append(": ").append(skill.description.take(90))
            }
        }
        val trimmedMcp = mcpIndex.trim()
        if (trimmedMcp.isNotEmpty()) {
            sb.append("\nMCP:\n").append(trimmedMcp)
        }
        val trimmedModules = modulesIndex.trim()
        if (trimmedModules.isNotEmpty()) {
            sb.append("\n[Modules]\n").append(trimmedModules)
        }
        return sb.toString()
    }

    /**
     * Layer-1 compact tool declarations only; omits unconfigured tools (Image API, MCP, Modules)
     * so normal turns stay lightweight and models never hallucinate unavailable tools.
     */
    fun buildCompactToolSpecs(
        webSearchEnabled: Boolean = true,
        imageApiReady: Boolean = false,
        mcpEnabled: Boolean = false,
        modulesEnabled: Boolean = false
    ): List<LlmToolSpec> {
        val guideTargets = buildList {
            if (webSearchEnabled) add("web_search")
            if (imageApiReady) add("generate_image")
            add("manage_skills")
            add("memory_tool")
            if (mcpEnabled) add("mcp_tool")
            if (modulesEnabled) add("module_tool")
        }.joinToString(", ")

        return buildList {
            add(
                LlmToolSpec(
                    name = "load_tool_guide",
                    description = "Load full guide only when a tool's schema is unclear ($guideTargets).",
                    parametersSchemaJson = """{"type":"object","properties":{"tool_name":{"type":"string"}},"required":["tool_name"]}"""
                )
            )
            if (webSearchEnabled) {
                add(
                    LlmToolSpec(
                        name = "web_search",
                        description = "Web search for live/unknown facts (1-3 queries).",
                        parametersSchemaJson = """{"type":"object","properties":{"queries":{"type":"array","items":{"type":"string"}},"fetch_urls":{"type":"array","items":{"type":"string"}}},"required":["queries"]}"""
                    )
                )
            }
            if (imageApiReady) {
                add(
                    LlmToolSpec(
                        name = "generate_image",
                        description = "Generate an image with the user's configured Image API.",
                        parametersSchemaJson = """{"type":"object","properties":{"prompt":{"type":"string"},"aspect_ratio":{"type":"string"}},"required":["prompt"]}"""
                    )
                )
            }
            add(
                LlmToolSpec(
                    name = "manage_skills",
                    description = "Read skill instructions or manage skills on user request.",
                    parametersSchemaJson = """{"type":"object","properties":{"action":{"type":"string"},"id":{"type":"string"},"name":{"type":"string"},"description":{"type":"string"},"instructions":{"type":"string"},"enabled":{"type":"boolean"},"invocation_mode":{"type":"string"}},"required":["action"]}"""
                )
            )
            add(
                LlmToolSpec(
                    name = "memory_tool",
                    description = "Search past chats/L0-L2 memory or save durable facts.",
                    parametersSchemaJson = """{"type":"object","properties":{"action":{"type":"string"},"query":{"type":"string"},"id":{"type":"string"},"topic_key":{"type":"string"},"level":{"type":"string"},"title":{"type":"string"},"l0":{"type":"string"},"l1":{"type":"string"},"l2":{"type":"string"},"limit":{"type":"integer"}},"required":["action"]}"""
                )
            )
            if (mcpEnabled) {
                add(
                    LlmToolSpec(
                        name = "mcp_tool",
                        description = "List, inspect, or call tools on configured MCP servers.",
                        parametersSchemaJson = """{"type":"object","properties":{"action":{"type":"string"},"server":{"type":"string"},"tool_name":{"type":"string"},"arguments":{"type":"object"}},"required":["action"]}"""
                    )
                )
            }
            if (modulesEnabled) {
                add(
                    LlmToolSpec(
                        name = "module_tool",
                        description = "On-device modules: action=describe(id) | run(id,params) | batch(calls:[{id,params}]) | list.",
                        parametersSchemaJson = """{"type":"object","properties":{"action":{"type":"string"},"id":{"type":"string"},"params":{"type":"object"},"calls":{"type":"array","items":{"type":"object"}}},"required":["action"]}"""
                    )
                )
            }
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
