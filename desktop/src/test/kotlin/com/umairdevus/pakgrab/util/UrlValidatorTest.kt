package com.umairdevus.pakgrab.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlValidatorTest {

    @Test
    fun acceptsHttpAndHttpsUrls() {
        assertEquals("https://example.com/watch?v=1", UrlValidator.validate(" https://example.com/watch?v=1 "))
        assertEquals("http://example.com/video", UrlValidator.validate("http://example.com/video"))
    }

    @Test
    fun rejectsNonHttpSchemesAndInvalidText() {
        listOf("file:///C:/secret.txt", "javascript:alert(1)", "ftp://example.com/a", "not a url", "", "https://").forEach {
            val failed = runCatching { UrlValidator.validate(it) }.isFailure
            assertTrue("Expected rejection for '$it'", failed)
        }
    }

    @Test
    fun rejectsControlCharactersAndWhitespaceInsideUrl() {
        assertTrue(runCatching { UrlValidator.validate("https://example.com/a b") }.isFailure)
        assertTrue(runCatching { UrlValidator.validate("https://example.com/a\nb") }.isFailure)
    }

    @Test
    fun extractsFirstUrlFromClipboardText() {
        assertEquals(
            "https://example.com/videos/abc",
            UrlValidator.firstUrl("Watch this: https://example.com/videos/abc."),
        )
        assertEquals(
            "https://example.com/v",
            UrlValidator.firstUrl("(https://example.com/v)"),
        )
        assertNull(UrlValidator.firstUrl("no link here"))
    }

    @Test
    fun hostStripsWwwAndFallsBack() {
        assertEquals("youtube.com", UrlValidator.host("https://www.youtube.com/watch?v=1"))
        assertEquals("video", UrlValidator.host("not a url"))
    }

    @Test
    fun redactionRemovesTokensAndFragments() {
        val raw = "https://user:pass@example.com/video?token=SECRET&id=42&sig=abc#frag"
        val redacted = UrlValidator.redactUrl(raw)
        assertEquals("https://example.com/video?token=REDACTED&id=42&sig=REDACTED", redacted)
    }

    @Test
    fun redactionHandlesUrlsInsideLogText() {
        val text = "failed https://example.com/v?access_token=abc&x=1 after retry"
        assertEquals(
            "failed https://example.com/v?access_token=REDACTED&x=1 after retry",
            UrlValidator.redactUrlsInText(text),
        )
    }
}
