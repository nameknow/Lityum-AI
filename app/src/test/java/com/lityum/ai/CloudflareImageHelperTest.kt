package com.lityum.ai

import com.lityum.ai.tools.image.CloudflareImageHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudflareImageHelperTest {

    @Test
    fun buildEndpointUrlTrimsAccountAndLeadingSlash() {
        val url = CloudflareImageHelper.buildEndpointUrl(
            accountId = " acc123 ",
            modelId = "/@cf/black-forest-labs/flux-1-schnell "
        )
        assertEquals(
            "https://api.cloudflare.com/client/v4/accounts/acc123/ai/run/@cf/black-forest-labs/flux-1-schnell",
            url
        )
    }

    @Test
    fun usesMultipartFormDetectsFlux2ModelsOnly() {
        assertTrue(CloudflareImageHelper.usesMultipartForm("@cf/black-forest-labs/flux-2-dev"))
        assertTrue(CloudflareImageHelper.usesMultipartForm("@cf/black-forest-labs/flux-2-klein-4b"))
        assertFalse(CloudflareImageHelper.usesMultipartForm("@cf/black-forest-labs/flux-1-schnell"))
        assertFalse(CloudflareImageHelper.usesMultipartForm("@cf/leonardo/lucid-origin"))
    }

    @Test
    fun resolveDimensionsMapsAspectRatios() {
        assertEquals(1024 to 1024, CloudflareImageHelper.resolveDimensions("1:1"))
        assertEquals(1024 to 576, CloudflareImageHelper.resolveDimensions("16:9"))
        assertEquals(576 to 1024, CloudflareImageHelper.resolveDimensions("9:16"))
        assertEquals(1024 to 768, CloudflareImageHelper.resolveDimensions("4:3"))
        assertEquals(768 to 1024, CloudflareImageHelper.resolveDimensions("3:4"))
    }

    @Test
    fun extractBase64ImageReadsResultImageField() {
        val json = """{"result":{"image":"iVBORw0KGgo="},"success":true}"""
        assertEquals("iVBORw0KGgo=", CloudflareImageHelper.extractBase64Image(json))
        assertNull(CloudflareImageHelper.extractBase64Image("""{"success":false}"""))
    }

    @Test
    fun detectImageMimeRecognizesPngAndJpegHeaders() {
        val pngBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D)
        val jpgBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())
        assertEquals("image/png", CloudflareImageHelper.detectImageMime(pngBytes))
        assertEquals("image/jpeg", CloudflareImageHelper.detectImageMime(jpgBytes))
    }
}
