package com.lityum.ai

import com.lityum.ai.tools.web.WebUrlGuard
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebUrlGuardTest {

    @Test
    fun allowsPublicHttpAndHttpsUrls() {
        assertTrue(WebUrlGuard.validate("https://example.com/article?id=1").allowed)
        assertTrue(WebUrlGuard.validate("http://docs.kotlinlang.org/docs/home.html").allowed)
        assertTrue(WebUrlGuard.validate("https://8.8.8.8/").allowed)
    }

    @Test
    fun blocksLocalhostAndInternalDomains() {
        listOf(
            "http://localhost/admin",
            "https://LOCALHOST:8080/api",
            "http://service.local/status",
            "https://db.internal/metrics",
            "http://router.home.arpa/"
        ).forEach { url ->
            val result = WebUrlGuard.validate(url)
            assertFalse("Expected blocked: $url", result.allowed)
            assertNotNull(result.reason)
        }
    }

    @Test
    fun blocksPrivateAndLoopbackIpRanges() {
        listOf(
            "http://127.0.0.1/",
            "http://10.0.0.1/",
            "http://172.16.0.5/",
            "http://192.168.1.1/",
            "http://169.254.169.254/latest/meta-data/",
            "http://0.0.0.0/",
            "http://[::1]/",
            "http://[fc00::1]/",
            "http://[fe80::1]/",
            "http://[::ffff:127.0.0.1]/"
        ).forEach { url ->
            val result = WebUrlGuard.validate(url)
            assertFalse("Expected blocked: $url", result.allowed)
        }
    }

    @Test
    fun blocksNonHttpSchemesAndMalformedUrls() {
        listOf(
            "file:///etc/passwd",
            "content://com.android.providers.media/images/1",
            "ftp://example.com/file.txt",
            "javascript:alert(1)",
            "",
            "not a url"
        ).forEach { url ->
            val result = WebUrlGuard.validate(url)
            assertFalse("Expected blocked: $url", result.allowed)
        }
    }
}
