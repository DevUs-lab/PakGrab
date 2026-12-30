package com.umairdevus.pakgrab.data.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadErrorMessageTest {

    private val reportedFailure = """
        WARNING: [youtube] Unable to download webpage:
        HTTP Error 429: Too Many Requests.

        WARNING: [youtube] YouTube said:
        ERROR - Precondition check failed.

        WARNING: [youtube] HTTP Error 400: Bad Request.

        Unable to download API page.
    """.trimIndent()

    @Test
    fun classifiesYoutubeFailuresSeparately() {
        assertEquals(
            DownloadErrorKind.YOUTUBE_AUTH_REQUIRED,
            DownloadErrorMessages.classify(
                "ERROR: [youtube] abc: Sign in to confirm you’re not a bot. Use --cookies-from-browser or --cookies for the authentication.",
            ),
        )
        assertEquals(
            DownloadErrorKind.COOKIES_INVALID,
            DownloadErrorMessages.classify("ERROR: The provided cookies are no longer valid"),
        )
        assertEquals(
            DownloadErrorKind.PRECONDITION_FAILED,
            DownloadErrorMessages.classify("WARNING: [youtube] YouTube said: ERROR - Precondition check failed."),
        )
        assertEquals(
            DownloadErrorKind.RATE_LIMITED,
            DownloadErrorMessages.classify("WARNING: [youtube] Unable to download webpage: HTTP Error 429: Too Many Requests."),
        )
        assertEquals(
            DownloadErrorKind.BAD_REQUEST,
            DownloadErrorMessages.classify("WARNING: [youtube] HTTP Error 400: Bad Request."),
        )
    }

    @Test
    fun rotatedCookiesMessageWinsOverGenericSignInLine() {
        // Exact shape produced by yt-dlp when saved cookies are rotated. It
        // contains both the cookie warning and the generic sign-in error.
        val rotated = """
            WARNING: [youtube] The provided YouTube account cookies are no longer valid. They have likely been rotated in the browser as a security measure.
            WARNING: [youtube] No title found in player responses; falling back to title from initial data. Other metadata may also be missing
            ERROR: [youtube] kkp7it27kEw: Sign in to confirm you’re not a bot. Use --cookies-from-browser or --cookies for the authentication.
        """.trimIndent()
        assertEquals(DownloadErrorKind.COOKIES_INVALID, DownloadErrorMessages.classify(rotated))
        val message = DownloadErrorMessages.userMessage(rotated)
        assertTrue(message.contains("invalid or expired"))
        assertTrue(message.contains("fresh cookies.txt"))
    }

    @Test
    fun combinedReportedFailureIsRecognisedAsPreconditionAndMentionsRetryGuidance() {
        assertEquals(
            DownloadErrorKind.PRECONDITION_FAILED,
            DownloadErrorMessages.classify(reportedFailure),
        )
        val message = DownloadErrorMessages.userMessage(reportedFailure)
        assertTrue(message.contains("precondition"))
        assertTrue(message.contains("Update yt-dlp"))
        assertTrue(message.contains("Retry once"))
        assertTrue(message.contains("429"))
    }

    @Test
    fun userMessagesGiveDistinctGuidanceAndNeverContainCookieValues() {
        val auth = DownloadErrorMessages.userMessage(
            "Sign in to confirm you're not a bot. Cookie: SID=SECRET_VALUE",
        )
        assertTrue(auth.contains("YouTube Authentication"))
        assertFalse(auth.contains("SECRET_VALUE"))

        val rate = DownloadErrorMessages.userMessage("HTTP Error 429: Too Many Requests")
        assertTrue(rate.contains("429"))
        assertTrue(rate.contains("Wait"))

        val bad = DownloadErrorMessages.userMessage("HTTP Error 400: Bad Request")
        assertTrue(bad.contains("400"))
        assertTrue(bad.contains("Update yt-dlp"))

        val invalid = DownloadErrorMessages.userMessage("The provided cookies are no longer valid")
        assertTrue(invalid.contains("expired"))
        assertTrue(invalid.contains("Settings"))
    }

    @Test
    fun requestedQualityUnavailableHasClearMessage() {
        val raw = "ERROR: [youtube] abc: Requested format is not available. Use --list-formats for a list of available formats"
        assertEquals(DownloadErrorKind.QUALITY_UNAVAILABLE, DownloadErrorMessages.classify(raw))
        val message = DownloadErrorMessages.userMessage(raw)
        assertTrue(message.contains("selected quality is not available"))
        assertTrue(message.contains("Best available"))
    }

    @Test
    fun networkFailuresGetPlainLanguageMessageAndKeepPartialFileGuidance() {
        val raw = "ERROR: Unable to connect: connection timed out"
        assertEquals(DownloadErrorKind.NETWORK, DownloadErrorMessages.classify(raw))
        assertEquals(raw, DownloadErrorMessages.code(raw))
        val message = DownloadErrorMessages.userMessage(raw)
        assertTrue(message.contains("Network problem"))
        assertTrue(message.contains("press Retry"))
        assertTrue(message.contains("Partial files are kept"))
    }

    @Test
    fun blockedMessageMentionsActiveVpnAndSplitTunnelingOnlyWhenVpnIsActive() {
        val raw = "HTTP Error 403: Forbidden"
        val active = DownloadErrorMessages.userMessage(raw, vpnActive = true)
        assertTrue(active.contains("VPN appears to be active"))
        assertTrue(active.contains("split tunneling"))
        val inactive = DownloadErrorMessages.userMessage(raw, vpnActive = false)
        assertTrue(inactive.contains("site blocked the connection"))
        assertTrue(inactive.contains("if you are on a VPN"))
        assertTrue(inactive.contains("split tunneling"))
    }

    @Test
    fun youtubeBotCheckMentionsActiveVpnAndCookies() {
        val raw =
            "ERROR: [youtube] abc: Sign in to confirm you’re not a bot. Use --cookies-from-browser or --cookies for the authentication."
        val active = DownloadErrorMessages.userMessage(raw, vpnActive = true)
        assertTrue(active.contains("bot check"))
        assertTrue(active.contains("VPN appears to be active"))
        assertTrue(active.contains("split tunneling"))
        assertTrue(active.contains("cookies.txt"))
        val inactive = DownloadErrorMessages.userMessage(raw, vpnActive = false)
        assertFalse(inactive.contains("VPN appears to be active"))
        assertTrue(inactive.contains("YouTube Authentication"))
    }

    @Test
    fun legacyMessagesKeepExistingSentinelsAndGenericFallback() {
        assertEquals("vpn_block", DownloadErrorMessages.code("HTTP Error 403: Forbidden"))
        assertEquals("drm_protected", DownloadErrorMessages.code("DRM encrypted stream"))
        assertEquals("Network timeout", DownloadErrorMessages.code("Network timeout"))
        assertTrue(DownloadErrorMessages.userMessage("HTTP Error 403: Forbidden").contains("VPN"))
        assertTrue(DownloadErrorMessages.userMessage("DRM encrypted stream").contains("DRM-protected"))
    }
}
