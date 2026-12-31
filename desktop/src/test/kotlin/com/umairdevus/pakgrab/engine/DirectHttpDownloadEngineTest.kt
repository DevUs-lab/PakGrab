package com.umairdevus.pakgrab.engine

import com.umairdevus.pakgrab.log.DownloadLogger
import com.umairdevus.pakgrab.model.DownloadMode
import com.umairdevus.pakgrab.util.ErrorKind
import com.umairdevus.pakgrab.util.ErrorMessages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.ServerSocket
import java.util.Random
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class DirectHttpDownloadEngineTest {

    @get:Rule
    val temp = TemporaryFolder()

    private class RecordingListener : EngineListener {
        val progress = CopyOnWriteArrayList<ProgressUpdate>()
        val paths = CopyOnWriteArrayList<String>()
        val exited = CountDownLatch(1)
        @Volatile var exitCode: Int? = null
        @Volatile var error: String? = null

        override fun onProgress(update: ProgressUpdate) {
            progress += update
        }

        override fun onFilePath(path: String) {
            paths += path
        }

        override fun onLogLine(line: String) = Unit

        override fun onExit(exitCode: Int, errorMessage: String?) {
            this.exitCode = exitCode
            this.error = errorMessage
            exited.countDown()
        }

        fun await(seconds: Long = 20): Boolean = exited.await(seconds, TimeUnit.SECONDS)
    }

    private fun randomBytes(size: Int, seed: Long): ByteArray {
        val bytes = ByteArray(size)
        Random(seed).nextBytes(bytes)
        return bytes
    }

    private fun engine(
        maxRetries: Int = 2,
        retryDelayMs: Long = 10L,
        minSegmentBytes: Long = 64L * 1024,
    ) = DirectHttpDownloadEngine(
        logger = DownloadLogger(temp.newFolder()),
        maxRetries = maxRetries,
        retryDelayMs = retryDelayMs,
        progressIntervalMs = 10L,
        minSegmentBytes = minSegmentBytes,
    )

    private fun request(
        id: String,
        url: String,
        dir: File,
        fragments: Int = 16,
        referrer: String? = null,
        suggestedFilename: String? = null,
        speedLimitBytesPerSec: Long = 0L,
    ) = EngineRequest(
        downloadId = id,
        url = url,
        mode = DownloadMode.MP4,
        outputDir = dir,
        concurrentFragments = fragments,
        referrer = referrer,
        suggestedFilename = suggestedFilename,
        speedLimitBytesPerSec = speedLimitBytesPerSec,
    )

    private fun waitUntil(timeoutMs: Long = 5_000, condition: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return true
            Thread.sleep(10)
        }
        return condition()
    }

    private fun withServer(block: (LocalTestServer) -> Unit) {
        val server = LocalTestServer()
        try {
            block(server)
        } finally {
            server.close()
        }
    }

    @Test
    fun segmentedDownloadUsesParallelRangesAndMatchesContent() = withServer { server ->
        val bytes = randomBytes(1024 * 1024, 1)
        server.resources["/big.bin"] = LocalTestServer.Resource(
            bytes = bytes,
            delayPerChunkMs = 10L,
            chunkSize = 16 * 1024,
        )
        val dir = temp.newFolder("segmented")
        val listener = RecordingListener()
        engine(minSegmentBytes = 64L * 1024).start(
            request("seg", server.url("/big.bin"), dir, fragments = 4),
            listener,
        )
        assertTrue(listener.await())
        assertEquals(0, listener.exitCode)
        assertNull(listener.error)
        val out = File(dir, "big.bin")
        assertTrue(out.exists())
        assertTrue(out.readBytes().contentEquals(bytes))
        assertTrue(server.maxConcurrentRangeResponses.get() >= 2)
        val starts = server.requests
            .filter { it.status == 206 && it.range != null && it.range != "bytes=0-0" }
            .map { Regex("""bytes=(\d+)-""").find(it.range!!)!!.groupValues[1].toLong() }
            .toSet()
        assertEquals(setOf(0L, 262144L, 524288L, 786432L), starts)
        assertTrue(listener.paths.contains(out.absolutePath))
        assertTrue(listener.progress.any { (it.percent ?: 0.0) > 0.0 })
        assertFalse(DirectHttpDownloadEngine.partFileFor(out).exists())
        assertFalse(DirectHttpDownloadEngine.metaFileFor(out).exists())
    }

    @Test
    fun noRangeServerFallsBackToSingleStream() = withServer { server ->
        val bytes = randomBytes(300 * 1024, 2)
        server.resources["/file.bin"] = LocalTestServer.Resource(bytes = bytes, supportRanges = false)
        val dir = temp.newFolder("norange")
        val listener = RecordingListener()
        engine().start(request("single", server.url("/file.bin"), dir), listener)
        assertTrue(listener.await())
        assertEquals(0, listener.exitCode)
        assertTrue(File(dir, "file.bin").readBytes().contentEquals(bytes))
        assertTrue(server.requests.none { it.status == 206 })
        assertFalse(DirectHttpDownloadEngine.partFileFor(File(dir, "file.bin")).exists())
    }

    @Test
    fun pauseKeepsPartialFileAndResumeCompletes() = withServer { server ->
        val bytes = randomBytes(1024 * 1024, 3)
        val resource = LocalTestServer.Resource(
            bytes = bytes,
            etag = "\"v1\"",
            delayPerChunkMs = 15L,
            chunkSize = 16 * 1024,
        )
        server.resources["/big.bin"] = resource
        val dir = temp.newFolder("pause")
        val first = RecordingListener()
        val handle = engine(minSegmentBytes = 128L * 1024).start(
            request("pause-1", server.url("/big.bin"), dir, fragments = 2),
            first,
        )
        assertTrue("no progress before pause", waitUntil { first.progress.any { (it.percent ?: 0.0) > 0.0 } })
        handle.stop()
        assertTrue(first.await())
        assertEquals(130, first.exitCode)
        val out = File(dir, "big.bin")
        val part = DirectHttpDownloadEngine.partFileFor(out)
        val meta = DirectHttpDownloadEngine.metaFileFor(out)
        assertFalse(out.exists())
        assertTrue(part.exists())
        assertTrue(meta.exists())
        val saved = DirectHttpDownloadEngine.readMeta(meta)
        assertNotNull(saved)
        assertTrue(saved!!.segments.sumOf { it.done } > 0L)
        assertEquals("\"v1\"", saved.etag)
        assertEquals(bytes.size.toLong(), saved.totalSize)

        val servedBefore = server.servedBytes.get()
        resource.delayPerChunkMs = 0L
        val second = RecordingListener()
        engine(minSegmentBytes = 128L * 1024).start(
            request("pause-2", server.url("/big.bin"), dir, fragments = 2),
            second,
        )
        assertTrue(second.await())
        assertEquals(0, second.exitCode)
        assertTrue(out.readBytes().contentEquals(bytes))
        val servedOnResume = server.servedBytes.get() - servedBefore
        assertTrue("resume should serve less than the whole file: $servedOnResume", servedOnResume in 1 until bytes.size.toLong())
        assertFalse(part.exists())
        assertFalse(meta.exists())
    }

    @Test
    fun resumeRestartsFreshWhenRemoteEtagChanges() = withServer { server ->
        val firstBytes = randomBytes(256 * 1024, 4)
        val secondBytes = randomBytes(256 * 1024, 5)
        val resource = LocalTestServer.Resource(
            bytes = firstBytes,
            etag = "\"v1\"",
            delayPerChunkMs = 10L,
            chunkSize = 8 * 1024,
        )
        server.resources["/file.bin"] = resource
        val dir = temp.newFolder("etag")
        val first = RecordingListener()
        val handle = engine(minSegmentBytes = 64L * 1024).start(
            request("etag-1", server.url("/file.bin"), dir, fragments = 1),
            first,
        )
        assertTrue(waitUntil { first.progress.any { (it.percent ?: 0.0) > 0.0 } })
        handle.stop()
        assertTrue(first.await())
        val out = File(dir, "file.bin")
        assertTrue(DirectHttpDownloadEngine.partFileFor(out).exists())

        resource.bytes = secondBytes
        resource.etag = "\"v2\""
        resource.delayPerChunkMs = 0L
        val second = RecordingListener()
        engine(minSegmentBytes = 64L * 1024).start(
            request("etag-2", server.url("/file.bin"), dir, fragments = 1),
            second,
        )
        assertTrue(second.await())
        assertEquals(0, second.exitCode)
        assertTrue(out.readBytes().contentEquals(secondBytes))
        assertFalse(DirectHttpDownloadEngine.partFileFor(out).exists())
        assertFalse(DirectHttpDownloadEngine.metaFileFor(out).exists())
    }

    @Test
    fun blocked403FailsFastWithVpnAwareMessage() = withServer { server ->
        server.resources["/file.zip"] = LocalTestServer.Resource(bytes = randomBytes(64, 6), forcedStatus = 403)
        val dir = temp.newFolder("blocked")
        val listener = RecordingListener()
        engine().start(request("403", server.url("/file.zip"), dir), listener)
        assertTrue(listener.await())
        assertEquals(-1, listener.exitCode)
        val error = listener.error.orEmpty()
        assertTrue(error, error.contains("403"))
        assertTrue(error, error.contains("blocked"))
        assertEquals(ErrorKind.VPN_OR_BLOCKED, ErrorMessages.classify(error))
        assertTrue(ErrorMessages.friendly(error, vpnActive = true).contains("split tunneling"))
        assertEquals(1, server.requests.size)
        assertFalse(File(dir, "file.zip").exists())
    }

    @Test
    fun notFound404FailsFast() = withServer { server ->
        server.resources["/file.zip"] = LocalTestServer.Resource(bytes = randomBytes(64, 7), forcedStatus = 404)
        val dir = temp.newFolder("missing")
        val listener = RecordingListener()
        engine().start(request("404", server.url("/file.zip"), dir), listener)
        assertTrue(listener.await())
        assertEquals(-1, listener.exitCode)
        val error = listener.error.orEmpty()
        assertTrue(error, error.contains("404"))
        assertTrue(error, error.contains("not found"))
        assertEquals(1, server.requests.size)
    }

    @Test
    fun rateLimited429IsRetriedThenReported() = withServer { server ->
        server.resources["/file.zip"] = LocalTestServer.Resource(bytes = randomBytes(64, 8), forcedStatus = 429)
        val dir = temp.newFolder("ratelimit")
        val listener = RecordingListener()
        engine(maxRetries = 2, retryDelayMs = 10).start(request("429", server.url("/file.zip"), dir), listener)
        assertTrue(listener.await())
        assertEquals(-1, listener.exitCode)
        val error = listener.error.orEmpty()
        assertTrue(error, error.contains("429"))
        assertEquals(ErrorKind.RATE_LIMITED, ErrorMessages.classify(error))
        assertEquals(3, server.requests.size)
    }

    @Test
    fun contentDispositionNamesOutputFile() = withServer { server ->
        val bytes = randomBytes(128 * 1024, 9)
        server.resources["/download"] = LocalTestServer.Resource(
            bytes = bytes,
            contentDisposition = "attachment; filename*=UTF-8''real%20name.bin",
        )
        val dir = temp.newFolder("cd")
        val listener = RecordingListener()
        engine().start(request("cd", server.url("/download"), dir), listener)
        assertTrue(listener.await())
        assertEquals(0, listener.exitCode)
        val out = File(dir, "real name.bin")
        assertTrue(out.exists())
        assertTrue(out.readBytes().contentEquals(bytes))
        assertTrue(listener.paths.contains(out.absolutePath))
    }

    @Test
    fun existingFileIsNotOverwritten() = withServer { server ->
        val bytes = randomBytes(64 * 1024, 10)
        server.resources["/file.zip"] = LocalTestServer.Resource(bytes = bytes)
        val dir = temp.newFolder("noclobber")
        val existing = File(dir, "file.zip").apply { writeText("old content") }
        val listener = RecordingListener()
        engine().start(request("noclobber", server.url("/file.zip"), dir), listener)
        assertTrue(listener.await())
        assertEquals(0, listener.exitCode)
        assertEquals("old content", existing.readText())
        val fresh = File(dir, "file (1).zip")
        assertTrue(fresh.exists())
        assertTrue(fresh.readBytes().contentEquals(bytes))
    }

    @Test
    fun htmlPageIsRejected() = withServer { server ->
        server.resources["/file.zip"] = LocalTestServer.Resource(
            bytes = "<html><body>login page</body></html>".toByteArray(),
            contentType = "text/html; charset=utf-8",
        )
        val dir = temp.newFolder("html")
        val listener = RecordingListener()
        engine().start(request("html", server.url("/file.zip"), dir), listener)
        assertTrue(listener.await())
        assertEquals(-1, listener.exitCode)
        assertTrue(listener.error.orEmpty().contains("web page"))
        assertTrue(dir.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun emptyFileIsCreated() = withServer { server ->
        server.resources["/empty.zip"] = LocalTestServer.Resource(bytes = ByteArray(0))
        val dir = temp.newFolder("empty")
        val listener = RecordingListener()
        engine().start(request("empty", server.url("/empty.zip"), dir), listener)
        assertTrue(listener.await())
        assertEquals(0, listener.exitCode)
        val out = File(dir, "empty.zip")
        assertTrue(out.exists())
        assertEquals(0L, out.length())
    }

    @Test
    fun speedLimitThrottlesDownload() = withServer { server ->
        val bytes = randomBytes(64 * 1024, 11)
        server.resources["/slow.bin"] = LocalTestServer.Resource(bytes = bytes)
        val dir = temp.newFolder("throttle")
        val listener = RecordingListener()
        val started = System.currentTimeMillis()
        engine(minSegmentBytes = 1L shl 20).start(
            request("slow", server.url("/slow.bin"), dir, fragments = 4, speedLimitBytesPerSec = 64L * 1024),
            listener,
        )
        assertTrue(listener.await())
        val elapsed = System.currentTimeMillis() - started
        assertEquals(0, listener.exitCode)
        assertTrue("elapsed=$elapsed", elapsed >= 800L)
        assertTrue(File(dir, "slow.bin").readBytes().contentEquals(bytes))
    }

    @Test
    fun connectionResetOnFirstRangeIsRetried() = withServer { server ->
        val bytes = randomBytes(256 * 1024, 12)
        server.resources["/file.bin"] = LocalTestServer.Resource(
            bytes = bytes,
            resetFirstRangeRequests = 1,
        )
        val dir = temp.newFolder("retry-reset")
        val listener = RecordingListener()
        engine(maxRetries = 2, retryDelayMs = 10, minSegmentBytes = 1L shl 20).start(
            request("retry-reset", server.url("/file.bin"), dir, fragments = 1),
            listener,
        )
        assertTrue(listener.await())
        assertEquals(0, listener.exitCode)
        assertNull(listener.error)
        assertTrue(File(dir, "file.bin").readBytes().contentEquals(bytes))
        val rangeResponses = server.requests.count {
            it.status == 206 && it.range != null && it.range != "bytes=0-0"
        }
        assertEquals(1, rangeResponses)
    }

    @Test
    fun rangeServerErrorIsRetried() = withServer { server ->
        val bytes = randomBytes(256 * 1024, 14)
        server.resources["/file.bin"] = LocalTestServer.Resource(
            bytes = bytes,
            failFirstRangeRequests = 1,
            failFirstRangeStatus = 500,
        )
        val dir = temp.newFolder("retry-500")
        val listener = RecordingListener()
        engine(maxRetries = 2, retryDelayMs = 10, minSegmentBytes = 1L shl 20).start(
            request("retry-500", server.url("/file.bin"), dir, fragments = 1),
            listener,
        )
        assertTrue(listener.await())
        assertEquals(0, listener.exitCode)
        assertNull(listener.error)
        assertTrue(File(dir, "file.bin").readBytes().contentEquals(bytes))
        assertTrue(server.requests.any { it.status == 500 })
    }

    @Test
    fun networkErrorIsClassifiedAsNetwork() {
        val port = ServerSocket(0).use { it.localPort }
        val dir = temp.newFolder("network")
        val listener = RecordingListener()
        engine(maxRetries = 1, retryDelayMs = 10).start(
            request("net", "http://127.0.0.1:$port/file.zip", dir),
            listener,
        )
        assertTrue(listener.await())
        assertEquals(-1, listener.exitCode)
        val error = listener.error.orEmpty()
        assertTrue(error, error.startsWith("Network error"))
        assertEquals(ErrorKind.NETWORK, ErrorMessages.classify(error))
        assertTrue(ErrorMessages.friendly(error).contains("Partial files are kept"))
        assertTrue(ErrorMessages.friendly(error).contains("Retry"))
    }

    @Test
    fun midDownloadNetworkLossKeepsPartialAndResumesAfterReconnect() {
        val bytes = randomBytes(1024 * 1024, 15)
        val firstServer = LocalTestServer()
        val port = firstServer.port
        val dir = temp.newFolder("reconnect")
        val url = firstServer.url("/big.bin")
        firstServer.resources["/big.bin"] = LocalTestServer.Resource(
            bytes = bytes,
            etag = "\"v1\"",
            delayPerChunkMs = 20L,
            chunkSize = 16 * 1024,
        )
        val first = RecordingListener()
        DirectHttpDownloadEngine(
            logger = DownloadLogger(temp.newFolder()),
            maxRetries = 1,
            retryDelayMs = 10L,
            progressIntervalMs = 10L,
            minSegmentBytes = 128L * 1024,
        ).start(request("net-1", url, dir, fragments = 2), first)
        assertTrue("no progress before server loss", waitUntil { first.progress.any { (it.percent ?: 0.0) > 0.0 } })
        firstServer.close()
        assertTrue("download did not fail after server loss", first.await(20))
        assertEquals(-1, first.exitCode)
        val error = first.error.orEmpty()
        assertTrue(error, error.startsWith("Network error"))
        assertEquals(ErrorKind.NETWORK, ErrorMessages.classify(error))

        val out = File(dir, "big.bin")
        val part = DirectHttpDownloadEngine.partFileFor(out)
        val meta = DirectHttpDownloadEngine.metaFileFor(out)
        assertFalse(out.exists())
        assertTrue(part.exists())
        assertTrue(meta.exists())
        val saved = DirectHttpDownloadEngine.readMeta(meta)
        assertNotNull(saved)
        assertTrue(saved!!.segments.sumOf { it.done } > 0L)

        val secondServer = LocalTestServer(port)
        try {
            secondServer.resources["/big.bin"] = LocalTestServer.Resource(bytes = bytes, etag = "\"v1\"")
            val second = RecordingListener()
            DirectHttpDownloadEngine(
                logger = DownloadLogger(temp.newFolder()),
                maxRetries = 2,
                retryDelayMs = 10L,
                progressIntervalMs = 10L,
                minSegmentBytes = 128L * 1024,
            ).start(request("net-2", url, dir, fragments = 2), second)
            assertTrue(second.await())
            assertEquals(0, second.exitCode)
            assertNull(second.error)
            assertTrue(out.readBytes().contentEquals(bytes))
            val served = secondServer.servedBytes.get()
            assertTrue("resume should reuse partial data, served=$served", served in 1 until bytes.size.toLong())
            assertFalse(part.exists())
            assertFalse(meta.exists())
        } finally {
            secondServer.close()
        }
    }

    @Test
    fun midDownload403FailsFastWithVpnMessageWithoutRetry() = withServer { server ->
        server.resources["/file.bin"] = LocalTestServer.Resource(
            bytes = randomBytes(64 * 1024, 16),
            failFirstRangeRequests = 1,
            failFirstRangeStatus = 403,
        )
        val dir = temp.newFolder("mid403")
        val listener = RecordingListener()
        engine(maxRetries = 3, retryDelayMs = 10, minSegmentBytes = 1L shl 20).start(
            request("mid403", server.url("/file.bin"), dir, fragments = 1),
            listener,
        )
        assertTrue(listener.await())
        assertEquals(-1, listener.exitCode)
        val error = listener.error.orEmpty()
        assertTrue(error, error.contains("403"))
        assertTrue(error, error.contains("blocked"))
        assertEquals(ErrorKind.VPN_OR_BLOCKED, ErrorMessages.classify(error))
        assertTrue(ErrorMessages.friendly(error, vpnActive = true).contains("split tunneling"))
        assertTrue(ErrorMessages.friendly(error, vpnActive = false).contains("split tunneling"))
        val rangeRequests = server.requests.filter { it.range != null && it.range != "bytes=0-0" }
        assertEquals(1, rangeRequests.size)
    }

    @Test
    fun suggestedFilenameAndReferrerAreUsed() = withServer { server ->
        val bytes = randomBytes(48 * 1024, 13)
        server.resources["/download"] = LocalTestServer.Resource(bytes = bytes)
        val dir = temp.newFolder("suggested")
        val listener = RecordingListener()
        engine().start(
            request(
                "suggested",
                server.url("/download"),
                dir,
                referrer = "https://example.com/page",
                suggestedFilename = "custom name.bin",
            ),
            listener,
        )
        assertTrue(listener.await())
        assertEquals(0, listener.exitCode)
        assertTrue(File(dir, "custom name.bin").readBytes().contentEquals(bytes))
        assertTrue(server.requests.isNotEmpty())
        assertTrue(server.requests.all { it.referer == "https://example.com/page" })
    }

    @Test
    fun planSegmentsSplitsEvenlyAndCoversWholeFile() {
        assertEquals(emptyList<SegmentState>(), DirectHttpDownloadEngine.planSegments(0, 4, 10))
        assertEquals(
            listOf(
                SegmentState(0, 24, 0),
                SegmentState(25, 49, 0),
                SegmentState(50, 74, 0),
                SegmentState(75, 99, 0),
            ),
            DirectHttpDownloadEngine.planSegments(100, 4, 10),
        )
        assertEquals(
            listOf(SegmentState(0, 9, 0)),
            DirectHttpDownloadEngine.planSegments(10, 4, 10),
        )
        assertEquals(
            listOf(SegmentState(0, 1048575, 0)),
            DirectHttpDownloadEngine.planSegments(1048576, 16, 1048576),
        )
        val uneven = DirectHttpDownloadEngine.planSegments(10, 3, 1)
        assertEquals(
            listOf(SegmentState(0, 3, 0), SegmentState(4, 6, 0), SegmentState(7, 9, 0)),
            uneven,
        )
        val tiny = DirectHttpDownloadEngine.planSegments(5, 32, 1)
        assertEquals(5, tiny.size)
        assertEquals(0L, tiny.first().start)
        assertEquals(4L, tiny.last().end)
        assertTrue(tiny.all { it.length == 1L })
        val big = DirectHttpDownloadEngine.planSegments(1048576, 4, 65536)
        assertEquals(4, big.size)
        assertEquals(0L, big.first().start)
        assertEquals(1048575L, big.last().end)
        big.zipWithNext().forEach { (a, b) -> assertEquals(a.end + 1, b.start) }
    }
}
