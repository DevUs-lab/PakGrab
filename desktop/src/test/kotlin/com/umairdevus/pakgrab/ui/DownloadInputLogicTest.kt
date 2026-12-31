package com.umairdevus.pakgrab.ui

import com.umairdevus.pakgrab.model.DownloadMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadInputLogicTest {

    @Test
    fun directFileLinksAutoSelectFileMode() {
        val decision = DownloadInputLogic.modeAfterUrlChange(
            url = "https://example.com/files/setup.exe",
            currentMode = DownloadMode.MP4,
            autoSelectedFile = false,
        )
        assertEquals(DownloadMode.FILE, decision.mode)
        assertTrue(decision.autoSelectedFile)
        assertEquals(
            DownloadMode.FILE,
            DownloadInputLogic.modeAfterUrlChange(
                url = "https://cdn.example.com/archive.tar.gz",
                currentMode = DownloadMode.MP3,
                autoSelectedFile = false,
            ).mode,
        )
    }

    @Test
    fun normalVideoLinksKeepTheCurrentMode() {
        val decision = DownloadInputLogic.modeAfterUrlChange(
            url = "https://www.youtube.com/watch?v=abc",
            currentMode = DownloadMode.MP3,
            autoSelectedFile = false,
        )
        assertEquals(DownloadMode.MP3, decision.mode)
        assertFalse(decision.autoSelectedFile)
    }

    @Test
    fun autoSelectedFileRevertsWhenLinkChangesButManualFileStays() {
        val reverted = DownloadInputLogic.modeAfterUrlChange(
            url = "https://www.youtube.com/watch?v=abc",
            currentMode = DownloadMode.FILE,
            autoSelectedFile = true,
        )
        assertEquals(DownloadMode.MP4, reverted.mode)
        assertFalse(reverted.autoSelectedFile)

        val manual = DownloadInputLogic.modeAfterUrlChange(
            url = "https://www.youtube.com/watch?v=abc",
            currentMode = DownloadMode.FILE,
            autoSelectedFile = false,
        )
        assertEquals(DownloadMode.FILE, manual.mode)
        assertFalse(manual.autoSelectedFile)
    }

    @Test
    fun invalidOrBlankLinksDoNotAutoSelectFileAndAreNotFetched() {
        val decision = DownloadInputLogic.modeAfterUrlChange(
            url = "file:///etc/passwd",
            currentMode = DownloadMode.MP4,
            autoSelectedFile = false,
        )
        assertEquals(DownloadMode.MP4, decision.mode)
        assertFalse(decision.autoSelectedFile)
        assertFalse(DownloadInputLogic.isDirectFileUrl("file:///etc/passwd"))
        assertFalse(DownloadInputLogic.isDirectFileUrl("https://example.com/file.zip extra"))
        assertFalse(DownloadInputLogic.shouldFetchInfo("", DownloadMode.MP4))
        assertFalse(DownloadInputLogic.shouldFetchInfo("not a url", DownloadMode.MP4))
        assertFalse(DownloadInputLogic.shouldFetchInfo("https://example.com/a.zip", DownloadMode.FILE))
    }

    @Test
    fun infoIsFetchedForVideoModesOnly() {
        val url = "https://www.youtube.com/watch?v=abc"
        assertTrue(DownloadInputLogic.shouldFetchInfo(url, DownloadMode.MP4))
        assertTrue(DownloadInputLogic.shouldFetchInfo(url, DownloadMode.MP3))
        assertFalse(DownloadInputLogic.shouldFetchInfo(url, DownloadMode.FILE))
        assertFalse(DownloadInputLogic.isDirectFileUrl("https://example.com/page"))
    }

    @Test
    fun formatIdIsOnlyUsedForMp4() {
        assertEquals("137+140", DownloadInputLogic.formatIdFor(DownloadMode.MP4, "137+140"))
        assertNull(DownloadInputLogic.formatIdFor(DownloadMode.MP3, "137+140"))
        assertNull(DownloadInputLogic.formatIdFor(DownloadMode.FILE, "137+140"))
        assertNull(DownloadInputLogic.formatIdFor(DownloadMode.FILE, null))
    }

    @Test
    fun filePreviewNameComesFromUrlAndFallsBackSafely() {
        assertEquals(
            "my report.pdf",
            DownloadInputLogic.filePreviewName("https://example.com/docs/my%20report.pdf?token=secret"),
        )
        assertEquals(
            "download",
            DownloadInputLogic.filePreviewName("https://example.com/"),
        )
        assertNull(DownloadInputLogic.filePreviewName(""))
        assertNull(DownloadInputLogic.filePreviewName("not a url"))
        assertEquals(
            "_con.txt",
            DownloadInputLogic.filePreviewName("https://example.com/con.txt"),
        )
    }
}
