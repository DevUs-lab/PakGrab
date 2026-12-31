package com.umairdevus.pakgrab.engine

import com.umairdevus.pakgrab.model.DownloadMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RoutingDownloadEngineTest {

    @get:Rule
    val temp = TemporaryFolder()

    private class FakeHandle : EngineHandle {
        var stopped = false
        override fun stop() {
            stopped = true
        }
    }

    private class RecordingEngine : DownloadEngine {
        val requests = mutableListOf<EngineRequest>()
        val handles = mutableListOf<FakeHandle>()

        override fun start(request: EngineRequest, listener: EngineListener): EngineHandle =
            FakeHandle().also {
                requests += request
                handles += it
            }
    }

    private object NoopListener : EngineListener {
        override fun onProgress(update: ProgressUpdate) = Unit
        override fun onFilePath(path: String) = Unit
        override fun onLogLine(line: String) = Unit
        override fun onExit(exitCode: Int, errorMessage: String?) = Unit
    }

    private fun request(mode: DownloadMode) = EngineRequest(
        downloadId = "dl-1",
        url = "https://example.com/file.zip",
        mode = mode,
        outputDir = File(temp.root, "out"),
    )

    @Test
    fun fileModeGoesToDirectEngine() {
        val direct = RecordingEngine()
        val ytDlp = RecordingEngine()
        val routing = RoutingDownloadEngine(direct, ytDlp)
        val handle = routing.start(request(DownloadMode.FILE), NoopListener)

        assertEquals(1, direct.requests.size)
        assertTrue(ytDlp.requests.isEmpty())
        assertSame(direct.handles.single(), handle)
        assertSame(direct, routing.engineFor(DownloadMode.FILE))
    }

    @Test
    fun videoAndAudioModesGoToYtDlp() {
        val direct = RecordingEngine()
        val ytDlp = RecordingEngine()
        val routing = RoutingDownloadEngine(direct, ytDlp)
        routing.start(request(DownloadMode.MP4), NoopListener)
        routing.start(request(DownloadMode.MP3), NoopListener)

        assertTrue(direct.requests.isEmpty())
        assertEquals(
            listOf(DownloadMode.MP4, DownloadMode.MP3),
            ytDlp.requests.map { it.mode },
        )
        assertSame(ytDlp, routing.engineFor(DownloadMode.MP4))
        assertSame(ytDlp, routing.engineFor(DownloadMode.MP3))
        assertFalse(direct === routing.engineFor(DownloadMode.MP4))
    }

    @Test
    fun requestFieldsReachTheChosenEngineUnchanged() {
        val direct = RecordingEngine()
        val routing = RoutingDownloadEngine(direct, RecordingEngine())
        val req = EngineRequest(
            downloadId = "dl-2",
            url = "https://example.com/file.bin",
            mode = DownloadMode.FILE,
            outputDir = File(temp.root, "out"),
            concurrentFragments = 8,
            referrer = "https://example.com/page",
            suggestedFilename = "setup.bin",
            speedLimitBytesPerSec = 2048L,
        )
        routing.start(req, NoopListener)
        val forwarded = direct.requests.single()
        assertSame(req, forwarded)
        assertEquals("https://example.com/page", forwarded.referrer)
        assertEquals("setup.bin", forwarded.suggestedFilename)
        assertEquals(2048L, forwarded.speedLimitBytesPerSec)
    }

    @Test
    fun stoppingTheReturnedHandleStopsTheChosenEngineJob() {
        val direct = RecordingEngine()
        val routing = RoutingDownloadEngine(direct, RecordingEngine())
        val handle = routing.start(request(DownloadMode.FILE), NoopListener)
        assertFalse(direct.handles.single().stopped)
        handle.stop()
        assertTrue(direct.handles.single().stopped)
    }
}
