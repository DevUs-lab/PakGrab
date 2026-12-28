package com.umairdevus.pakgrab.notify

import com.umairdevus.pakgrab.model.DownloadRecord
import com.umairdevus.pakgrab.model.DownloadStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadNotifierTest {

    private fun record(id: String, status: DownloadStatus, error: String? = null) =
        DownloadRecord(id = id, url = "https://example.com/v", title = "My Video", status = status, errorMessage = error)

    @Test
    fun notifiesOnCompletedAndFailedTransitionsOnly() {
        val messages = mutableListOf<Pair<String, String>>()
        val notifier = DownloadNotifier(notifier = { title, message -> messages += title to message })

        // First snapshot records existing state and must not notify.
        notifier.onRecords(listOf(record("done", DownloadStatus.DOWNLOADING)))
        assertTrue(messages.isEmpty())

        notifier.onRecords(listOf(record("done", DownloadStatus.COMPLETED)))
        assertEquals(1, messages.size)
        assertEquals("Download complete", messages[0].first)
        assertEquals("My Video", messages[0].second)

        // Same status again does not notify twice.
        notifier.onRecords(listOf(record("done", DownloadStatus.COMPLETED)))
        assertEquals(1, messages.size)

        notifier.onRecords(
            listOf(
                record("done", DownloadStatus.COMPLETED),
                record("bad", DownloadStatus.DOWNLOADING),
            ),
        )
        notifier.onRecords(
            listOf(
                record("done", DownloadStatus.COMPLETED),
                record("bad", DownloadStatus.FAILED, "ERROR: connection timed out"),
            ),
        )
        assertEquals(2, messages.size)
        assertEquals("Download failed", messages[1].first)
        assertTrue(messages[1].second.contains("Network problem"))
    }

    @Test
    fun respectsDisabledSetting() {
        val messages = mutableListOf<String>()
        var enabled = false
        val notifier = DownloadNotifier(notifier = { title, _ -> messages += title }, enabled = { enabled })
        notifier.onRecords(listOf(record("a", DownloadStatus.DOWNLOADING)))
        notifier.onRecords(listOf(record("a", DownloadStatus.COMPLETED)))
        assertTrue(messages.isEmpty())

        enabled = true
        notifier.onRecords(listOf(record("a", DownloadStatus.COMPLETED), record("b", DownloadStatus.DOWNLOADING)))
        notifier.onRecords(listOf(record("a", DownloadStatus.COMPLETED), record("b", DownloadStatus.COMPLETED)))
        assertEquals(listOf("Download complete"), messages)
    }

    @Test
    fun newRecordThatCompletesBeforeFirstSeenIsNotAnnounced() {
        val messages = mutableListOf<String>()
        val notifier = DownloadNotifier(notifier = { title, _ -> messages += title })
        notifier.onRecords(listOf(record("instant", DownloadStatus.COMPLETED)))
        assertTrue(messages.isEmpty())
    }
}
