package com.umairdevus.pakgrab.ui

import com.umairdevus.pakgrab.data.engine.DownloadFormat
import com.umairdevus.pakgrab.data.model.DownloadStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SheetEntryTest {

    @Test
    fun `direct file url skips metadata fetch with sanitized title`() {
        val entry = SheetEntry.decide("https://example.com/files/archive.zip?token=abc")
        assertEquals(SheetEntry.DirectFile("archive.zip"), entry)
    }

    @Test
    fun `decoded percent-encoded file name is used as title`() {
        val entry = SheetEntry.decide("https://example.com/files/My%20Report%20(final).pdf")
        assertEquals(SheetEntry.DirectFile("My Report (final).pdf"), entry)
    }

    @Test
    fun `unsafe characters and overlong names are sanitized`() {
        val entry = SheetEntry.decide("https://example.com/files/a%3Cb%3Ec.zip")
        assertEquals(SheetEntry.DirectFile("abc.zip"), entry)

        val longName = "x".repeat(200) + ".zip"
        val longEntry = SheetEntry.decide("https://example.com/files/$longName") as SheetEntry.DirectFile
        assertEquals(120, longEntry.title.length)
        assertTrue(longEntry.title.startsWith("xxx"))
    }

    @Test
    fun `video pages route to metadata fetch`() {
        assertEquals(SheetEntry.VideoPage, SheetEntry.decide("https://www.youtube.com/watch?v=abc"))
        assertEquals(SheetEntry.VideoPage, SheetEntry.decide("https://example.com/page.php?file=a.zip"))
        assertEquals(SheetEntry.VideoPage, SheetEntry.decide(""))
    }

    @Test
    fun `direct file record is queued with direct format marker`() {
        val record = SheetEntry.directFileRecord(
            url = "https://example.com/files/archive.zip",
            title = "archive.zip",
            id = "id-1",
            now = 1234L,
        )
        assertEquals("id-1", record.id)
        assertEquals("https://example.com/files/archive.zip", record.url)
        assertEquals("archive.zip", record.title)
        assertEquals(DownloadFormat.DIRECT, record.format)
        assertEquals(DownloadStatus.QUEUED, record.status)
        assertEquals(1234L, record.createdAt)
        assertEquals(0, record.progressPercent)
        assertEquals(0L, record.speedBytesPerSec)
        assertNull(record.thumbnailUrl)
        assertNull(record.completedAt)
        assertNull(record.errorMessage)
    }
}
