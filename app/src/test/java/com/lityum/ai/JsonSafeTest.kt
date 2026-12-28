package com.lityum.ai

import com.lityum.ai.ai.JsonSafe
import com.lityum.ai.ai.arr
import com.lityum.ai.ai.asObj
import com.lityum.ai.ai.bool
import com.lityum.ai.ai.int
import com.lityum.ai.ai.obj
import com.lityum.ai.ai.parseErrorMessage
import com.lityum.ai.ai.str
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JsonSafeTest {
    @Test
    fun handlesOpenAiAndDeepSeekStreamChunkWithNullFields() {
        val raw = """
            {
              "id": "chatcmpl-123",
              "object": "chat.completion.chunk",
              "usage": null,
              "error": null,
              "choices": [
                {
                  "index": 0,
                  "delta": {
                    "content": "Merhaba",
                    "reasoning_content": null,
                    "tool_calls": null
                  }
                }
              ]
            }
        """.trimIndent()

        val root = JsonSafe.parseObjectOrNull(raw)!!
        assertNull(root.obj("usage"))
        assertNull(root.obj("error"))
        val delta = root.arr("choices")?.firstOrNull().asObj()?.obj("delta")!!
        assertEquals("Merhaba", delta.str("content"))
        assertNull(delta.str("reasoning_content"))
        assertNull(delta.arr("tool_calls"))
    }

    @Test
    fun handlesUsageAndToolCallObjectsSafely() {
        val raw = """
            {
              "usage": {
                "prompt_tokens": 1200,
                "completion_tokens": 350,
                "prompt_tokens_details": null,
                "prompt_cache_hit_tokens": 900
              },
              "ok": true
            }
        """.trimIndent()

        val root = JsonSafe.parseObjectOrNull(raw)!!
        val usage = root.obj("usage")!!
        assertEquals(1200, usage.int("prompt_tokens"))
        assertEquals(350, usage.int("completion_tokens"))
        assertNull(usage.obj("prompt_tokens_details"))
        assertEquals(900, usage.int("prompt_cache_hit_tokens"))
        assertEquals(true, root.bool("ok"))
    }

    @Test
    fun parseErrorMessageDoesNotCrashWhenErrorIsNullOrPrimitive() {
        val msg = parseErrorMessage(500, """{"error": null, "message": "upstream failure"}""")
        assertTrue(msg.contains("upstream failure"))
    }
}
