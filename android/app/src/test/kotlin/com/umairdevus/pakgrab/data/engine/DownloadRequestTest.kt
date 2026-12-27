package com.umairdevus.pakgrab.data.engine

import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class DownloadRequestTest {

    @Test
    fun `default downloadId is a valid UUID`() {
        val request = DownloadRequest(
            url = "https://example.com/video",
            formatId = "137+140",
            outputDir = "/sdcard/Download",
        )
        // Must not throw
        val uuid = UUID.fromString(request.downloadId)
        assertNotNull(uuid)
    }

    @Test
    fun `two requests with default IDs have different IDs`() {
        val r1 = DownloadRequest("https://example.com/a", "bestvideo", "/sdcard")
        val r2 = DownloadRequest("https://example.com/b", "bestvideo", "/sdcard")
        assertNotEquals(r1.downloadId, r2.downloadId)
    }

    @Test
    fun `explicit downloadId is used as-is`() {
        val id = "my-custom-id"
        val request = DownloadRequest(
            url = "https://example.com/video",
            formatId = "140",
            outputDir = "/sdcard",
            downloadId = id,
        )
        assertTrue(request.downloadId == id)
    }

    @Test
    fun `data class equality works`() {
        val id = UUID.randomUUID().toString()
        val r1 = DownloadRequest("https://example.com/v", "140", "/sdcard", id)
        val r2 = DownloadRequest("https://example.com/v", "140", "/sdcard", id)
        assertTrue(r1 == r2)
    }
}
