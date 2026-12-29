package com.lityum.ai.tools.workspace

import com.lityum.ai.ai.AgentExecutionContext
import com.lityum.ai.ai.JsonSafe
import com.lityum.ai.ai.int
import com.lityum.ai.ai.str
import com.lityum.ai.data.WorkspaceManager
import com.lityum.ai.data.WorkspaceSymbolExtractor
import com.lityum.ai.data.WorkspaceVerifier
import com.lityum.ai.tools.LityumTool
import com.lityum.ai.tools.ToolExecutionResult
import com.lityum.ai.tools.modules.ModuleSandboxRunner
import kotlin.coroutines.coroutineContext
import java.util.Locale

class WorkspaceTool(
    private val workspaceManager: WorkspaceManager,
    private val workspaceVerifier: WorkspaceVerifier,
    private val sandboxRunner: ModuleSandboxRunner? = null,
    private val activeWorkspaceId: () -> String
) : LityumTool {

    override val name: String = "workspace_tool"
    override val oneLineSummary: String =
        "Manage isolated local project files with line-range reads, SEARCH/REPLACE or unified diff patches, grep, symbol map, snapshots/rollback, and JS verification."

    override val detailedGuide: String = """Tool: workspace_tool
Local-first isolated workspace under filesDir/workspaces/<id>/. Every write/patch/delete takes an automatic snapshot first.
Token-saving discipline: call symbol_map or grep_files first, then read_lines(path, start_line, end_line) instead of reading entire files. Prefer patch_file over write_file for edits.
Actions:
- list_files (max_depth?)
- read_lines (path, start_line=1, end_line=120)
- write_file (path, content)
- patch_file (path, patch using <<<<<<< SEARCH ... ======= ... >>>>>>> REPLACE OR unified diff @@ ... @@)
- grep_files (pattern)
- symbol_map (path? — omit for whole project outline)
- snapshot (label?), list_snapshots, diff_snapshot (snapshot_id, path?), rollback (snapshot_id)
- delete_file (path)
- verify_js (path? or content?, input_json? — zero-token local V8 verification)"""

    override suspend fun execute(argumentsJson: String): ToolExecutionResult {
        val obj = JsonSafe.parseObjectOrNull(argumentsJson)
            ?: return err("Geçersiz JSON parametreleri.")
        val action = obj.str("action")?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val pinnedWsId = coroutineContext[AgentExecutionContext]?.workspaceId?.takeIf { it.isNotBlank() }
        val wsId = workspaceManager.ensureWorkspace(pinnedWsId ?: activeWorkspaceId()).id

        return when (action) {
            "list_files" -> handleListFiles(wsId, (obj.int("max_depth") ?: 5).coerceIn(1, 8))
            "read_lines" -> handleReadLines(wsId, obj.str("path").orEmpty(), obj.int("start_line") ?: 1, obj.int("end_line") ?: 120)
            "write_file" -> handleWriteFile(wsId, obj.str("path").orEmpty(), obj.str("content").orEmpty())
            "patch_file" -> handlePatchFile(wsId, obj.str("path").orEmpty(), obj.str("patch").orEmpty())
            "grep_files" -> handleGrep(wsId, obj.str("pattern").orEmpty())
            "symbol_map" -> handleSymbolMap(wsId, obj.str("path"))
            "snapshot" -> {
                val snap = workspaceManager.createSnapshot(wsId, obj.str("label")?.ifBlank { "manual" } ?: "manual")
                ok("Snapshot oluşturuldu: ${snap.id} (${snap.fileCount} dosya, etiket=${snap.label})")
            }
            "list_snapshots" -> handleListSnapshots(wsId)
            "diff_snapshot" -> {
                val snapId = obj.str("snapshot_id").orEmpty()
                if (snapId.isBlank()) return err("diff_snapshot için snapshot_id gerekli.")
                ok(cap(workspaceManager.diffAgainstSnapshot(wsId, snapId, obj.str("path"))))
            }
            "rollback" -> {
                val snapId = obj.str("snapshot_id").orEmpty()
                if (snapId.isBlank()) return err("rollback için snapshot_id gerekli.")
                workspaceManager.rollbackSnapshot(wsId, snapId).fold(
                    onSuccess = { n -> ok("Snapshot $snapId geri yüklendi ($n dosya). Önceki durum otomatik yedeklendi.") },
                    onFailure = { e -> err(e.message ?: "Geri alma başarısız.") }
                )
            }
            "delete_file" -> {
                val path = obj.str("path").orEmpty()
                if (path.isBlank()) return err("delete_file için path gerekli.")
                workspaceManager.deleteFile(wsId, path).fold(
                    onSuccess = { snap -> ok("Silindi: $path (snapshot=${snap?.id ?: "yok"})") },
                    onFailure = { e -> err(e.message ?: "Silme başarısız.") }
                )
            }
            "verify_js" -> handleVerifyJs(wsId, obj.str("path"), obj.str("content"), obj.str("input_json") ?: "{}")
            else -> err("Geçersiz action '$action'.")
        }
    }

    private fun handleListFiles(wsId: String, maxDepth: Int): ToolExecutionResult {
        val entries = workspaceManager.listFiles(wsId, maxDepth)
        if (entries.isEmpty()) return ok("Çalışma alanı ($wsId) boş.")
        val text = buildString {
            appendLine("Çalışma alanı: $wsId (${entries.count { !it.isDirectory }} dosya)")
            entries.take(120).forEach { e ->
                if (e.isDirectory) appendLine("[D] ${e.relativePath}/")
                else appendLine("- ${e.relativePath} (${e.sizeBytes}B, ${if (e.lineCount >= 0) "${e.lineCount} satır" else "?"})")
            }
        }.trimEnd()
        return ok(cap(text))
    }

    private fun handleReadLines(wsId: String, path: String, start: Int, end: Int): ToolExecutionResult {
        if (path.isBlank()) return err("read_lines için path gerekli.")
        return workspaceManager.readLines(wsId, path, start, end).fold(
            onSuccess = { ok(cap(it)) },
            onFailure = { err(it.message ?: "Dosya okunamadı.") }
        )
    }

    private fun handleWriteFile(wsId: String, path: String, content: String): ToolExecutionResult {
        if (path.isBlank()) return err("write_file için path gerekli.")
        return workspaceManager.writeFile(wsId, path, content).fold(
            onSuccess = { snap ->
                val lineCount = content.replace("\r\n", "\n").split("\n").size
                val snapNote = snap?.let { ", oto-snapshot=${it.id}" }.orEmpty()
                ok("Yazıldı: $path ($lineCount satır$snapNote)")
            },
            onFailure = { err(it.message ?: "Dosya yazılamadı.") }
        )
    }

    private fun handlePatchFile(wsId: String, path: String, patch: String): ToolExecutionResult {
        if (path.isBlank() || patch.isBlank()) return err("patch_file için path ve patch gerekli.")
        val res = workspaceManager.patchFile(wsId, path, patch)
        if (!res.ok) return err(res.error ?: "Patch uygulanamadı.")
        return ok(cap("${res.summary} ($path)\n${res.diffText}"))
    }

    private fun handleGrep(wsId: String, pattern: String): ToolExecutionResult {
        if (pattern.isBlank()) return err("grep_files için pattern gerekli.")
        val hits = workspaceManager.grepFiles(wsId, pattern)
        if (hits.isEmpty()) return ok("'$pattern' için eşleşme yok.")
        val text = hits.joinToString("\n") { "${it.relativePath}:${it.lineNumber}: ${it.lineText}" }
        return ok(cap(text))
    }

    private fun handleSymbolMap(wsId: String, path: String?): ToolExecutionResult {
        val symbols = workspaceManager.symbolMap(wsId, path?.takeIf { it.isNotBlank() })
        return ok(cap(WorkspaceSymbolExtractor.formatCompactOutline(symbols)))
    }

    private fun handleListSnapshots(wsId: String): ToolExecutionResult {
        val snaps = workspaceManager.listSnapshots(wsId)
        if (snaps.isEmpty()) return ok("Kayıtlı snapshot yok.")
        return ok(snaps.joinToString("\n") { "- ${it.id} | ${it.label} (${it.fileCount} dosya)" })
    }

    private suspend fun handleVerifyJs(wsId: String, path: String?, inlineCode: String?, inputJson: String): ToolExecutionResult {
        val runner = sandboxRunner
        if (!inlineCode.isNullOrBlank() && runner != null) {
            val res = runner.evaluateVerificationScript(inlineCode, inputJson)
            return if (res.ok) ok("[V8 verify ${res.durationMs}ms]\n${res.output}")
            else err(res.output)
        }
        if (!path.isNullOrBlank() && runner != null) {
            val script = workspaceManager.readFile(wsId, path).getOrElse { return err(it.message ?: "Dosya okunamadı.") }
            val res = runner.evaluateVerificationScript(script, inputJson)
            return if (res.ok) ok("[V8 verify $path ${res.durationMs}ms]\n${res.output}")
            else err(res.output)
        }
        val report = workspaceVerifier.verifyWorkspace(wsId, listOfNotNull(path?.takeIf { it.isNotBlank() }))
        val details = report.issues.joinToString("\n") { "- ${it.path}: ${it.message}" }
        return ToolExecutionResult("", name, cap("${report.summary}\n$details".trim()), isError = !report.ok)
    }

    private fun cap(text: String): String =
        if (text.length <= MAX_OUTPUT_CHARS) text else text.take(MAX_OUTPUT_CHARS) + "\n...[kırpıldı]"

    private fun ok(text: String) = ToolExecutionResult("", name, text, isError = false)
    private fun err(text: String) = ToolExecutionResult("", name, "Hata: $text", isError = true)

    private companion object {
        const val MAX_OUTPUT_CHARS = 4_200
    }
}
