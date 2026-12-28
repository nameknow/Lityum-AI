package com.lityum.ai

import com.lityum.ai.data.WorkspaceManager
import com.lityum.ai.data.WorkspaceVerifier
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WorkspaceVerifierTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun verifiesValidAndInvalidJsonHtmlAndBrackets() = runBlocking {
        val manager = WorkspaceManager(tempFolder.newFolder("ws_verify"))
        val ws = manager.createWorkspace("Verify Demo")
        val verifier = WorkspaceVerifier(manager)

        manager.writeFile(ws.id, "data.json", """{"ok":true,"items":[1,2,3]}""")
        manager.writeFile(ws.id, "index.html", """<html><body><div id="app"><p>Ok</p></div></body></html>""")
        manager.writeFile(ws.id, "app.js", """function test(a) { return { val: "({[" + a }; }""")

        val clean = verifier.verifyWorkspace(ws.id)
        assertTrue(clean.ok)

        manager.writeFile(ws.id, "bad.json", """{"broken": }""")
        manager.writeFile(ws.id, "bad.js", """function oops() { return (1 + 2; }""")

        val broken = verifier.verifyWorkspace(ws.id)
        assertFalse(broken.ok)
        assertTrue(broken.issues.any { it.path == "bad.json" })
        assertTrue(broken.issues.any { it.path == "bad.js" })
    }
}
