package com.umairdevus.pakgrab.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FilenameSanitizerTest {

    @Test
    fun replacesIllegalCharactersAndTrims() {
        assertEquals("My_Video_", FilenameSanitizer.sanitize("My:Video?"))
        assertEquals("a_b_c", FilenameSanitizer.sanitize("a/b\\c"))
        assertEquals("name", FilenameSanitizer.sanitize("  name...  "))
    }

    @Test
    fun handlesEmptyAndTraversalNames() {
        assertEquals("download", FilenameSanitizer.sanitize(""))
        assertEquals("download", FilenameSanitizer.sanitize(".."))
        assertEquals("download", FilenameSanitizer.sanitize("."))
        assertEquals("download", FilenameSanitizer.sanitize("   "))
    }

    @Test
    fun limitsLength() {
        val long = "a".repeat(300)
        assertEquals(120, FilenameSanitizer.sanitize(long).length)
    }

    @Test
    fun validatesSafeFileNames() {
        assertTrue(FilenameSanitizer.isSafeFileName("video.mp4"))
        assertFalse(FilenameSanitizer.isSafeFileName("../video.mp4"))
        assertFalse(FilenameSanitizer.isSafeFileName("a/b.mp4"))
        assertFalse(FilenameSanitizer.isSafeFileName("bad:name.mp4"))
        assertFalse(FilenameSanitizer.isSafeFileName(".."))
    }
}
