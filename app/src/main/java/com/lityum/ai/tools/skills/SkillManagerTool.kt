package com.lityum.ai.tools.skills

import com.lityum.ai.data.LityumSkill
import com.lityum.ai.data.SkillInvocationMode
import com.lityum.ai.data.SkillRepository
import com.lityum.ai.tools.LityumTool
import com.lityum.ai.tools.ToolExecutionResult
import com.lityum.ai.ai.JsonSafe
import com.lityum.ai.ai.bool
import com.lityum.ai.ai.str

class SkillManagerTool(
    private val skillRepository: SkillRepository
) : LityumTool {
    override val name: String = "manage_skills"
    override val oneLineSummary: String =
        "Read enabled skill instructions on demand, or create/update/toggle/delete skills ONLY when the user explicitly requests it."

    override val detailedGuide: String = """Tool: manage_skills
Manages Lityum AI reusable skills (persisted locally on the device).
Usage discipline:
(a) Before tackling complex or domain-specific tasks, call action="read" for any relevant enabled skill listed in [Runtime Context] to follow its full instructions.
(b) Call create, update, toggle, or delete ONLY when the user explicitly asks to add, customize, edit, enable/disable, or remove a skill. Never modify skills unprompted.

Parameters (JSON):
- action (required, string): One of "list", "read", "create", "update", "toggle", "delete".
- id (string): Skill slug (^[a-z0-9-]+$). Required for create/update/toggle/delete; for read you may pass id or name.
- name (string): Display name (max 60 chars). Required for create; optional for update.
- description (string): 1-line summary (max 180 chars). Required for create; optional for update.
- instructions (string): Full markdown/text guidance (max 4000 chars). Required for create; optional for update.
- enabled (boolean): Optional for create (default true) and update; required for toggle.
- invocation_mode (string): Optional "MODEL_AUTO" (model may auto-load + user can invoke via /id) or "SLASH_ONLY" (user triggers explicitly via /id only, zero prompt token cost)."""

    override suspend fun execute(argumentsJson: String): ToolExecutionResult {
        val obj = JsonSafe.parseObjectOrNull(argumentsJson)
            ?: return error("Geçersiz JSON parametreleri.")

        val action = obj.str("action")?.trim()?.lowercase().orEmpty()
        if (action.isEmpty()) {
            return error("action parametresi gerekli (list, read, create, update, toggle, delete).")
        }

        val modeRaw = obj.str("invocation_mode")
        val parsedMode = parseMode(modeRaw)
        if (modeRaw != null && parsedMode == null) {
            return error("Geçersiz invocation_mode: '$modeRaw'. Kullanılabilir: MODEL_AUTO, SLASH_ONLY.")
        }

        return when (action) {
            "list" -> handleList()
            "read" -> handleRead(obj.str("id"), obj.str("name"))
            "create" -> handleCreate(
                id = obj.str("id").orEmpty(),
                name = obj.str("name").orEmpty(),
                description = obj.str("description").orEmpty(),
                instructions = obj.str("instructions").orEmpty(),
                enabled = obj.bool("enabled") ?: true,
                invocationMode = parsedMode ?: SkillInvocationMode.MODEL_AUTO
            )
            "update" -> handleUpdate(
                id = obj.str("id").orEmpty(),
                name = obj.str("name"),
                description = obj.str("description"),
                instructions = obj.str("instructions"),
                enabled = obj.bool("enabled"),
                invocationMode = parsedMode
            )
            "toggle" -> handleToggle(
                id = obj.str("id").orEmpty(),
                enabled = obj.bool("enabled")
            )
            "delete" -> handleDelete(obj.str("id").orEmpty())
            else -> error("Bilinmeyen action: '$action'. Kullanılabilir: list, read, create, update, toggle, delete.")
        }
    }

    private fun parseMode(raw: String?): SkillInvocationMode? {
        if (raw.isNullOrBlank()) return null
        return when (raw.trim().uppercase()) {
            "MODEL_AUTO", "AUTO" -> SkillInvocationMode.MODEL_AUTO
            "SLASH_ONLY", "SLASH", "MANUAL" -> SkillInvocationMode.SLASH_ONLY
            else -> null
        }
    }

    private fun handleList(): ToolExecutionResult {
        val skills = skillRepository.list()
        if (skills.isEmpty()) return ok("Kayıtlı beceri yok.")
        val text = buildString {
            appendLine("Kayıtlı beceriler (${skills.size}):")
            skills.forEach { s ->
                val state = if (s.enabled) "aktif" else "kapalı"
                val kind = if (s.isBuiltIn) "yerleşik" else "özel"
                val mode = if (s.invocationMode == SkillInvocationMode.SLASH_ONLY) "sadece /${s.id}" else "otomatik + /${s.id}"
                appendLine("- /${s.id} | ${s.name} [$state, $kind, $mode]: ${s.description}")
            }
        }.trimEnd()
        return ok(text)
    }

    private fun handleRead(id: String?, name: String?): ToolExecutionResult {
        val lookup = id?.trim().takeUnless { it.isNullOrEmpty() } ?: name?.trim().orEmpty()
        if (lookup.isEmpty()) return error("read için id veya name parametresi gerekli.")
        val skill = skillRepository.find(lookup)
            ?: return error("'$lookup' ile eşleşen beceri bulunamadı.")
        return ok(formatSkillDetail(skill))
    }

    private fun handleCreate(
        id: String,
        name: String,
        description: String,
        instructions: String,
        enabled: Boolean,
        invocationMode: SkillInvocationMode
    ): ToolExecutionResult {
        if (name.isBlank() || description.isBlank() || instructions.isBlank()) {
            return error("create için name, description ve instructions alanları zorunludur.")
        }
        val cleanId = SkillRepository.slugify(id.ifBlank { name })
        if (skillRepository.find(cleanId) != null) {
            return error("'$cleanId' kimliğine sahip bir beceri zaten var. Güncellemek için action='update' kullan.")
        }
        val created = skillRepository.upsert(cleanId, name, description, instructions, enabled, invocationMode)
        return ok("Beceri oluşturuldu: /${created.id} (${created.name}, ${created.invocationMode.name}).")
    }

    private fun handleUpdate(
        id: String,
        name: String?,
        description: String?,
        instructions: String?,
        enabled: Boolean?,
        invocationMode: SkillInvocationMode?
    ): ToolExecutionResult {
        if (id.isBlank()) return error("update için id parametresi gerekli.")
        val existing = skillRepository.find(id)
            ?: return error("'$id' kimliğine sahip beceri bulunamadı.")
        val updated = skillRepository.upsert(
            id = existing.id,
            name = name ?: existing.name,
            description = description ?: existing.description,
            instructions = instructions ?: existing.instructions,
            enabled = enabled ?: existing.enabled,
            invocationMode = invocationMode ?: existing.invocationMode
        )
        return ok("Beceri güncellendi: /${updated.id} (${updated.name}, ${if (updated.enabled) "aktif" else "kapalı"}, ${updated.invocationMode.name}).")
    }

    private fun handleToggle(id: String, enabled: Boolean?): ToolExecutionResult {
        if (id.isBlank() || enabled == null) {
            return error("toggle için id ve enabled (true/false) parametreleri gerekli.")
        }
        val updated = skillRepository.setEnabled(id, enabled)
            ?: return error("'$id' kimliğine sahip beceri bulunamadı.")
        return ok("Beceri durumu güncellendi: /${updated.id} -> ${if (updated.enabled) "aktif" else "kapalı"}.")
    }

    private fun handleDelete(id: String): ToolExecutionResult {
        if (id.isBlank()) return error("delete için id parametresi gerekli.")
        val removed = skillRepository.delete(id)
        return if (removed) {
            ok("Beceri silindi: ${SkillRepository.slugify(id)}.")
        } else {
            error("'$id' kimliğine sahip beceri bulunamadı.")
        }
    }

    private fun formatSkillDetail(skill: LityumSkill): String = buildString {
        appendLine("Skill: ${skill.name} (/${skill.id})")
        appendLine("Status: ${if (skill.enabled) "enabled" else "disabled"} | Type: ${if (skill.isBuiltIn) "built-in" else "custom"} | Mode: ${skill.invocationMode.name}")
        appendLine("Description: ${skill.description}")
        appendLine("Instructions:")
        append(skill.instructions)
    }

    private fun ok(text: String) = ToolExecutionResult("", name, text, isError = false)
    private fun error(text: String) = ToolExecutionResult("", name, "Hata: $text", isError = true)
}
