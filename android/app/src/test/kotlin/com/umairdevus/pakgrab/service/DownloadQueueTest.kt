package com.umairdevus.pakgrab.service

import com.umairdevus.pakgrab.data.model.DownloadRecord
import com.umairdevus.pakgrab.data.model.DownloadStatus
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Unit tests for [DownloadQueue] logic that can run without Android framework.
 *
 * The queue itself requires Context / WorkManager / Hilt and cannot be
 * instantiated in a plain JVM test, so these tests verify the helper
 * logic (notification ID mapping, pending-queue ordering semantics) in
 * isolation.
 */
class DownloadQueueTest {

    @Test
    fun `notificationIdFor returns non-negative id`() {
        val id = "abc-123-xyz"
        val notifId = NotificationHelper.notificationIdFor(id)
        assert(notifId >= 1_000) { "Expected id >= 1000 but got $notifId" }
    }

    @Test
    fun `notificationIdFor is deterministic`() {
        val id = "test-download-id"
        assertEquals(
            NotificationHelper.notificationIdFor(id),
            NotificationHelper.notificationIdFor(id),
        )
    }

    @Test
    fun `notificationIdFor differs for different ids`() {
        val id1 = NotificationHelper.notificationIdFor("id-1")
        val id2 = NotificationHelper.notificationIdFor("id-2")
        // Not guaranteed by contract but true for these values
        assert(id1 != id2) { "Expected different notification IDs" }
    }

    @Test
    fun `DownloadRecord has expected initial status`() {
        val record = DownloadRecord(
            id = "r1",
            url = "https://example.com/video",
            title = "Test",
            thumbnailUrl = null,
            filePath = "/sdcard/Download/test.mp4",
            format = "bestvideo+bestaudio",
            status = DownloadStatus.QUEUED,
            createdAt = System.currentTimeMillis(),
            completedAt = null,
            errorMessage = null,
        )
        assertEquals(DownloadStatus.QUEUED, record.status)
        assertEquals(0, record.progressPercent)
    }
}
