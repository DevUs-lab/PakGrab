package com.umairdevus.pakgrab.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ErrorMessagesTest {

    @Test
    fun classifiesKnownFailures() {
        assertEquals(ErrorKind.DRM_PROTECTED, ErrorMessages.classify("ERROR: DRM protected content"))
        assertEquals(ErrorKind.VPN_OR_BLOCKED, ErrorMessages.classify("HTTP Error 403: Forbidden"))
        assertEquals(ErrorKind.VPN_OR_BLOCKED, ErrorMessages.classify("This video is not available in your country"))
        assertEquals(ErrorKind.NETWORK, ErrorMessages.classify("Unable to connect: connection timed out"))
        assertEquals(ErrorKind.TOOL_MISSING, ErrorMessages.classify("yt-dlp not found in PATH"))
        assertEquals(ErrorKind.INVALID_URL, ErrorMessages.classify("Only http and https links are supported."))
        assertEquals(ErrorKind.UNKNOWN, ErrorMessages.classify("Something odd happened"))
    }

    @Test
    fun friendlyMessagesArePlainLanguage() {
        assertTrue(ErrorMessages.friendly("403 Forbidden").contains("VPN"))
        assertTrue(ErrorMessages.friendly("DRM encrypted").contains("DRM-protected"))
        assertTrue(ErrorMessages.friendly("timeout").contains("Retry"))
        assertTrue(ErrorMessages.friendly("yt-dlp not found").contains("Settings"))
    }
}
