package com.umairdevus.pakgrab

import com.umairdevus.pakgrab.ShareIntentHandler.ShareResult
import com.umairdevus.pakgrab.data.model.DownloadStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareIntentHandlerTest {

    // ------------------------------------------------------------------
    // Null / blank input
    // ------------------------------------------------------------------

    @Test
    fun `null text returns NullUrl`() {
        val result = ShareIntentHandler.handle(null)
        assertEquals(ShareResult.NullUrl, result)
    }

    @Test
    fun `blank text returns NullUrl`() {
        val result = ShareIntentHandler.handle("   ")
        assertEquals(ShareResult.NullUrl, result)
    }

    @Test
    fun `empty string returns NullUrl`() {
        val result = ShareIntentHandler.handle("")
        assertEquals(ShareResult.NullUrl, result)
    }

    // ------------------------------------------------------------------
    // Non-URL text
    // ------------------------------------------------------------------

    @Test
    fun `plain text returns NotAUrl`() {
        val result = ShareIntentHandler.handle("check out this cool video")
        assertEquals(ShareResult.NotAUrl, result)
    }

    @Test
    fun `ftp url returns NotAUrl`() {
        val result = ShareIntentHandler.handle("ftp://example.com/file.mp4")
        assertEquals(ShareResult.NotAUrl, result)
    }

    @Test
    fun `url with shell metacharacter returns NotAUrl`() {
        val result = ShareIntentHandler.handle("https://example.com/v|evil")
        assertEquals(ShareResult.NotAUrl, result)
    }

    @Test
    fun `url with dollar sign returns NotAUrl`() {
        val result = ShareIntentHandler.handle("https://example.com/\$HOME")
        assertEquals(ShareResult.NotAUrl, result)
    }

    // ------------------------------------------------------------------
    // Already-downloading URL
    // ------------------------------------------------------------------

    @Test
    fun `queued url returns AlreadyDownloading with QUEUED status`() {
        val url = "https://www.youtube.com/watch?v=abc123"
        val result = ShareIntentHandler.handle(url) { DownloadStatus.QUEUED }
        assertEquals(ShareResult.AlreadyDownloading(DownloadStatus.QUEUED), result)
    }

    @Test
    fun `downloading url returns AlreadyDownloading with DOWNLOADING status`() {
        val url = "https://www.youtube.com/watch?v=abc123"
        val result = ShareIntentHandler.handle(url) { DownloadStatus.DOWNLOADING }
        assertEquals(ShareResult.AlreadyDownloading(DownloadStatus.DOWNLOADING), result)
    }

    @Test
    fun `paused url returns AlreadyDownloading with PAUSED status`() {
        val url = "https://vimeo.com/123456789"
        val result = ShareIntentHandler.handle(url) { DownloadStatus.PAUSED }
        assertEquals(ShareResult.AlreadyDownloading(DownloadStatus.PAUSED), result)
    }

    // ------------------------------------------------------------------
    // Valid new URL
    // ------------------------------------------------------------------

    @Test
    fun `valid https youtube url with no active download returns Valid`() {
        val url = "https://www.youtube.com/watch?v=dQw4w9WgXcQ"
        val result = ShareIntentHandler.handle(url)
        assertEquals(ShareResult.Valid(url), result)
    }

    @Test
    fun `valid http url returns Valid`() {
        val url = "http://example.com/video.mp4"
        val result = ShareIntentHandler.handle(url)
        assertEquals(ShareResult.Valid(url), result)
    }

    @Test
    fun `valid url trims surrounding whitespace`() {
        val url = "https://example.com/video"
        val result = ShareIntentHandler.handle("  $url  ")
        assertEquals(ShareResult.Valid(url), result)
    }

    @Test
    fun `valid url is extracted from shared title text`() {
        val result = ShareIntentHandler.handle("Great video https://youtu.be/abc123?t=10.")
        assertEquals(ShareResult.Valid("https://youtu.be/abc123?t=10"), result)
    }

    @Test
    fun `valid url with query and fragment is kept intact`() {
        val url = "https://www.youtube.com/watch?v=abc&list=PL1#t=5"
        val result = ShareIntentHandler.handle(url)
        assertEquals(ShareResult.Valid(url), result)
    }

    @Test
    fun `completed url is treated as new download`() {
        // COMPLETED is not an active status; the activeStatus callback returns null
        // to indicate no active download, so the handler opens the bottom sheet.
        val url = "https://example.com/done"
        val result = ShareIntentHandler.handle(url) { null }
        assertEquals(ShareResult.Valid(url), result)
    }

    @Test
    fun `failed url is treated as new download`() {
        // FAILED is not an active status; the activeStatus callback returns null.
        val url = "https://example.com/failed"
        val result = ShareIntentHandler.handle(url) { null }
        assertEquals(ShareResult.Valid(url), result)
    }
}
