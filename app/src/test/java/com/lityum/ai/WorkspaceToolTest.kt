package com.lityum.ai

import com.lityum.ai.data.WorkspaceArchiveHelper
import com.lityum.ai.data.WorkspaceManager
import com.lityum.ai.data.WorkspacePatcher
import com.lityum.ai.data.WorkspaceVerifier
import com.lityum.ai.tools.workspace.WorkspaceTool
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class WorkspaceToolTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun writePatchSearchReplaceUnifiedDiffSnapshotRollbackAndSymbolMap() = runBlocking {
        val manager = WorkspaceManager(tempFolder.newFolder("ws_root"))
        val ws = manager.createWorkspace("Test App")
        val verifier = WorkspaceVerifier(manager)
        val tool = WorkspaceTool(manager, verifier) { ws.id }

        val src = """
            package demo

            class Calculator {
                fun add(a: Int, b: Int): Int {
                    return a + b
                }
            }
        """.trimIndent()

        val writeRes = manager.writeFile(ws.id, "src/Calculator.kt", src)
        assertTrue(writeRes.isSuccess)

        val symbols = tool.execute("""{"action":"symbol_map","path":"src/Calculator.kt"}""")
        assertFalse(symbols.isError)
        assertTrue(symbols.output.contains("class Calculator"))
        assertTrue(symbols.output.contains("fun add"))

        val srPatch = """
            <<<<<<< SEARCH
                fun add(a: Int, b: Int): Int {
                    return a + b
                }
            =======
                fun add(a: Int, b: Int): Int {
                    return a + b
                }

                fun sub(a: Int, b: Int): Int = a - b
            >>>>>>> REPLACE
        """.trimIndent()
        val patchRes = manager.patchFile(ws.id, "src/Calculator.kt", srPatch)
        assertTrue(patchRes.ok)
        assertTrue(patchRes.diffText.contains("+    fun sub"))

        val snaps = manager.listSnapshots(ws.id)
        assertEquals(1, snaps.size)
        val snapId = snaps.first().id

        val uDiff = WorkspacePatcher.generateUnifiedDiff(
            manager.readFile(ws.id, "src/Calculator.kt").getOrThrow(),
            manager.readFile(ws.id, "src/Calculator.kt").getOrThrow().replace("a - b", "a + (-b)"),
            "src/Calculator.kt"
        )
        val uPatchRes = manager.patchFile(ws.id, "src/Calculator.kt", uDiff)
        assertTrue(uPatchRes.ok)

        val grepRes = tool.execute("""{"action":"grep_files","pattern":"fun sub"}""")
        assertFalse(grepRes.isError)
        assertTrue(grepRes.output.contains("a + (-b)"))

        val rbRes = manager.rollbackSnapshot(ws.id, snapId)
        assertTrue(rbRes.isSuccess)
        val restored = manager.readFile(ws.id, "src/Calculator.kt").getOrThrow()
        assertFalse(restored.contains("fun sub"))
    }

    @Test
    fun blocksPathTraversalAndSupportsZipExportImport() {
        val manager = WorkspaceManager(tempFolder.newFolder("ws_zip"))
        val ws1 = manager.createWorkspace("Source")
        val ws2 = manager.createWorkspace("Target")

        assertTrue(manager.writeFile(ws1.id, "../escape.txt", "evil").isFailure)
        assertTrue(manager.writeFile(ws1.id, ".snapshots/hack", "evil").isFailure)
        assertTrue(manager.writeFile(ws1.id, "index.html", "<html><body>Hi</body></html>").isSuccess)

        val zipFile = File(tempFolder.root, "export.zip")
        assertTrue(manager.exportZip(ws1.id, zipFile).isSuccess)
        val imported = FileInputStream(zipFile).use { manager.importZip(ws2.id, it) }
        assertEquals(1, imported.getOrThrow())
        assertTrue(manager.readFile(ws2.id, "index.html").getOrThrow().contains("Hi"))
    }

    @Test
    fun rejectsZipWithMoreThanMaxEntries() {
        val targetDir = tempFolder.newFolder("zip_bomb_entries")
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            for (i in 1..(WorkspaceArchiveHelper.MAX_ZIP_ENTRIES + 1)) {
                zos.putNextEntry(ZipEntry("empty_$i.txt"))
                zos.closeEntry()
            }
        }
        val res = WorkspaceArchiveHelper.importZipIntoDirectory(
            targetDir = targetDir,
            stream = ByteArrayInputStream(baos.toByteArray()),
            resolveSafe = { root, rel -> File(root, rel) }
        )
        assertTrue(res.isFailure)
        assertTrue(res.exceptionOrNull() is IllegalArgumentException)
    }

    @Test
    fun tracksFileCountsAcrossWriteDeleteRollbackImportAndReopen() {
        val root = tempFolder.newFolder("ws_counts")
        val manager = WorkspaceManager(root)
        val ws = manager.createWorkspace("Counts")

        assertEquals(0, manager.fileCounts.value[ws.id])
        assertFalse(manager.hasFiles(ws.id))

        assertTrue(manager.writeFile(ws.id, "a.kt", "val a = 1").isSuccess)
        assertEquals(1, manager.fileCounts.value[ws.id])
        assertTrue(manager.hasFiles(ws.id))

        assertTrue(manager.writeFile(ws.id, "b.kt", "val b = 2").isSuccess)
        assertEquals(2, manager.fileCounts.value[ws.id])

        // Overwrite existing file keeps count at 2
        assertTrue(manager.writeFile(ws.id, "b.kt", "val b = 3").isSuccess)
        assertEquals(2, manager.fileCounts.value[ws.id])

        val snapWithTwo = manager.createSnapshot(ws.id, "two_files")

        assertTrue(manager.deleteFile(ws.id, "a.kt").isSuccess)
        assertEquals(1, manager.fileCounts.value[ws.id])

        assertTrue(manager.deleteFile(ws.id, "b.kt").isSuccess)
        assertEquals(0, manager.fileCounts.value[ws.id])
        assertFalse(manager.hasFiles(ws.id))

        // Rollback restores 2 files and updates fileCounts
        assertTrue(manager.rollbackSnapshot(ws.id, snapWithTwo.id).isSuccess)
        assertEquals(2, manager.fileCounts.value[ws.id])
        assertTrue(manager.hasFiles(ws.id))

        // Reopening WorkspaceManager initializes fileCounts from disk
        val reopened = WorkspaceManager(root)
        assertEquals(2, reopened.fileCounts.value[ws.id])
        assertTrue(reopened.hasFiles(ws.id))
    }
}
