package com.lityum.ai.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipInputStream

class ModuleRepository(private val context: Context) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val lock = Any()
    private val modulesRoot = File(context.filesDir, "modules").apply { mkdirs() }
    private val outputsRoot = File(context.filesDir, "module_outputs").apply { mkdirs() }
    private val indexFile = File(context.filesDir, "modules_index.json")

    private val _modules = MutableStateFlow(loadIndex())
    val modules: StateFlow<List<InstalledModule>> = _modules.asStateFlow()

    fun enabledModules(): List<InstalledModule> = _modules.value.filter { it.enabled }

    fun findById(id: String): InstalledModule? =
        _modules.value.firstOrNull { it.manifest.id.equals(id.trim(), ignoreCase = true) }

    fun importFromZipUri(uri: Uri): Result<InstalledModule> {
        synchronized(lock) {
            val stagingDir = File(modulesRoot, "_staging_${UUID.randomUUID().toString().take(8)}")
            stagingDir.mkdirs()
            try {
                val inputStream = context.contentResolver.openInputStream(uri)
                    ?: return Result.failure(IllegalArgumentException("Seçilen modül dosyası açılamadı."))

                var totalBytes = 0L
                var entryCount = 0
                inputStream.use { stream ->
                    ZipInputStream(stream).use { zis ->
                        var entry = zis.nextEntry
                        while (entry != null) {
                            if (!entry.isDirectory) {
                                entryCount += 1
                                if (entryCount > ModuleValidator.MAX_ARCHIVE_ENTRIES) {
                                    return Result.failure(IllegalArgumentException("Modül paketi en fazla ${ModuleValidator.MAX_ARCHIVE_ENTRIES} dosya içerebilir."))
                                }
                                val target = ModuleValidator.resolveSafeEntryPath(stagingDir, entry.name)
                                    ?: return Result.failure(IllegalArgumentException("Güvensiz arşiv yolu engellendi: ${entry.name}"))
                                target.parentFile?.mkdirs()
                                FileOutputStream(target).use { out ->
                                    val buf = ByteArray(8192)
                                    while (true) {
                                        val read = zis.read(buf)
                                        if (read <= 0) break
                                        totalBytes += read
                                        if (totalBytes > ModuleValidator.MAX_ARCHIVE_BYTES) {
                                            return Result.failure(IllegalArgumentException("Modül paketi açıldığında 10 MB sınırını aşıyor."))
                                        }
                                        out.write(buf, 0, read)
                                    }
                                }
                            }
                            zis.closeEntry()
                            entry = zis.nextEntry
                        }
                    }
                }

                if (entryCount == 0) {
                    return Result.failure(IllegalArgumentException("Geçerli bir .lityum-mod / .zip arşivi değil."))
                }

                val manifestFile = File(stagingDir, "manifest.json")
                if (!manifestFile.exists()) {
                    return Result.failure(IllegalArgumentException("Paket kökünde manifest.json bulunamadı."))
                }
                val manifest = ModuleValidator.parseAndValidateManifest(manifestFile.readText(Charsets.UTF_8))
                    .getOrElse { return Result.failure(it) }

                val entryFile = ModuleValidator.resolveSafeEntryPath(stagingDir, manifest.entry)
                if (entryFile == null || !entryFile.exists()) {
                    return Result.failure(IllegalArgumentException("Giriş dosyası bulunamadı: ${manifest.entry}"))
                }
                manifest.wasmFile?.let { wasmRel ->
                    val wasmTarget = ModuleValidator.resolveSafeEntryPath(stagingDir, wasmRel)
                    if (wasmTarget == null || !wasmTarget.exists()) {
                        return Result.failure(IllegalArgumentException("WASM dosyası bulunamadı: $wasmRel"))
                    }
                }

                val finalDir = File(modulesRoot, manifest.id)
                if (finalDir.exists()) finalDir.deleteRecursively()
                if (!stagingDir.renameTo(finalDir)) {
                    stagingDir.copyRecursively(finalDir, overwrite = true)
                    stagingDir.deleteRecursively()
                }

                val installed = InstalledModule(
                    manifest = manifest,
                    enabled = true,
                    installedAtMs = System.currentTimeMillis(),
                    sizeBytes = totalBytes
                )
                val updated = _modules.value.filterNot { it.manifest.id == manifest.id } + installed
                persistIndex(updated.sortedBy { it.manifest.name.lowercase() })
                return Result.success(installed)
            } catch (e: Exception) {
                return Result.failure(IllegalArgumentException("Modül içe aktarma hatası: ${e.message}"))
            } finally {
                if (stagingDir.exists()) stagingDir.deleteRecursively()
            }
        }
    }

    fun setEnabled(id: String, enabled: Boolean) {
        synchronized(lock) {
            val updated = _modules.value.map {
                if (it.manifest.id == id) it.copy(enabled = enabled) else it
            }
            persistIndex(updated)
        }
    }

    fun delete(id: String) {
        synchronized(lock) {
            File(modulesRoot, id).deleteRecursively()
            val updated = _modules.value.filterNot { it.manifest.id == id }
            persistIndex(updated)
        }
    }

    fun readEntryScript(module: InstalledModule): String? {
        val dir = File(modulesRoot, module.manifest.id)
        val file = ModuleValidator.resolveSafeEntryPath(dir, module.manifest.entry) ?: return null
        return if (file.exists() && file.isFile) file.readText(Charsets.UTF_8) else null
    }

    fun readWasmBytes(module: InstalledModule): ByteArray? {
        val wasmRel = module.manifest.wasmFile ?: return null
        val dir = File(modulesRoot, module.manifest.id)
        val file = ModuleValidator.resolveSafeEntryPath(dir, wasmRel) ?: return null
        return if (file.exists() && file.isFile) file.readBytes() else null
    }

    fun saveLargeOutput(moduleId: String, content: String): File {
        val file = File(outputsRoot, "${moduleId}_${System.currentTimeMillis()}.txt")
        file.writeText(content, Charsets.UTF_8)
        return file
    }

    private fun loadIndex(): List<InstalledModule> {
        if (!indexFile.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<InstalledModule>>(indexFile.readText(Charsets.UTF_8))
        }.getOrDefault(emptyList())
    }

    private fun persistIndex(list: List<InstalledModule>) {
        val tmp = File(indexFile.parentFile, "${indexFile.name}.tmp")
        tmp.writeText(json.encodeToString(list), Charsets.UTF_8)
        if (!tmp.renameTo(indexFile)) {
            indexFile.writeText(json.encodeToString(list), Charsets.UTF_8)
            tmp.delete()
        }
        _modules.value = list
    }
}
