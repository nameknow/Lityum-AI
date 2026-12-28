package com.lityum.ai

import com.lityum.ai.ai.isRetryableHttpCode
import com.lityum.ai.ai.isRetryableStreamError
import com.lityum.ai.ai.parseErrorMessage
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SseReaderTest {

    @Test
    fun extractsOpenRouterUpstreamProviderAndRawDetail() {
        val body = """
            {
              "error": {
                "message": "Provider returned error",
                "code": 429,
                "metadata": {
                  "provider_name": "Chutes",
                  "raw": "Rate limit exceeded for free model"
                }
              }
            }
        """.trimIndent()
        val formatted = parseErrorMessage(429, body)
        assertTrue(formatted.contains("429"))
        assertTrue(formatted.contains("Chutes"))
        assertTrue(formatted.contains("Rate limit exceeded"))
    }

    @Test
    fun extractsStandardApiErrorMessage() {
        val body = """{"error":{"message":"Invalid API key"}}"""
        val formatted = parseErrorMessage(401, body)
        assertTrue(formatted.contains("401"))
        assertTrue(formatted.contains("Invalid API key"))
    }

    @Test
    fun detectsRetryableTransientErrors() {
        assertTrue(isRetryableHttpCode(503))
        assertTrue(isRetryableHttpCode(429))
        assertTrue(isRetryableHttpCode(502))
        assertFalse(isRetryableHttpCode(400))
        assertFalse(isRetryableHttpCode(401))
        assertTrue(
            isRetryableStreamError(
                null,
                "API Hatası (503): This model is currently experiencing high demand."
            )
        )
        assertFalse(isRetryableStreamError(400, "Invalid argument"))
    }
}
