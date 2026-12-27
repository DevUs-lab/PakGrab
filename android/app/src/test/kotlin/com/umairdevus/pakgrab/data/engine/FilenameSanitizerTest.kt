package com.umairdevus.pakgrab.data.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class FilenameSanitizerTest {

    @Test
    fun `clean name is unchanged`() {
        assertEquals("My Video 1080p", FilenameSanitizer.sanitize("My Video 1080p"))
    }

    @Test
    fun `forbidden characters are stripped`() {
        val dirty = "vi<de>o:\"na/me\\fi|le?na*me"
        val result = FilenameSanitizer.sanitize(dirty)
        val forbidden = listOf('<', '>', ':', '"', '/', '\\', '|', '?', '*')
        forbidden.forEach { ch ->
            assertFalse("'$ch' must be stripped", result.contains(ch))
        }
    }

    @Test
    fun `control characters are stripped`() {
        val dirty = "video\u0000name\u001Ftest\u007F"
        val result = FilenameSanitizer.sanitize(dirty)
        // \u0000, \u001F and \u007F are stripped; letters remain
        assertEquals("videonametest", result)
    }

    @Test
    fun `leading and trailing whitespace trimmed`() {
        assertEquals("video", FilenameSanitizer.sanitize("  video  "))
    }

    @Test
    fun `trailing dots are trimmed`() {
        assertEquals("video", FilenameSanitizer.sanitize("video..."))
    }

    @Test
    fun `empty result replaced with download`() {
        assertEquals("download", FilenameSanitizer.sanitize(""))
        assertEquals("download", FilenameSanitizer.sanitize("///"))
        assertEquals("download", FilenameSanitizer.sanitize("   "))
    }

    @Test
    fun `yt-dlp output template passes through`() {
        // The output template itself must not be mangled
        val template = "%(title)s.%(ext)s"
        val result = FilenameSanitizer.sanitize(template)
        assertEquals(template, result)
    }
}
