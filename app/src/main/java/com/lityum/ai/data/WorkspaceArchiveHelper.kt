package com.lityum.ai.data

import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

internal object WorkspaceArchiveHelper {
    private const val MAX_ZIP_BYTES = 10L * 1024L * 1024L
    internal const val MAX_ZIP_ENTRIES = 500

    fun exportDirectoryToZip(sourceDir: File, destFile: File): Result<File> = runCatching {
        destFile.parentFile?.mkdirs()
        ZipOutputStream(FileOutputStream(destFile)).use { zos ->
            sourceDir.walkTopDown().filter { it.isFile }.forEach { f ->
                val entryName = f.relativeTo(sourceDir).path.replace(File.separatorChar, '/')
                zos.putNextEntry(ZipEntry(entryName))
                f.inputStream().use { it.copyTo(zos) }
                zos.closeEntry()
            }
        }
        destFile
    }

    fun importZipIntoDirectory(
        targetDir: File,
        stream: InputStream,
        resolveSafe: (File, String) -> File?
    ): Result<Int> = runCatching {
        var imported = 0
        var totalEntries = 0
        var totalBytes = 0L
        ZipInputStream(stream).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                totalEntries++
                if (totalEntries > MAX_ZIP_ENTRIES * 4) {
                    throw IllegalArgumentException("ZIP $MAX_ZIP_ENTRIES dosya sınırını aşıyor.")
                }
                if (!entry.isDirectory) {
                    if (imported >= MAX_ZIP_ENTRIES) {
                        throw IllegalArgumentException("ZIP en fazla $MAX_ZIP_ENTRIES dosya içerebilir.")
                    }
                    val dest = resolveSafe(targetDir, entry.name)
                        ?: throw SecurityException("Güvensiz arşiv yolu engellendi: ${entry.name}")
                    dest.parentFile?.mkdirs()
                    FileOutputStream(dest).use { out ->
                        val buf = ByteArray(8192)
                        while (true) {
                            val n = zis.read(buf)
                            if (n <= 0) break
                            totalBytes += n
                            if (totalBytes > MAX_ZIP_BYTES) {
                                throw IllegalArgumentException("ZIP 10 MB sınırını aşıyor.")
                            }
                            out.write(buf, 0, n)
                        }
                    }
                    imported++
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        imported
    }
}
