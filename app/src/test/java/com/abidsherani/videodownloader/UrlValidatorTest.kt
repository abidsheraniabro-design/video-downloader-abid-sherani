package com.abidsherani.videodownloader

import com.abidsherani.videodownloader.domain.model.Platform
import com.abidsherani.videodownloader.domain.validator.UrlValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class UrlValidatorTest {

    @Test
    fun `detects youtube watch and shorts URLs and strips tracking params`() {
        val watch = UrlValidator.extractFirstSupportedUrl(
            "Check this out https://www.youtube.com/watch?v=dQw4w9WgXcQ&si=tracking123"
        )
        assertNotNull(watch)
        assertEquals(Platform.YOUTUBE, watch?.platform)
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ", watch?.canonicalUrl)

        val shorts = UrlValidator.validate("https://youtube.com/shorts/abc123XYZ")
        assertEquals(Platform.YOUTUBE, shorts?.platform)
    }

    @Test
    fun `detects instagram facebook and tiktok URLs`() {
        assertEquals(Platform.INSTAGRAM, UrlValidator.validate("https://www.instagram.com/reel/C8xyz123/")?.platform)
        assertEquals(Platform.FACEBOOK, UrlValidator.validate("https://fb.watch/abcd1234/")?.platform)
        assertEquals(Platform.TIKTOK, UrlValidator.validate("https://vm.tiktok.com/ZM6xyz123/")?.platform)
    }

    @Test
    fun `rejects unsupported domains and non-http schemes`() {
        assertNull(UrlValidator.validate("https://example.com/video.mp4"))
        assertNull(UrlValidator.validate("file:///sdcard/video.mp4"))
        assertNull(UrlValidator.extractFirstSupportedUrl("just some random copied text"))
    }
}
