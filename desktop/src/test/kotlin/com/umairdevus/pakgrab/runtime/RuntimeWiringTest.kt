package com.umairdevus.pakgrab.runtime

import com.umairdevus.pakgrab.data.AppPaths
import com.umairdevus.pakgrab.engine.LocalTestServer
import com.umairdevus.pakgrab.engine.RoutingDownloadEngine
import com.umairdevus.pakgrab.model.DownloadMode
import com.umairdevus.pakgrab.model.DownloadStatus
import com.umairdevus.pakgrab.model.YoutubeAuthMode
import com.umairdevus.pakgrab.native.BridgeDownloadRequest
import com.umairdevus.pakgrab.native.LoopbackBridgeClient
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
    fun routesFileModeToDirectEngineAndCompletesRealDownload() {
        val server = LocalTestServer()
        try {
            val bytes = ByteArray(200 * 1024) { (it % 251).toByte() }
            server.resources["/file.bin"] = LocalTestServer.Resource(
                bytes = bytes,
                contentDisposition = "attachment; filename=\"server.bin\"",
            )
            val paths = AppPaths(temp.newFolder("app-data-file"))
            val runtime = AppRuntime.create(paths)
            try {
                val engine = runtime.engine
                assertTrue(engine is RoutingDownloadEngine)
                val routing = engine as RoutingDownloadEngine
                assertTrue(routing.engineFor(DownloadMode.FILE) !== routing.engineFor(DownloadMode.MP4))
                val downloadDir = temp.newFolder("downloads-file")
                runtime.settingsStore.update { it.copy(downloadFolder = downloadDir.absolutePath) }
                val record = runtime.submitUrl(
                    server.url("/file.bin"),
                    DownloadMode.FILE,
                    referrer = "https://example.com/page",
                    suggestedFilename = "custom.bin",
                ).getOrThrow()
                assertEquals(DownloadMode.FILE, record.mode)

                val deadline = System.currentTimeMillis() + 15_000
                var current = runtime.records.value.first { it.id == record.id }
                while (current.status != DownloadStatus.COMPLETED &&
                    current.status != DownloadStatus.FAILED &&
                    System.currentTimeMillis() < deadline
                ) {
                    Thread.sleep(20)
                    current = runtime.records.value.first { it.id == record.id }
                }
                assertEquals(current.errorMessage, DownloadStatus.COMPLETED, current.status)
                val out = File(downloadDir, "server.bin")
                assertTrue(out.exists())
                assertTrue(out.readBytes().contentEquals(bytes))
                assertEquals(out.absolutePath, current.filePath)
                assertEquals("https://example.com/page", current.referrer)
                assertEquals("custom.bin", current.suggestedFilename)
                assertTrue(server.requests.isNotEmpty())
                assertTrue(server.requests.all { it.referer == "https://example.com/page" })
            } finally {
                runtime.close()
            }
        } finally {
            server.close()
        }
    }

    @Test
    fun bridgeAcceptsFileDownloadWithReferrerAndFilenameThroughRuntime() {
        val server = LocalTestServer()
        try {
            val bytes = ByteArray(96 * 1024) { (it % 241).toByte() }
            server.resources["/bridge.zip"] = LocalTestServer.Resource(bytes = bytes)
            val paths = AppPaths(temp.newFolder("app-data-bridge"))
            val runtime = AppRuntime.create(paths)
            try {
                val downloadDir = temp.newFolder("downloads-bridge")
                runtime.settingsStore.update { it.copy(downloadFolder = downloadDir.absolutePath) }
                val bridgeFile = File(paths.root, "bridge.json")
                val response = LoopbackBridgeClient(bridgeFile).sendDownload(
                    BridgeDownloadRequest(
                        url = server.url("/bridge.zip"),
                        mode = DownloadMode.FILE,
                        referrer = "https://example.com/source",
                        filename = "browser-name.zip",
                    ),
                )
                assertEquals("ok", response.status)

                val deadline = System.currentTimeMillis() + 15_000
                val recordId = runtime.records.value.firstOrNull { it.url == server.url("/bridge.zip") }?.id
                    ?: throw AssertionError("download record was not created")
                var current = runtime.records.value.first { it.id == recordId }
                while (current.status != DownloadStatus.COMPLETED &&
                    current.status != DownloadStatus.FAILED &&
                    System.currentTimeMillis() < deadline
                ) {
                    Thread.sleep(20)
                    current = runtime.records.value.first { it.id == recordId }
                }
                assertEquals(current.errorMessage, DownloadStatus.COMPLETED, current.status)
                assertEquals(DownloadMode.FILE, current.mode)
                assertEquals("https://example.com/source", current.referrer)
                assertEquals("browser-name.zip", current.suggestedFilename)
                assertEquals("browser-name.zip", current.title)
                val out = File(downloadDir, "browser-name.zip")
                assertTrue(out.exists())
                assertTrue(out.readBytes().contentEquals(bytes))
                assertTrue(server.requests.all { it.referer == "https://example.com/source" })
            } finally {
                runtime.close()
            }
        } finally {
            server.close()
        }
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
