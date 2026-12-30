package com.umairdevus.pakgrab.runtime

import com.umairdevus.pakgrab.data.AppPaths
import com.umairdevus.pakgrab.model.DownloadMode
import com.umairdevus.pakgrab.model.YoutubeAuthMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RuntimeWiringTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun createsStoresStartsAndStopsBridgeAndRejectsInvalidUrl() {
        val paths = AppPaths(temp.newFolder("app-data"))
        val runtime = AppRuntime.create(paths)
        try {
            assertTrue(runtime.settings.value.notificationsEnabled)
            assertTrue(File(paths.root, "bridge.json").exists())

            val invalid = runtime.submitUrl("file:///etc/passwd", DownloadMode.MP4)
            assertTrue(invalid.isFailure)
            assertTrue(runtime.records.value.isEmpty())

            runtime.settingsStore.update { it.copy(concurrentDownloads = 99, fragmentConnections = 999) }
            assertTrue(runtime.settings.value.concurrentDownloads == 5)
            assertTrue(runtime.settings.value.fragmentConnections == 32)
            assertTrue(File(paths.root, "settings.json").exists())
        } finally {
            runtime.close()
        }
        assertFalse(File(paths.root, "bridge.json").exists())
    }

    @Test
    fun importsCookiesIntoAppDataAndRemovesThemWithoutWritingValuesToSettings() {
        val paths = AppPaths(temp.newFolder("app-data-auth"))
        val source = temp.newFile("exported-cookies.txt").apply {
            writeText(
                "# Netscape HTTP Cookie File\n" +
                    ".youtube.com\tTRUE\t/\tTRUE\t0\tSID\tSECRET_COOKIE_VALUE\n",
            )
        }
        val runtime = AppRuntime.create(paths)
        try {
            val result = runtime.importYoutubeCookies(source)
            assertTrue(result.message, result.ok)
            assertTrue(paths.cookiesFile.isFile)
            assertEquals(YoutubeAuthMode.COOKIES_FILE, runtime.settings.value.youtubeAuth.mode)
            assertTrue(runtime.hasActiveYoutubeAuth())
            val settingsJson = File(paths.root, "settings.json").readText()
            assertFalse(settingsJson.contains("SECRET_COOKIE_VALUE"))
            assertFalse(result.message.contains("SECRET_COOKIE_VALUE"))

            assertTrue(runtime.removeYoutubeAuth())
            assertFalse(paths.cookiesFile.exists())
            assertEquals(YoutubeAuthMode.NONE, runtime.settings.value.youtubeAuth.mode)
            assertFalse(runtime.hasActiveYoutubeAuth())
            assertFalse(File(paths.root, "settings.json").readText().contains("SECRET_COOKIE_VALUE"))

            val bad = temp.newFile("bad-cookies.txt").apply { writeText("not cookies") }
            val rejected = runtime.importYoutubeCookies(bad)
            assertFalse(rejected.ok)
            assertEquals(YoutubeAuthMode.NONE, runtime.settings.value.youtubeAuth.mode)
        } finally {
            runtime.close()
        }
    }
}
