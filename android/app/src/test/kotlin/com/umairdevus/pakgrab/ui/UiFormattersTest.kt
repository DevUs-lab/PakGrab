package com.umairdevus.pakgrab.ui

import com.umairdevus.pakgrab.data.model.DownloadRecord
import com.umairdevus.pakgrab.data.model.DownloadStatus
import com.umairdevus.pakgrab.data.settings.Theme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * JVM unit tests for the shared presentation helpers used by the Material 3
 * theme resolution, tablet two-pane selection logic and download/history
 * captions.
 */
class UiFormattersTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun record(id: String) = DownloadRecord(
        id = id,
        url = "https://example.com/watch?v=$id",
        title = "Title $id",
        thumbnailUrl = null,
        filePath = "",
        format = "mp4",
        status = DownloadStatus.COMPLETED,
        createdAt = 0L,
        completedAt = null,
        errorMessage = null,
    )

    // ------------------------------------------------------------------
    // Two-pane breakpoint
    // ------------------------------------------------------------------

    @Test
    fun `expanded width is only above 600 dp`() {
        assertFalse(isExpandedWidth(360f))   // phone portrait
        assertFalse(isExpandedWidth(599.9f))  // just under the breakpoint
        assertFalse(isExpandedWidth(600f))    // exactly 600 dp stays single pane
        assertTrue(isExpandedWidth(600.1f))   // just above the breakpoint
        assertTrue(isExpandedWidth(840f))     // tablet landscape
    }

    // ------------------------------------------------------------------
    // Theme resolution (same mapping PakGrabTheme applies)
    // ------------------------------------------------------------------

    @Test
    fun `dark theme choice always resolves dark`() {
        assertTrue(resolvedDarkTheme(Theme.DARK, systemInDarkTheme = false))
        assertTrue(resolvedDarkTheme(Theme.DARK, systemInDarkTheme = true))
    }

    @Test
    fun `light theme choice always resolves light`() {
        assertFalse(resolvedDarkTheme(Theme.LIGHT, systemInDarkTheme = false))
        assertFalse(resolvedDarkTheme(Theme.LIGHT, systemInDarkTheme = true))
    }

    @Test
    fun `system theme follows the platform setting`() {
        assertTrue(resolvedDarkTheme(Theme.SYSTEM, systemInDarkTheme = true))
        assertFalse(resolvedDarkTheme(Theme.SYSTEM, systemInDarkTheme = false))
    }

    // ------------------------------------------------------------------
    // Two-pane selection
    // ------------------------------------------------------------------

    @Test
    fun `selectedRecord returns the record matching the selected id`() {
        val records = listOf(record("a"), record("b"), record("c"))

        assertEquals("b", records.selectedRecord("b")?.id)
    }

    @Test
    fun `selectedRecord returns null without a selection`() {
        assertNull(listOf(record("a")).selectedRecord(null))
    }

    @Test
    fun `selectedRecord returns null when the record left the list`() {
        assertNull(listOf(record("a")).selectedRecord("deleted-id"))
        assertNull(emptyList<DownloadRecord>().selectedRecord("a"))
    }

    // ------------------------------------------------------------------
    // Progress captions
    // ------------------------------------------------------------------

    @Test
    fun `eta formatting covers seconds, minutes and hours`() {
        assertEquals("45s", formatEta(45))
        assertEquals("1m 05s", formatEta(65))
        assertEquals("59m 59s", formatEta(3_599))
        assertEquals("1h 01m", formatEta(3_675))
    }

    @Test
    fun `speed is blank while idle and formatted in MB per second otherwise`() {
        assertEquals("", formatSpeed(0))
        assertEquals("1.5 MB/s", formatSpeed(1_500_000))
        assertEquals("0.1 MB/s", formatSpeed(100_000))
    }

    @Test
    fun `progress caption joins speed and eta with a middle dot`() {
        assertEquals("", progressCaption(speedBytesPerSec = 0, etaSeconds = null))
        assertEquals("1.5 MB/s", progressCaption(speedBytesPerSec = 1_500_000, etaSeconds = null))
        assertEquals("45s", progressCaption(speedBytesPerSec = 0, etaSeconds = 45))
        assertEquals(
            "1.5 MB/s · 45s",
            progressCaption(speedBytesPerSec = 1_500_000, etaSeconds = 45),
        )
    }

    @Test
    fun `file sizes format as B, KB, MB and GB`() {
        assertEquals("0 B", formatFileSize(0))
        assertEquals("500 B", formatFileSize(500))
        assertEquals("1 KB", formatFileSize(1_000))
        assertEquals("1.5 MB", formatFileSize(1_500_000))
        assertEquals("2.0 GB", formatFileSize(2_000_000_000))
    }

    // ------------------------------------------------------------------
    // History metadata caption
    // ------------------------------------------------------------------

    @Test
    fun `history metadata shows the uppercase format label alone without file or date`() {
        assertEquals("MP4", historyMetadata(format = "mp4", completedAt = null, filePath = ""))
        assertEquals(
            "MP3",
            historyMetadata(
                format = "mp3",
                completedAt = null,
                filePath = "/nonexistent/pakgrab-test-file.mp3",
            ),
        )
    }

    @Test
    fun `history metadata appends the on-disk size only while the file exists`() {
        val file = tempFolder.newFile("video.mp4").apply { writeBytes(ByteArray(1_500) { 0 }) }

        val metadata = historyMetadata(
            format = "mp4",
            completedAt = null,
            filePath = file.absolutePath,
        )

        assertTrue(metadata.startsWith("MP4 · "))
        assertTrue(metadata.endsWith("KB"))
    }
}
