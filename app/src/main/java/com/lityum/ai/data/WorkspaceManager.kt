package com.lityum.ai.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.util.Locale
import java.util.UUID

class WorkspaceManager(private val workspacesRoot: File) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Any()
    private val indexFile = File(workspacesRoot, "_workspaces.json")
    private val _workspaces = MutableStateFlow<List<WorkspaceInfo>>(emptyList())
    val workspaces: StateFlow<List<WorkspaceInfo>> = _workspaces.asStateFlow()
    private val _fileCounts = MutableStateFlow<Map<String, Int>>(emptyMap())
    val fileCounts: StateFlow<Map<String, Int>> = _fileCounts.asStateFlow()

    init {
        workspacesRoot.mkdirs()
        synchronized(lock) {
            val loaded = loadIndexLocked()
            _workspaces.value = loaded
            _fileCounts.value = loaded.associate { it.id to countFilesLocked(it.id) }
        }
    }

    fun listWorkspaces(): List<WorkspaceInfo> = _workspaces.value
    fun fileCount(workspaceId: String): Int = _fileCounts.value[sanitizeId(workspaceId)] ?: 0
    fun hasFiles(workspaceId: String): Boolean = fileCount(workspaceId) > 0

    fun ensureWorkspace(workspaceId: String?, defaultName: String = "Varsayılan Proje"): WorkspaceInfo =
        synchronized(lock) {
            val cleanId = workspaceId?.let(::sanitizeId)
            val existing = if (cleanId != null) _workspaces.value.firstOrNull { it.id == cleanId } else null
            if (existing != null) {
                filesDirFor(existing.id).mkdirs()
                if (existing.id !in _fileCounts.value) refreshFileCountLocked(existing.id)
                return existing
            }
            val id = cleanId ?: DEFAULT_WORKSPACE_ID
            val now = System.currentTimeMillis()
            val info = WorkspaceInfo(id = id, name = defaultName.trim().ifBlank { "Proje" }, createdAtMs = now, updatedAtMs = now)
            filesDirFor(id).mkdirs()
            snapshotsDirFor(id).mkdirs()
            persistIndexLocked((_workspaces.value.filterNot { it.id == id } + info).sortedByDescending { it.updatedAtMs })
            refreshFileCountLocked(id)
            info
        }

    fun createWorkspace(name: String): WorkspaceInfo = synchronized(lock) {
        val slug = MemoryQuerySanitizer.normalizeTopicKey(name).take(24)
        val id = "${slug}_${UUID.randomUUID().toString().take(6)}"
        val now = System.currentTimeMillis()
        val info = WorkspaceInfo(id = id, name = name.trim().ifBlank { "Yeni Proje" }, createdAtMs = now, updatedAtMs = now)
        filesDirFor(id).mkdirs()
        snapshotsDirFor(id).mkdirs()
        persistIndexLocked(listOf(info) + _workspaces.value)
        _fileCounts.value = _fileCounts.value + (id to 0)
        info
    }

    fun deleteWorkspace(workspaceId: String): Boolean = synchronized(lock) {
        val id = sanitizeId(workspaceId)
        val dir = File(workspacesRoot, id)
        if (dir.exists()) dir.deleteRecursively()
        val updated = _workspaces.value.filterNot { it.id == id }
        val existed = updated.size != _workspaces.value.size
        if (existed) persistIndexLocked(updated)
        _fileCounts.value = _fileCounts.value - id
        existed
    }

    fun listFiles(workspaceId: String, maxDepth: Int = 5): List<WorkspaceFileEntry> = synchronized(lock) {
        val root = filesDirFor(ensureWorkspace(workspaceId).id)
        val entries = mutableListOf<WorkspaceFileEntry>()
        fun walk(dir: File, depth: Int) {
            if (depth > maxDepth) return
            val children = dir.listFiles()?.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase(Locale.ROOT) })) ?: return
            for (child in children) {
                val rel = child.relativeTo(root).path.replace(File.separatorChar, '/')
                if (child.isDirectory) {
                    entries.add(WorkspaceFileEntry(rel, true, 0L, 0))
                    walk(child, depth + 1)
                } else {
                    val lines = if (child.length() <= MAX_COUNT_BYTES) countLines(child) else -1
                    entries.add(WorkspaceFileEntry(rel, false, child.length(), lines))
                }
            }
        }
        walk(root, 1)
        entries
    }

    fun readFile(workspaceId: String, relativePath: String): Result<String> = synchronized(lock) {
        val target = resolveSafeFile(workspaceId, relativePath) ?: return Result.failure(SecurityException("Geçersiz dosya yolu: $relativePath"))
        if (!target.exists() || !target.isFile) return Result.failure(NoSuchElementException("Dosya bulunamadı: $relativePath"))
        if (target.length() > MAX_FILE_BYTES) return Result.failure(IllegalArgumentException("Dosya çok büyük (${target.length()} bayt)."))
        Result.success(target.readText(Charsets.UTF_8))
    }

    fun readLines(workspaceId: String, relativePath: String, startLine: Int = 1, endLine: Int = 120): Result<String> {
        val content = readFile(workspaceId, relativePath).getOrElse { return Result.failure(it) }
        val lines = content.replace("\r\n", "\n").split("\n")
        val from = startLine.coerceIn(1, lines.size.coerceAtLeast(1))
        val to = endLine.coerceIn(from, minOf(lines.size.coerceAtLeast(1), from + MAX_READ_LINES - 1))
        val header = "$relativePath (satır $from-$to / toplam ${lines.size})"
        val body = if (lines.isEmpty()) "" else (from..to).joinToString("\n") { ln -> "$ln: ${lines[ln - 1]}" }
        return Result.success("$header\n$body")
    }

    fun writeFile(workspaceId: String, relativePath: String, content: String): Result<WorkspaceSnapshot?> = synchronized(lock) {
        val info = ensureWorkspace(workspaceId)
        val target = resolveSafeFile(info.id, relativePath) ?: return Result.failure(SecurityException("Geçersiz dosya yolu: $relativePath"))
        if (content.toByteArray(Charsets.UTF_8).size > MAX_FILE_BYTES) {
            return Result.failure(IllegalArgumentException("İçerik 1 MB sınırını aşıyor."))
        }
        val snap = if (target.exists() && target.isFile) createSnapshotLocked(info.id, "write:$relativePath", relativePath) else null
        target.parentFile?.mkdirs()
        writeAtomic(target, content)
        touchWorkspaceLocked(info.id)
        refreshFileCountLocked(info.id)
        Result.success(snap)
    }

    fun patchFile(workspaceId: String, relativePath: String, patch: String): PatchResult = synchronized(lock) {
        val info = ensureWorkspace(workspaceId)
        val target = resolveSafeFile(info.id, relativePath)
            ?: return PatchResult(ok = false, error = "Geçersiz dosya yolu: $relativePath")
        if (!target.exists() || !target.isFile) {
            return PatchResult(ok = false, error = "Dosya bulunamadı: $relativePath")
        }
        val orig = target.readText(Charsets.UTF_8)
        val patchRes = WorkspacePatcher.applyPatch(orig, patch, relativePath)
        if (!patchRes.ok) return patchRes
        createSnapshotLocked(info.id, "patch:$relativePath", relativePath)
        writeAtomic(target, patchRes.updatedContent)
        touchWorkspaceLocked(info.id)
        patchRes
    }

    fun deleteFile(workspaceId: String, relativePath: String): Result<WorkspaceSnapshot?> = synchronized(lock) {
        val info = ensureWorkspace(workspaceId)
        val target = resolveSafeFile(info.id, relativePath) ?: return Result.failure(SecurityException("Geçersiz dosya yolu: $relativePath"))
        if (!target.exists() || !target.isFile) return Result.failure(NoSuchElementException("Dosya bulunamadı: $relativePath"))
        val snap = createSnapshotLocked(info.id, "delete:$relativePath", relativePath)
        target.delete()
        touchWorkspaceLocked(info.id)
        refreshFileCountLocked(info.id)
        Result.success(snap)
    }

    fun grepFiles(workspaceId: String, pattern: String, maxMatches: Int = 40): List<GrepMatch> = synchronized(lock) {
        if (pattern.isBlank()) return emptyList()
        val regex = runCatching { Regex(pattern, RegexOption.IGNORE_CASE) }.getOrNull()
        val root = filesDirFor(ensureWorkspace(workspaceId).id)
        val out = mutableListOf<GrepMatch>()
        root.walkTopDown().filter { it.isFile && it.length() <= MAX_COUNT_BYTES }.forEach { file ->
            if (out.size >= maxMatches) return@forEach
            val rel = file.relativeTo(root).path.replace(File.separatorChar, '/')
            file.useLines(Charsets.UTF_8) { seq ->
                seq.forEachIndexed { idx, line ->
                    if (out.size >= maxMatches) return@forEachIndexed
                    val hit = regex?.containsMatchIn(line) ?: line.contains(pattern, ignoreCase = true)
                    if (hit) out.add(GrepMatch(rel, idx + 1, line.trim().take(160)))
                }
            }
        }
        out
    }

    fun symbolMap(workspaceId: String, relativePath: String? = null): List<SymbolEntry> = synchronized(lock) {
        val root = filesDirFor(ensureWorkspace(workspaceId).id)
        if (!relativePath.isNullOrBlank()) {
            val f = resolveSafeFile(workspaceId, relativePath) ?: return emptyList()
            if (!f.exists() || !f.isFile) return emptyList()
            return WorkspaceSymbolExtractor.extract(relativePath, f.readText(Charsets.UTF_8))
        }
        val out = mutableListOf<SymbolEntry>()
        root.walkTopDown().filter { it.isFile && it.length() <= MAX_COUNT_BYTES }.sortedBy { it.path }.forEach { f ->
            if (out.size >= 160) return@forEach
            val rel = f.relativeTo(root).path.replace(File.separatorChar, '/')
            out.addAll(WorkspaceSymbolExtractor.extract(rel, f.readText(Charsets.UTF_8), maxSymbols = 24))
        }
        out
    }

    fun createSnapshot(workspaceId: String, label: String = "manual"): WorkspaceSnapshot = synchronized(lock) {
        createSnapshotLocked(ensureWorkspace(workspaceId).id, label, null)
    }

    fun listSnapshots(workspaceId: String): List<WorkspaceSnapshot> = synchronized(lock) {
        val snapsRoot = snapshotsDirFor(ensureWorkspace(workspaceId).id)
        snapsRoot.listFiles()?.filter { it.isDirectory }?.mapNotNull { dir ->
            val meta = File(dir, "_meta.json")
            if (!meta.exists()) null
            else runCatching { json.decodeFromString<WorkspaceSnapshot>(meta.readText(Charsets.UTF_8)) }.getOrNull()
        }?.sortedByDescending { it.createdAtMs }.orEmpty()
    }

    fun rollbackSnapshot(workspaceId: String, snapshotId: String): Result<Int> = synchronized(lock) {
        val info = ensureWorkspace(workspaceId)
        val snapDir = File(snapshotsDirFor(info.id), sanitizeId(snapshotId))
        val snapFiles = File(snapDir, "files")
        if (!snapFiles.exists() || !snapFiles.isDirectory) {
            return Result.failure(NoSuchElementException("Snapshot bulunamadı: $snapshotId"))
        }
        createSnapshotLocked(info.id, "before_rollback", null)
        val liveRoot = filesDirFor(info.id)
        liveRoot.deleteRecursively()
        liveRoot.mkdirs()
        var restored = 0
        snapFiles.walkTopDown().filter { it.isFile }.forEach { f ->
            val rel = f.relativeTo(snapFiles).path
            val dest = File(liveRoot, rel)
            dest.parentFile?.mkdirs()
            f.copyTo(dest, overwrite = true)
            restored++
        }
        touchWorkspaceLocked(info.id)
        _fileCounts.value = _fileCounts.value + (info.id to restored)
        Result.success(restored)
    }

    fun diffAgainstSnapshot(workspaceId: String, snapshotId: String, relativePath: String? = null): String = synchronized(lock) {
        val info = ensureWorkspace(workspaceId)
        val snapFiles = File(File(snapshotsDirFor(info.id), sanitizeId(snapshotId)), "files")
        val liveRoot = filesDirFor(info.id)
        if (!snapFiles.exists()) return "Hata: Snapshot bulunamadı ($snapshotId)."
        val relPaths = if (!relativePath.isNullOrBlank()) {
            listOf(relativePath)
        } else {
            val a = snapFiles.walkTopDown().filter { it.isFile }.map { it.relativeTo(snapFiles).path.replace(File.separatorChar, '/') }.toSet()
            val b = liveRoot.walkTopDown().filter { it.isFile }.map { it.relativeTo(liveRoot).path.replace(File.separatorChar, '/') }.toSet()
            (a + b).sorted()
        }
        val sb = StringBuilder()
        relPaths.forEach { rel ->
            val oldFile = resolveInside(snapFiles, rel) ?: return@forEach
            val newFile = resolveInside(liveRoot, rel) ?: return@forEach
            val oldText = if (oldFile.exists()) oldFile.readText(Charsets.UTF_8) else ""
            val newText = if (newFile.exists()) newFile.readText(Charsets.UTF_8) else ""
            if (oldText != newText) {
                val diff = WorkspacePatcher.generateUnifiedDiff(oldText, newText, rel)
                if (diff.isNotBlank()) sb.appendLine(diff).appendLine()
            }
        }
        sb.toString().trim().ifBlank { "Fark yok." }
    }

    fun exportZip(workspaceId: String, destFile: File): Result<File> = synchronized(lock) {
        WorkspaceArchiveHelper.exportDirectoryToZip(filesDirFor(ensureWorkspace(workspaceId).id), destFile)
    }

    fun importZip(workspaceId: String, stream: InputStream): Result<Int> = synchronized(lock) {
        val id = ensureWorkspace(workspaceId).id
        WorkspaceArchiveHelper.importZipIntoDirectory(filesDirFor(id), stream, ::resolveInside)
            .onSuccess { touchWorkspaceLocked(id) }
            .also { refreshFileCountLocked(id) }
    }

    fun recentFilePaths(workspaceId: String, limit: Int = 15): List<String> =
        listFiles(workspaceId, maxDepth = 4).filterNot { it.isDirectory }.take(limit).map { it.relativePath }

    private fun createSnapshotLocked(workspaceId: String, label: String, targetPath: String?): WorkspaceSnapshot {
        val snapsRoot = snapshotsDirFor(workspaceId).apply { mkdirs() }
        val snapId = "s_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}"
        val snapDir = File(snapsRoot, snapId).apply { mkdirs() }
        val dstFiles = File(snapDir, "files").apply { mkdirs() }
        val liveRoot = filesDirFor(workspaceId)
        var count = 0
        liveRoot.walkTopDown().filter { it.isFile }.forEach { f ->
            val rel = f.relativeTo(liveRoot).path
            val dest = File(dstFiles, rel)
            dest.parentFile?.mkdirs()
            f.copyTo(dest, overwrite = true)
            count++
        }
        val meta = WorkspaceSnapshot(snapId, label.take(60), System.currentTimeMillis(), count, targetPath)
        writeAtomic(File(snapDir, "_meta.json"), json.encodeToString(meta))
        val dirs = snapsRoot.listFiles()?.filter { it.isDirectory }?.sortedByDescending { it.name }.orEmpty()
        dirs.drop(MAX_SNAPSHOTS).forEach { it.deleteRecursively() }
        return meta
    }

    private fun resolveSafeFile(workspaceId: String, relPath: String): File? =
        resolveInside(filesDirFor(ensureWorkspace(workspaceId).id), relPath)

    private fun resolveInside(root: File, rawRel: String): File? {
        val cleaned = rawRel.replace('\\', '/').trim().removePrefix("./")
        if (cleaned.isEmpty() || cleaned.startsWith("/") || cleaned.startsWith(".snapshots")) return null
        val rootCanon = root.canonicalFile
        val candidate = File(rootCanon, cleaned).canonicalFile
        return candidate.takeIf { it.path.startsWith(rootCanon.path + File.separator) }
    }

    private fun filesDirFor(id: String) = File(File(workspacesRoot, id), "files")
    private fun snapshotsDirFor(id: String) = File(File(workspacesRoot, id), ".snapshots")
    private fun sanitizeId(raw: String) = raw.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(40).ifBlank { DEFAULT_WORKSPACE_ID }
    private fun countFilesLocked(id: String): Int = filesDirFor(id).takeIf { it.exists() }?.walkTopDown()?.count { it.isFile } ?: 0
    private fun refreshFileCountLocked(id: String) { _fileCounts.value = _fileCounts.value + (id to countFilesLocked(id)) }
    private fun countLines(file: File): Int = runCatching { file.useLines(Charsets.UTF_8) { it.count() } }.getOrDefault(0)
    private fun writeAtomic(file: File, content: String) {
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(content, Charsets.UTF_8)
        if (!tmp.renameTo(file)) { file.writeText(content, Charsets.UTF_8); tmp.delete() }
    }
    private fun loadIndexLocked(): List<WorkspaceInfo> = if (!indexFile.exists()) emptyList() else
        runCatching { json.decodeFromString<List<WorkspaceInfo>>(indexFile.readText(Charsets.UTF_8)) }.getOrDefault(emptyList())
    private fun persistIndexLocked(list: List<WorkspaceInfo>) {
        writeAtomic(indexFile, json.encodeToString(list)); _workspaces.value = list
    }
    private fun touchWorkspaceLocked(id: String) {
        val now = System.currentTimeMillis()
        persistIndexLocked(_workspaces.value.map { if (it.id == id) it.copy(updatedAtMs = now) else it }.sortedByDescending { it.updatedAtMs })
    }

    companion object {
        const val DEFAULT_WORKSPACE_ID = "default"
        private const val MAX_FILE_BYTES = 1_048_576L
        private const val MAX_COUNT_BYTES = 512_000L
        private const val MAX_READ_LINES = 250
        private const val MAX_SNAPSHOTS = 18
    }
}
