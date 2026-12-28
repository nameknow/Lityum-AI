package com.lityum.ai

import com.lityum.ai.data.DocFtsChunker
import com.lityum.ai.data.InMemoryDocIndexStore
import com.lityum.ai.tools.docs.DocSearchTool
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DocFtsIndexTest {

    @Test
    fun chunkerDetectsLargeDocumentsAndPreservesLineNumbers() {
        assertFalse(DocFtsChunker.shouldIndex("short text"))
        val largeDoc = (1..200).joinToString("\n") { "Satır $it: Mimari notlar ve FTS5 indeksleme detayı." }
        assertTrue(DocFtsChunker.shouldIndex(largeDoc))

        val chunks = DocFtsChunker.chunkText("doc_1", largeDoc, targetChars = 500, overlapChars = 80)
        assertTrue(chunks.size >= 4)
        assertEquals(1, chunks.first().startLine)
        assertEquals(200, chunks.last().endLine)
        assertTrue(chunks[1].startLine <= chunks[0].endLine)
    }

    @Test
    fun inMemoryStoreAndDocSearchToolRetrieveTargetedSections() = runBlocking {
        val store = InMemoryDocIndexStore()
        val body = buildString {
            repeat(60) { i -> appendLine("Section $i: general boilerplate text about mobile UI layouts.") }
            appendLine("Section 61: secretQuantumChecksum = 98421 is stored in vault.")
            repeat(60) { i -> appendLine("Section ${i + 62}: trailing appendix documentation content.") }
        }
        val rec = store.indexDocument("notes.txt", "text/plain", body)
        assertTrue(rec.chunkCount >= 3)

        val tool = DocSearchTool(store)
        val searchRes = tool.execute("""{"action":"search","query":"secretQuantumChecksum","doc_id":"${rec.docId}"}""")
        assertFalse(searchRes.isError)
        assertTrue(searchRes.output.contains("secretQuantumChecksum"))

        val lineRes = tool.execute("""{"action":"read_lines","doc_id":"${rec.docId}","start_line":60,"end_line":62}""")
        assertFalse(lineRes.isError)
        assertTrue(lineRes.output.contains("98421"))

        val chunkRes = tool.execute("""{"action":"read_chunk","doc_id":"${rec.docId}","chunk_index":0}""")
        assertFalse(chunkRes.isError)
        assertNotNull(store.getDocument(rec.docId))
    }
}
