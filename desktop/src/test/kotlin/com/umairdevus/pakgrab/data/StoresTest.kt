package com.umairdevus.pakgrab.data

import com.umairdevus.pakgrab.model.AppSettings
import com.umairdevus.pakgrab.model.BrowserKind
import com.umairdevus.pakgrab.model.DownloadMode
import com.umairdevus.pakgrab.model.DownloadRecord
import com.umairdevus.pakgrab.model.DownloadStatus
import com.umairdevus.pakgrab.model.ThemeMode
import com.umairdevus.pakgrab.model.YoutubeAuth
import com.umairdevus.pakgrab.model.YoutubeAuthMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StoresTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun record(id: String, title: String = "Title $id", url: String = "https://example.com/$id") =
        DownloadRecord(
            id = id,
            url = url,
            title = title,
            mode = DownloadMode.MP4,
            formatId = "best",
            createdAt = 1000L,
            etaSeconds = 42L,
            errorMessage = "none",
        )

    @Test
    fun downloadStorePersistsAndUpdatesRecords() {
        val file = temp.newFile("history.json").also { it.delete() }
        val store = DownloadStore(file)
        store.upsert(record("a"))
        store.upsert(record("b"))
        store.update("a") {
            it.copy(status = DownloadStatus.DOWNLOADING, progressPercent = 55.5, speedBytesPerSec = 1234L)
        }

        val reloaded = DownloadStore(file)
        assertEquals(2, reloaded.records.value.size)
        val a = reloaded.get("a")!!
        assertEquals(DownloadStatus.DOWNLOADING, a.status)
        assertEquals(55.5, a.progressPercent, 0.001)
        assertEquals(1234L, a.speedBytesPerSec)
        assertEquals(42L, a.etaSeconds)
        assertEquals("none", a.errorMessage)
        assertEquals(DownloadMode.MP4, a.mode)
    }

    @Test
    fun downloadStoreSearchesTitleAndUrlCaseInsensitively() {
        val file = temp.newFile("history.json").also { it.delete() }
        val store = DownloadStore(file)
        store.upsert(record("1", title = "Cooking Pasta", url = "https://example.com/pasta"))
        store.upsert(record("2", title = "Mountain Hike", url = "https://example.com/hike"))
        store.upsert(record("3", title = "Pasta Again", url = "https://example.com/pasta2"))

        assertEquals(listOf("1", "3"), store.search("PASTA").map { it.id }.sorted())
        assertEquals(listOf("2"), store.search("example.com/hike").map { it.id })
        assertEquals(3, store.search("").size)
        assertTrue(store.search("missing").isEmpty())
    }

    @Test
    fun downloadStoreRemovesRecordAndIgnoresCorruptFile() {
        val file = temp.newFile("history.json").also { it.delete() }
        val store = DownloadStore(file)
        store.upsert(record("a"))
        store.remove("a")
        assertNull(store.get("a"))
        assertTrue(DownloadStore(file).records.value.isEmpty())

        file.writeText("{not valid json")
        assertTrue(DownloadStore(file).records.value.isEmpty())
    }

    @Test
    fun settingsStorePersistsAndClampsConcurrency() {
        val file = temp.newFile("settings.json").also { it.delete() }
        val store = SettingsStore(file)
        assertEquals(AppSettings(), store.current)

        store.update {
            it.copy(
                theme = ThemeMode.DARK,
                downloadFolder = "/tmp/videos",
                concurrentDownloads = 4,
                fragmentConnections = 28,
                clipboardDetection = false,
                autoUpdateYtDlp = false,
                ytDlpPath = "/opt/yt-dlp",
                youtubeAuth = YoutubeAuth(YoutubeAuthMode.BROWSER, BrowserKind.EDGE, "Profile 1"),
            )
        }
        val reloaded = SettingsStore(file).current
        assertEquals(ThemeMode.DARK, reloaded.theme)
        assertEquals("/tmp/videos", reloaded.downloadFolder)
        assertEquals(4, reloaded.concurrentDownloads)
        assertEquals(28, reloaded.fragmentConnections)
        assertEquals(false, reloaded.clipboardDetection)
        assertEquals(false, reloaded.autoUpdateYtDlp)
        assertEquals("/opt/yt-dlp", reloaded.ytDlpPath)
        assertEquals(YoutubeAuth(YoutubeAuthMode.BROWSER, BrowserKind.EDGE, "Profile 1"), reloaded.youtubeAuth)

        val clamped = SettingsStore(file).update {
            it.copy(concurrentDownloads = 99, fragmentConnections = 999)
        }
        assertEquals(5, clamped.concurrentDownloads)
        assertEquals(32, clamped.fragmentConnections)
        assertEquals(1, SettingsStore(file).update { it.copy(fragmentConnections = 0) }.fragmentConnections)
    }

    @Test
    fun settingsWithoutYoutubeAuthFieldFallBackToDefaults() {
        val file = temp.newFile("legacy-settings.json")
        file.writeText("""{"theme":"DARK","concurrentDownloads":3}""")
        val settings = SettingsStore(file).current
        assertEquals(ThemeMode.DARK, settings.theme)
        assertEquals(YoutubeAuth(), settings.youtubeAuth)
        assertEquals(16, settings.fragmentConnections)
    }

    @Test
    fun settingsStoreFallsBackOnCorruptFile() {
        val file = temp.newFile("settings.json")
        file.writeText("garbage")
        assertEquals(AppSettings(), SettingsStore(file).current)
    }
}
