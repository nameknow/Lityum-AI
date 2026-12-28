package com.lityum.ai.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.lityum.ai.data.AgentPhase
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
        modulesIndex: String = "",
        indexedDocsIndex: String = "",
        agentContextBlock: String = ""
    ): String {
        val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd z", Locale.US)
        val todayText = ZonedDateTime.now().format(formatter)
        val sb = StringBuilder()
        sb.append("[Context]\nDate: ").append(todayText)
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
        val trimmedDocs = indexedDocsIndex.trim()
        if (trimmedDocs.isNotEmpty()) {
            sb.append("\n[Indexed Docs]\n").append(trimmedDocs)
        }
        val trimmedMcp = mcpIndex.trim()
        if (trimmedMcp.isNotEmpty()) {
            sb.append("\nMCP:\n").append(trimmedMcp)
        }
        val trimmedModules = modulesIndex.trim()
        if (trimmedModules.isNotEmpty()) {
            sb.append("\n[Modules]\n").append(trimmedModules)
        }
        val trimmedAgent = agentContextBlock.trim()
        if (trimmedAgent.isNotEmpty()) {
            sb.append("\n").append(trimmedAgent)
        }
        return sb.toString()
    }

    /**
     * Layer-1 compact tool declarations in a strictly deterministic order so prompt caches stay warm.
     * In Agent PLAN phase, mutating tools (write/patch/delete/rollback, mcp_tool, manage_skills, generate_image)
     * are excluded from the declared schema for architectural isolation.
     */
    fun buildCompactToolSpecs(
        webSearchEnabled: Boolean = true,
        imageApiReady: Boolean = false,
        mcpEnabled: Boolean = false,
        modulesEnabled: Boolean = false,
        agentModeEnabled: Boolean = false,
        agentPhase: AgentPhase = AgentPhase.IDLE,
        workspaceAvailable: Boolean = false,
        docsIndexed: Boolean = false
    ): List<LlmToolSpec> {
        val isPlanPhase = agentModeEnabled && agentPhase == AgentPhase.PLAN
        val includeWorkspace = workspaceAvailable || agentModeEnabled
        val includeResearchBatch = agentModeEnabled || webSearchEnabled || docsIndexed
        val includeDocSearch = docsIndexed || agentModeEnabled
        val includeMcp = mcpEnabled && !isPlanPhase
        val includeSkills = !isPlanPhase
        val includeImage = imageApiReady && !isPlanPhase

        val guideTargets = buildList {
            if (agentModeEnabled) add("task_update")
            if (includeWorkspace) add("workspace_tool")
            if (includeDocSearch) add("doc_search")
            if (includeResearchBatch) add("research_batch")
            if (webSearchEnabled) add("web_search")
            add("memory_tool")
            if (modulesEnabled) add("module_tool")
            if (includeMcp) add("mcp_tool")
            if (includeSkills) add("manage_skills")
            if (includeImage) add("generate_image")
        }.joinToString(", ")

        return buildList {
            add(
                LlmToolSpec(
                    name = "load_tool_guide",
                    description = "Load full guide only when a tool's schema is unclear ($guideTargets).",
                    parametersSchemaJson = """{"type":"object","properties":{"tool_name":{"type":"string"}},"required":["tool_name"]}"""
                )
            )
            if (agentModeEnabled) {
                add(
                    LlmToolSpec(
                        name = "task_update",
                        description = "Manage agent plan and live task checklist (set_plan, update, list, request_verify).",
                        parametersSchemaJson = """{"type":"object","properties":{"action":{"type":"string"},"summary":{"type":"string"},"tasks":{"type":"array","items":{"type":"object"}},"id":{"type":"string"},"title":{"type":"string"},"status":{"type":"string"},"note":{"type":"string"}},"required":["action"]}"""
                    )
                )
            }
            if (includeWorkspace) {
                val wsDesc = if (isPlanPhase) {
                    "Read-only local workspace inspection (list_files, read_lines, grep_files, symbol_map, list_snapshots, diff_snapshot)."
                } else {
                    "Local workspace files (list_files, read_lines, write_file, patch_file, grep_files, symbol_map, snapshot, list_snapshots, diff_snapshot, rollback, delete_file, verify_js)."
                }
                val wsProps = if (isPlanPhase) {
                    """{"action":{"type":"string"},"path":{"type":"string"},"start_line":{"type":"integer"},"end_line":{"type":"integer"},"pattern":{"type":"string"},"snapshot_id":{"type":"string"},"max_depth":{"type":"integer"}}"""
                } else {
                    """{"action":{"type":"string"},"path":{"type":"string"},"content":{"type":"string"},"patch":{"type":"string"},"start_line":{"type":"integer"},"end_line":{"type":"integer"},"pattern":{"type":"string"},"label":{"type":"string"},"snapshot_id":{"type":"string"},"max_depth":{"type":"integer"},"input_json":{"type":"string"}}"""
                }
                add(
                    LlmToolSpec(
                        name = "workspace_tool",
                        description = wsDesc,
                        parametersSchemaJson = """{"type":"object","properties":$wsProps,"required":["action"]}"""
                    )
                )
            }
            if (includeDocSearch) {
                add(
                    LlmToolSpec(
                        name = "doc_search",
                        description = "Search or read lines/chunks from large attached docs indexed in FTS5.",
                        parametersSchemaJson = """{"type":"object","properties":{"action":{"type":"string"},"query":{"type":"string"},"doc_id":{"type":"string"},"chunk_index":{"type":"integer"},"start_line":{"type":"integer"},"end_line":{"type":"integer"},"limit":{"type":"integer"}},"required":["action"]}"""
                    )
                )
            }
            if (includeResearchBatch) {
                add(
                    LlmToolSpec(
                        name = "research_batch",
                        description = "Parallel read-only fan-out across web queries, URLs, FTS5 docs, memory, and read-only MCP inspection.",
                        parametersSchemaJson = """{"type":"object","properties":{"web_queries":{"type":"array","items":{"type":"string"}},"fetch_urls":{"type":"array","items":{"type":"string"}},"doc_queries":{"type":"array","items":{"type":"string"}},"memory_queries":{"type":"array","items":{"type":"string"}},"mcp_reads":{"type":"array","items":{"type":"object"}}}}"""
                    )
                )
            }
            if (webSearchEnabled) {
                add(
                    LlmToolSpec(
                        name = "web_search",
                        description = "Web search for live/unknown facts (1-3 queries).",
                        parametersSchemaJson = """{"type":"object","properties":{"queries":{"type":"array","items":{"type":"string"}},"fetch_urls":{"type":"array","items":{"type":"string"}}},"required":["queries"]}"""
                    )
                )
            }
            add(
                LlmToolSpec(
                    name = "memory_tool",
                    description = if (isPlanPhase) "Read-only memory lookup (search, read, list)." else "Search past chats/memory or save durable facts.",
                    parametersSchemaJson = if (isPlanPhase) {
                        """{"type":"object","properties":{"action":{"type":"string"},"query":{"type":"string"},"id":{"type":"string"},"topic_key":{"type":"string"},"level":{"type":"string"},"limit":{"type":"integer"}},"required":["action"]}"""
                    } else {
                        """{"type":"object","properties":{"action":{"type":"string"},"query":{"type":"string"},"id":{"type":"string"},"topic_key":{"type":"string"},"level":{"type":"string"},"title":{"type":"string"},"l0":{"type":"string"},"l1":{"type":"string"},"l2":{"type":"string"},"limit":{"type":"integer"}},"required":["action"]}"""
                    }
                )
            )
            if (modulesEnabled) {
                add(
                    LlmToolSpec(
                        name = "module_tool",
                        description = "On-device modules: describe(id) first if schema unknown, then run(id,params) or batch(calls:[{id,params}]).",
                        parametersSchemaJson = """{"type":"object","properties":{"action":{"type":"string"},"id":{"type":"string"},"params":{"type":"object"},"calls":{"type":"array","items":{"type":"object"}}},"required":["action"]}"""
                    )
                )
            }
            if (includeMcp) {
                add(
                    LlmToolSpec(
                        name = "mcp_tool",
                        description = "List, inspect, or call tools on configured MCP servers.",
                        parametersSchemaJson = """{"type":"object","properties":{"action":{"type":"string"},"server":{"type":"string"},"tool_name":{"type":"string"},"arguments":{"type":"object"}},"required":["action"]}"""
                    )
                )
            }
            if (includeSkills) {
                add(
                    LlmToolSpec(
                        name = "manage_skills",
                        description = "Read or manage skills on user request.",
                        parametersSchemaJson = """{"type":"object","properties":{"action":{"type":"string"},"id":{"type":"string"},"name":{"type":"string"},"description":{"type":"string"},"instructions":{"type":"string"},"enabled":{"type":"boolean"},"invocation_mode":{"type":"string"}},"required":["action"]}"""
                    )
                )
            }
            if (includeImage) {
                add(
                    LlmToolSpec(
                        name = "generate_image",
                        description = "Generate an image with the user's configured Image API.",
                        parametersSchemaJson = """{"type":"object","properties":{"prompt":{"type":"string"},"aspect_ratio":{"type":"string"}},"required":["prompt"]}"""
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
