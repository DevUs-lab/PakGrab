package com.umairdevus.pakgrab.queue

import com.umairdevus.pakgrab.data.DownloadStore
import com.umairdevus.pakgrab.data.SettingsStore
import com.umairdevus.pakgrab.engine.DirectHttpDownloadEngine
import com.umairdevus.pakgrab.engine.DownloadEngine
import com.umairdevus.pakgrab.engine.EngineHandle
import com.umairdevus.pakgrab.engine.LocalTestServer
import com.umairdevus.pakgrab.engine.EngineListener
import com.umairdevus.pakgrab.engine.EngineRequest
import com.umairdevus.pakgrab.engine.ProgressUpdate
import com.umairdevus.pakgrab.log.DownloadLogger
import com.umairdevus.pakgrab.model.DownloadMode
import com.umairdevus.pakgrab.model.DownloadRecord
import com.umairdevus.pakgrab.model.DownloadStatus
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicInteger

class DownloadControllerTest {

    @get:Rule
    val temp = TemporaryFolder()

    private class FakeEngine : DownloadEngine {
        val requests = mutableListOf<EngineRequest>()
        val listeners = mutableMapOf<String, EngineListener>()
        val handles = mutableMapOf<String, FakeHandle>()
        override fun start(request: EngineRequest, listener: EngineListener): EngineHandle {
            requests += request
            listeners[request.downloadId] = listener
            return FakeHandle().also { handles[request.downloadId] = it }
        }
        fun emitProgress(id: String, update: ProgressUpdate) = listeners.getValue(id).onProgress(update)
        fun emitPath(id: String, path: String) = listeners.getValue(id).onFilePath(path)
        fun exit(id: String, code: Int, error: String? = null) = listeners.getValue(id).onExit(code, error)
    }

    private class FakeHandle : EngineHandle {
        var stopped = false
        override fun stop() { stopped = true }
    }

    private class Fixture(
        val engine: FakeEngine,
        val store: DownloadStore,
        val settings: SettingsStore,
        val controller: DownloadController,
        val defaultDir: File,
    )

    private fun fixture(concurrency: Int = 2, storeFile: File? = null): Fixture {
        val defaultDir = File(temp.root, "default-downloads")
        val store = DownloadStore(storeFile ?: File(temp.root, "history.json"))
        val settings = SettingsStore(File(temp.root, "settings.json"))
        settings.update { it.copy(concurrentDownloads = concurrency) }
        val engine = FakeEngine()
        val controller = DownloadController(
            store = store,
            settingsStore = settings,
            engine = engine,
            logger = DownloadLogger(File(temp.root, "logs")),
            defaultDownloadDir = { defaultDir },
            idGenerator = { "id-${idSeq.incrementAndGet()}" },
            clock = { 123456789L },
        )
        return Fixture(engine, store, settings, controller, defaultDir)
    }

    private val idSeq = AtomicInteger(0)

    @Test
    fun enqueueStartsEngineTracksProgressFileAndCompletion() {
        val f = fixture()
        val record = f.controller.enqueue("https://example.com/watch?v=1", DownloadMode.MP4, "137+140", "My Video")
        assertEquals(DownloadStatus.DOWNLOADING, f.store.get(record.id)!!.status)
        val request = f.engine.requests.single()
        assertEquals("https://example.com/watch?v=1", request.url)
        assertEquals(DownloadMode.MP4, request.mode)
        assertEquals("137+140", request.formatId)
        assertEquals(f.defaultDir, request.outputDir)
        assertEquals(16, request.concurrentFragments)

        f.engine.emitProgress(record.id, ProgressUpdate(percent = 33.5, speedBytesPerSec = 2048, etaSeconds = 9))
        val progressed = f.store.get(record.id)!!
        assertEquals(33.5, progressed.progressPercent, 0.001)
        assertEquals(2048L, progressed.speedBytesPerSec)
        assertEquals(9L, progressed.etaSeconds)

        f.engine.emitPath(record.id, "/videos/a.mp4")
        assertEquals("/videos/a.mp4", f.store.get(record.id)!!.filePath)

        f.engine.exit(record.id, 0)
        val completed = f.store.get(record.id)!!
        assertEquals(DownloadStatus.COMPLETED, completed.status)
        assertEquals(100.0, completed.progressPercent, 0.001)
        assertEquals(123456789L, completed.completedAt)
        assertEquals("/videos/a.mp4", completed.filePath)
    }

    @Test
    fun failedDownloadStoresErrorMessageAndRetryStartsAgain() {
        val f = fixture()
        val record = f.controller.enqueue("https://example.com/v", DownloadMode.MP3)
        f.engine.exit(record.id, 1, "ERROR: connection timed out")
        val failed = f.store.get(record.id)!!
        assertEquals(DownloadStatus.FAILED, failed.status)
        assertEquals("ERROR: connection timed out", failed.errorMessage)

        f.controller.retry(record.id)
        assertEquals(DownloadStatus.DOWNLOADING, f.store.get(record.id)!!.status)
        assertEquals(2, f.engine.requests.size)
        assertEquals(DownloadMode.MP3, f.engine.requests.last().mode)
    }

    @Test
    fun fileModePassesReferrerAndSuggestedFilenameToEngineAndStore() {
        val f = fixture()
        val record = f.controller.enqueue(
            "https://example.com/file.zip",
            DownloadMode.FILE,
            referrer = "https://example.com/page",
            suggestedFilename = "  setup.zip  ",
        )
        assertEquals(DownloadMode.FILE, record.mode)
        assertEquals("https://example.com/page", record.referrer)
        assertEquals("setup.zip", record.suggestedFilename)
        val request = f.engine.requests.single()
        assertEquals(DownloadMode.FILE, request.mode)
        assertEquals("https://example.com/page", request.referrer)
        assertEquals("setup.zip", request.suggestedFilename)
        val stored = f.store.get(record.id)!!
        assertEquals(DownloadMode.FILE, stored.mode)
        assertEquals("https://example.com/page", stored.referrer)
        assertEquals("setup.zip", stored.suggestedFilename)
    }

    @Test
    fun invalidReferrerAndBlankFilenameAreDroppedBeforeEngine() {
        val f = fixture()
        val record = f.controller.enqueue(
            "https://example.com/file.zip",
            DownloadMode.FILE,
            referrer = "javascript:alert(1)",
            suggestedFilename = "   ",
        )
        assertNull(record.referrer)
        assertNull(record.suggestedFilename)
        val request = f.engine.requests.single()
        assertNull(request.referrer)
        assertNull(request.suggestedFilename)
    }

    @Test
    fun fileModeNetworkFailureIsRetriedWhenNetworkReturns() {
        val f = fixture()
        val record = f.controller.enqueue("https://example.com/file.zip", DownloadMode.FILE)
        f.engine.exit(record.id, -1, "Network error: connection reset")
        assertEquals(DownloadStatus.FAILED, f.store.get(record.id)!!.status)

        f.controller.onNetworkRegained()
        assertEquals(DownloadStatus.DOWNLOADING, f.store.get(record.id)!!.status)
        assertEquals(2, f.engine.requests.size)
        assertEquals(DownloadMode.FILE, f.engine.requests.last().mode)
    }

    @Test
    fun invalidUrlIsRejectedWithoutCreatingRecord() {
        val f = fixture()
        val failure = runCatching { f.controller.enqueue("not a url", DownloadMode.MP4) }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
        assertTrue(f.store.records.value.isEmpty())
        assertTrue(f.engine.requests.isEmpty())
    }

    @Test
    fun respectsConcurrencyLimitAndDrainsPendingQueue() {
        val f = fixture(concurrency = 1)
        val first = f.controller.enqueue("https://example.com/1", DownloadMode.MP4)
        val second = f.controller.enqueue("https://example.com/2", DownloadMode.MP4)
        assertEquals(listOf(first.id), f.engine.requests.map { it.downloadId })
        assertEquals(DownloadStatus.QUEUED, f.store.get(second.id)!!.status)

        f.engine.exit(first.id, 0)
        assertEquals(DownloadStatus.COMPLETED, f.store.get(first.id)!!.status)
        assertEquals(DownloadStatus.DOWNLOADING, f.store.get(second.id)!!.status)
        assertEquals(listOf(first.id, second.id), f.engine.requests.map { it.downloadId })
    }

    @Test
    fun pauseStopsProcessAndResumeRequeuesWithFreshRun() {
        val f = fixture()
        val record = f.controller.enqueue("https://example.com/v", DownloadMode.MP4)
        f.engine.emitProgress(record.id, ProgressUpdate(percent = 40.0, speedBytesPerSec = 100, etaSeconds = 5))

        f.controller.pause(record.id)
        assertTrue(f.engine.handles.getValue(record.id).stopped)
        assertFalse(f.store.get(record.id)!!.status == DownloadStatus.DOWNLOADING)
        val paused = f.store.get(record.id)!!
        assertEquals(DownloadStatus.PAUSED, paused.status)
        assertEquals(0L, paused.speedBytesPerSec)
        assertEquals(null, paused.etaSeconds)
        assertEquals(40.0, paused.progressPercent, 0.001)

        // A late exit from the stopped process must not flip the state.
        f.engine.exit(record.id, 143, "killed")
        assertEquals(DownloadStatus.PAUSED, f.store.get(record.id)!!.status)

        f.controller.resume(record.id)
        assertEquals(DownloadStatus.DOWNLOADING, f.store.get(record.id)!!.status)
        assertEquals(2, f.engine.requests.size)
        assertEquals(40.0, f.store.get(record.id)!!.progressPercent, 0.001)
    }

    @Test
    fun cancelMarksCancelledAndStopsPendingAndActiveItems() {
        val f = fixture(concurrency = 1)
        val first = f.controller.enqueue("https://example.com/1", DownloadMode.MP4)
        val second = f.controller.enqueue("https://example.com/2", DownloadMode.MP4)
        f.controller.cancel(second.id)
        assertEquals(DownloadStatus.CANCELLED, f.store.get(second.id)!!.status)
        f.controller.cancel(first.id)
        assertTrue(f.engine.handles.getValue(first.id).stopped)
        assertEquals(DownloadStatus.CANCELLED, f.store.get(first.id)!!.status)
        // Cancelling the first must not start the already cancelled pending item.
        assertTrue(f.engine.requests.none { it.downloadId == second.id })
    }

    @Test
    fun removeRefusesActiveAndDeletesIdleRecord() {
        val f = fixture()
        val record = f.controller.enqueue("https://example.com/v", DownloadMode.MP4)
        assertFalse(f.controller.remove(record.id))
        f.engine.exit(record.id, 0)
        assertTrue(f.controller.remove(record.id))
        assertTrue(f.store.get(record.id) == null)
    }

    @Test
    fun configuredDownloadFolderIsUsed() {
        val f = fixture()
        val custom = temp.newFolder("custom-folder")
        f.settings.update { it.copy(downloadFolder = custom.absolutePath) }
        f.controller.enqueue("https://example.com/v", DownloadMode.MP4)
        assertEquals(custom, f.engine.requests.single().outputDir)
    }

    @Test
    fun fragmentConnectionSettingIsPassedToEngine() {
        val f = fixture()
        f.settings.update { it.copy(fragmentConnections = 32) }
        f.controller.enqueue("https://example.com/v", DownloadMode.MP4)
        assertEquals(32, f.engine.requests.single().concurrentFragments)
    }

    @Test
    fun speedLimitSettingIsPassedToBothVideoAndFileEnginesAsBytesPerSecond() {
        val f = fixture(concurrency = 5)
        f.controller.enqueue("https://example.com/v", DownloadMode.MP4)
        assertEquals(0L, f.engine.requests.last().speedLimitBytesPerSec)

        f.settings.update { it.copy(speedLimitKbps = 512) }
        f.controller.enqueue("https://example.com/v2", DownloadMode.MP4)
        assertEquals(512L * 1024L, f.engine.requests.last().speedLimitBytesPerSec)
        f.controller.enqueue("https://example.com/file.zip", DownloadMode.FILE)
        val fileRequest = f.engine.requests.last()
        assertEquals(DownloadMode.FILE, fileRequest.mode)
        assertEquals(512L * 1024L, fileRequest.speedLimitBytesPerSec)

        f.settings.update { it.copy(speedLimitKbps = 0) }
        f.controller.enqueue("https://example.com/v3", DownloadMode.MP4)
        assertEquals(0L, f.engine.requests.last().speedLimitBytesPerSec)
    }

    @Test
    fun networkRegainedRetriesOnlyNetworkFailures() {
        val f = fixture()
        val networkFail = f.controller.enqueue("https://example.com/1", DownloadMode.MP4)
        f.engine.exit(networkFail.id, 1, "ERROR: connection timed out")
        val otherFail = f.controller.enqueue("https://example.com/2", DownloadMode.MP4)
        f.engine.exit(otherFail.id, 1, "ERROR: DRM protected content")
        val paused = f.controller.enqueue("https://example.com/3", DownloadMode.MP4)
        f.controller.pause(paused.id)

        val before = f.engine.requests.size
        f.controller.onNetworkRegained()
        assertEquals(DownloadStatus.DOWNLOADING, f.store.get(networkFail.id)!!.status)
        assertEquals(DownloadStatus.FAILED, f.store.get(otherFail.id)!!.status)
        assertEquals(DownloadStatus.PAUSED, f.store.get(paused.id)!!.status)
        assertEquals(before + 1, f.engine.requests.size)
    }

    @Test
    fun networkRegainedDoesNotAutoRetryVpnBlockedDownloads() {
        val f = fixture()
        val blocked = f.controller.enqueue("https://example.com/blocked", DownloadMode.MP4)
        f.engine.exit(blocked.id, 1, "ERROR: HTTP Error 403: Forbidden")
        val before = f.engine.requests.size
        f.controller.onNetworkRegained()
        assertEquals(DownloadStatus.FAILED, f.store.get(blocked.id)!!.status)
        assertEquals(before, f.engine.requests.size)
    }

    @Test
    fun startupNormalizesInterruptedRecordsAndShutdownPausesActive() {
        val file = File(temp.root, "history.json")
        val first = fixture(storeFile = file)
        val active = first.controller.enqueue("https://example.com/1", DownloadMode.MP4)
        first.controller.shutdown()
        assertTrue(first.engine.handles.getValue(active.id).stopped)
        assertEquals(DownloadStatus.PAUSED, first.store.get(active.id)!!.status)

        // Simulate a crash leaving DOWNLOADING/QUEUED rows on disk.
        val store = DownloadStore(file)
        store.update(active.id) { it.copy(status = DownloadStatus.DOWNLOADING) }
        val engine = FakeEngine()
        DownloadController(
            store = store,
            settingsStore = SettingsStore(File(temp.root, "settings.json")),
            engine = engine,
            logger = DownloadLogger(File(temp.root, "logs")),
            defaultDownloadDir = { File(temp.root, "d") },
        )
        assertEquals(DownloadStatus.PAUSED, store.get(active.id)!!.status)
        assertTrue(engine.requests.isEmpty())
    }

    @Test
    fun fileDownloadAutoResumesWhenServerComesBackAfterNetworkError() {
        val downloadDir = temp.newFolder("reconnect-downloads")
        val store = DownloadStore(File(temp.root, "reconnect-history.json"))
        val settings = SettingsStore(File(temp.root, "reconnect-settings.json"))
        settings.update { it.copy(downloadFolder = downloadDir.absolutePath) }
        val engine = DirectHttpDownloadEngine(
            logger = DownloadLogger(temp.newFolder("reconnect-logs")),
            maxRetries = 0,
            retryDelayMs = 10L,
            progressIntervalMs = 10L,
        )
        val controller = DownloadController(
            store = store,
            settingsStore = settings,
            engine = engine,
            logger = DownloadLogger(temp.newFolder("reconnect-controller-logs")),
            defaultDownloadDir = { downloadDir },
            idGenerator = { "reconnect-1" },
        )
        val port = ServerSocket(0).use { it.localPort }
        val url = "http://127.0.0.1:$port/file.bin"
        val record = controller.enqueue(url, DownloadMode.FILE)
        val deadline = System.currentTimeMillis() + 15_000
        var current = store.get(record.id)!!
        while (current.status == DownloadStatus.DOWNLOADING || current.status == DownloadStatus.QUEUED) {
            if (System.currentTimeMillis() > deadline) throw AssertionError("download did not fail in time")
            Thread.sleep(20)
            current = store.get(record.id)!!
        }
        assertEquals(DownloadStatus.FAILED, current.status)
        assertTrue(
            current.errorMessage.orEmpty(),
            current.errorMessage.orEmpty().startsWith("Network error"),
        )

        val bytes = ByteArray(128 * 1024) { (it % 239).toByte() }
        val server = LocalTestServer(port)
        try {
            server.resources["/file.bin"] = LocalTestServer.Resource(bytes = bytes)
            controller.onNetworkRegained()
            val resumeDeadline = System.currentTimeMillis() + 15_000
            current = store.get(record.id)!!
            while (current.status != DownloadStatus.COMPLETED && current.status != DownloadStatus.FAILED) {
                if (System.currentTimeMillis() > resumeDeadline) {
                    throw AssertionError("download did not finish after reconnect: ${current.status} ${current.errorMessage}")
                }
                Thread.sleep(20)
                current = store.get(record.id)!!
            }
            assertEquals(current.errorMessage, DownloadStatus.COMPLETED, current.status)
            val out = File(downloadDir, "file.bin")
            assertTrue(out.exists())
            assertTrue(out.readBytes().contentEquals(bytes))
            assertEquals(out.absolutePath, current.filePath)
        } finally {
            server.close()
        }
    }

    @Test
    fun networkWatcherCallsOnOnlineOnlyOnOfflineToOnlineTransition() {
        var online = false
        val calls = AtomicInteger(0)
        val latch = java.util.concurrent.CountDownLatch(1)
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default)
        val watcher = NetworkWatcher(
            scope = scope,
            intervalMs = 10L,
            provider = NetworkStateProvider { online },
            onOnline = {
                calls.incrementAndGet()
                latch.countDown()
            },
        )
        watcher.start()
        Thread.sleep(30)
        assertEquals(0, calls.get())
        online = true
        assertTrue(latch.await(2, java.util.concurrent.TimeUnit.SECONDS))
        Thread.sleep(50)
        assertEquals(1, calls.get())
        watcher.stop()
        scope.cancel()
    }
}
