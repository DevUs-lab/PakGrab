package com.umairdevus.pakgrab.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun classifiesYoutubeAuthRateLimitAndCookieFailuresSeparately() {
        assertEquals(
            ErrorKind.YOUTUBE_AUTH_REQUIRED,
            ErrorMessages.classify(
                "ERROR: [youtube] v7RaCzSS0CQ: Sign in to confirm you’re not a bot. Use --cookies-from-browser or --cookies for the authentication.",
            ),
        )
        assertEquals(ErrorKind.RATE_LIMITED, ErrorMessages.classify("WARNING: HTTP Error 429: Too Many Requests"))
        assertEquals(ErrorKind.BAD_REQUEST, ErrorMessages.classify("ERROR: HTTP Error 400: Bad Request"))
        assertEquals(ErrorKind.COOKIES_INVALID, ErrorMessages.classify("ERROR: The provided cookies are no longer valid"))
        assertEquals(
            ErrorKind.BROWSER_DB_LOCKED,
            ErrorMessages.classify("ERROR: Could not copy Chrome cookie database. See https://github.com/yt-dlp/yt-dlp/issues/7271"),
        )
        assertEquals(
            ErrorKind.BROWSER_PROFILE_UNAVAILABLE,
            ErrorMessages.classify("ERROR: could not find chrome cookies database in '/tmp/profile'"),
        )
        assertEquals(
            ErrorKind.BROWSER_COOKIE_ERROR,
            ErrorMessages.classify("ERROR: Failed to decrypt with DPAPI. See https://github.com/yt-dlp/yt-dlp/issues/10927"),
        )
    }

    @Test
    fun friendlyMessagesArePlainLanguage() {
        assertTrue(ErrorMessages.friendly("403 Forbidden").contains("VPN"))
        assertTrue(ErrorMessages.friendly("DRM encrypted").contains("DRM-protected"))
        assertTrue(ErrorMessages.friendly("timeout").contains("Retry"))
        assertTrue(ErrorMessages.friendly("yt-dlp not found").contains("Settings"))
        assertTrue(ErrorMessages.friendly("Sign in to confirm you're not a bot").contains("Settings > YouTube Authentication"))
        assertTrue(
            ErrorMessages.friendly("Sign in to confirm you're not a bot", youtubeAuthConfigured = true)
                .contains("rejected"),
        )
        assertTrue(ErrorMessages.friendly("HTTP Error 429: Too Many Requests").contains("Wait"))
        assertTrue(ErrorMessages.friendly("HTTP Error 400: Bad Request").contains("HTTP 400"))
        assertTrue(ErrorMessages.friendly("cookies are no longer valid").contains("expired"))
        assertTrue(ErrorMessages.friendly("Could not copy Chrome cookie database").contains("Close Chrome"))
        assertTrue(ErrorMessages.friendly("Failed to decrypt with DPAPI").contains("cookies.txt"))
    }

    @Test
    fun blockedMessageMentionsActiveVpnAndSplitTunnelingOnlyWhenVpnIsActive() {
        val raw = "HTTP Error 403: Forbidden"
        val active = ErrorMessages.friendly(raw, vpnActive = true)
        assertTrue(active.contains("VPN appears to be active"))
        assertTrue(active.contains("split tunneling"))
        val inactive = ErrorMessages.friendly(raw, vpnActive = false)
        assertTrue(inactive.contains("site blocked the connection"))
        assertTrue(inactive.contains("if you use a VPN"))
        assertTrue(inactive.contains("split tunneling"))
    }

    @Test
    fun youtubeBotCheckMentionsActiveVpnAndCookies() {
        val raw = "Sign in to confirm you're not a bot. Use --cookies-from-browser or --cookies for the authentication."
        val active = ErrorMessages.friendly(raw, vpnActive = true)
        assertTrue(active.contains("bot check"))
        assertTrue(active.contains("VPN appears to be active"))
        assertTrue(active.contains("split tunneling"))
        assertTrue(active.contains("YouTube Authentication"))
        val inactive = ErrorMessages.friendly(raw, vpnActive = false)
        assertFalse(inactive.contains("VPN appears to be active"))
        assertTrue(inactive.contains("Settings > YouTube Authentication"))
    }

    @Test
    fun requestedQualityUnavailableHasClearMessage() {
        val raw = "ERROR: [youtube] abc: Requested format is not available. Use --list-formats for a list of available formats"
        assertEquals(ErrorKind.QUALITY_UNAVAILABLE, ErrorMessages.classify(raw))
        val friendly = ErrorMessages.friendly(raw)
        assertTrue(friendly.contains("selected quality is not available"))
        assertTrue(friendly.contains("Best available"))
    }

    @Test
    fun authMessagesNeverContainCookieValues() {
        val raw = "Sign in to confirm you're not a bot. Cookie: SID=SECRET_VALUE"
        assertFalse(ErrorMessages.friendly(raw).contains("SECRET_VALUE"))
    }
}
