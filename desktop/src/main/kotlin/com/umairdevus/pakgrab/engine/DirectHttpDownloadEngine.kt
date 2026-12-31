package com.umairdevus.pakgrab.engine

import com.umairdevus.pakgrab.log.DownloadLogger
import com.umairdevus.pakgrab.util.FileUtil
import com.umairdevus.pakgrab.util.SecretRedactor
import com.umairdevus.pakgrab.util.UrlValidator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Duration
import java.util.concurrent.CancellationException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

data class SegmentState(val start: Long, val end: Long, val done: Long) {
    val length: Long get() = end - start + 1
}

internal data class DirectPartMeta(
    val url: String,
    val totalSize: Long,
    val etag: String?,
    val lastModified: String?,
    val segments: List<SegmentState>,
)

internal data class DirectProbe(
    val finalUrl: String,
    val totalSize: Long?,
    val acceptsRanges: Boolean,
    val contentDisposition: String?,
    val contentType: String?,
    val etag: String?,
    val lastModified: String?,
)

/**
 * Segmented, resumable HTTP downloader for direct file links (IDM-style):
 * multiple Range connections, per-segment retry, `.pakgrab-part` + metadata
 * resume, no-range fallback, Content-Disposition naming, optional speed limit.
 * Never uses a shell and never overwrites an existing file.
 */
class DirectHttpDownloadEngine(
    private val logger: DownloadLogger,
    private val client: HttpClient = defaultClient(),
    private val retryDelayMs: Long = 500L,
    private val maxRetries: Int = 3,
    private val progressIntervalMs: Long = 200L,
    private val minSegmentBytes: Long = 1L shl 20,
) : DownloadEngine {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun start(request: EngineRequest, listener: EngineListener): EngineHandle {
        val validUrl = runCatching { UrlValidator.validate(request.url) }.getOrNull()
        if (validUrl == null) {
            val message = "This doesn't look like a valid link."
            logger.log(request.downloadId, "ERROR", message)
            scope.launch { listener.onExit(-1, message) }
            return object : EngineHandle {
                override fun stop() = Unit
            }
        }
        return Job(request, listener, validUrl).also { it.start() }
    }

    private inner class Job(
        private val request: EngineRequest,
        private val listener: EngineListener,
        private val url: String,
    ) : EngineHandle {

        private val stopped = AtomicBoolean(false)
        private val aborted = AtomicBoolean(false)
        private val activeStreams = ConcurrentHashMap.newKeySet<InputStream>()
        private val totalDone = AtomicLong(0)
        private val progressLock = Any()
        private val metaLock = Any()
        private var lastReportAt = 0L
        private var lastReportBytes = 0L
        private var lastMetaSavedAt = 0L
        @Volatile private var worker: Thread? = null
        @Volatile private var executor: ExecutorService? = null
        @Volatile private var currentPart: File? = null
        @Volatile private var currentMeta: File? = null
        @Volatile private var currentProbe: DirectProbe? = null
        @Volatile private var currentSegments: List<ActiveSegment>? = null
        @Volatile private var currentTotal: Long? = null
        private val speedLimit = request.speedLimitBytesPerSec.coerceAtLeast(0L)

        fun start() {
            worker = Thread({ run() }, "pakgrab-direct-${request.downloadId}").also {
                it.isDaemon = true
                it.start()
            }
        }

        override fun stop() {
            if (!stopped.compareAndSet(false, true)) return
            closeStreams()
            executor?.shutdownNow()
        }

        private fun run() {
            try {
                logger.log(request.downloadId, "INFO", "Starting direct download: ${UrlValidator.redactUrl(url)}")
                val probe = probeWithRetries()
                if (isHtml(probe.contentType)) {
                    throw DirectFailure("This link is a web page, not a file. Use the video/page download for web pages.")
                }
                val outDir = request.outputDir
                if (!outDir.exists() && !outDir.mkdirs()) {
                    throw DirectFailure("Could not create the download folder.")
                }
                val target = chooseTarget(outDir, probe)
                currentProbe = probe
                logger.log(
                    request.downloadId,
                    "INFO",
                    "Direct target: ${target.name} (${probe.totalSize?.let { "$it bytes" } ?: "unknown size"}, ranges=${probe.acceptsRanges})",
                )
                val total = probe.totalSize
                if (probe.acceptsRanges && total != null) {
                    if (total == 0L) {
                        Files.write(target.toPath(), ByteArray(0))
                    } else {
                        try {
                            runSegmented(probe, target, total)
                        } catch (e: RangeUnsupported) {
                            if (stopped.get()) throw StoppedException()
                            logger.log(request.downloadId, "INFO", "Server ignored range requests; using a single stream")
                            cleanupPartial(target)
                            aborted.set(false)
                            runSingleStream(probe, target)
                        }
                    }
                } else {
                    runSingleStream(probe, target)
                }
                if (stopped.get()) throw StoppedException()
                listener.onProgress(ProgressUpdate(percent = 100.0, speedBytesPerSec = 0L, etaSeconds = 0L))
                listener.onFilePath(target.absolutePath)
                logger.log(request.downloadId, "INFO", "Direct download finished: ${target.name}")
                listener.onExit(0, null)
            } catch (_: StoppedException) {
                logger.log(request.downloadId, "INFO", "Direct download stopped")
                listener.onExit(130, "Download stopped.")
            } catch (e: DirectFailure) {
                fail(e.message ?: "Download failed")
            } catch (e: FileChangedException) {
                currentPart?.delete()
                currentMeta?.delete()
                fail("The file changed on the server while downloading. Press Retry to start again from the beginning.")
            } catch (e: TransientFailure) {
                fail(e.message ?: "Network error")
            } catch (e: IOException) {
                if (stopped.get()) {
                    logger.log(request.downloadId, "INFO", "Direct download stopped")
                    listener.onExit(130, "Download stopped.")
                } else {
                    fail("Network error: ${e.message ?: e.javaClass.simpleName}")
                }
            } catch (e: Exception) {
                if (stopped.get()) {
                    logger.log(request.downloadId, "INFO", "Direct download stopped")
                    listener.onExit(130, "Download stopped.")
                } else {
                    fail(e.message ?: e.javaClass.simpleName)
                }
            }
        }

        private fun fail(message: String) {
            val safe = SecretRedactor.redact(message)
            logger.log(request.downloadId, "ERROR", safe)
            listener.onExit(-1, safe)
        }

        private fun closeStreams() {
            activeStreams.forEach { runCatching { it.close() } }
        }

        // ---------------------------------------------------------------- probe

        private fun probeWithRetries(): DirectProbe {
            var attempt = 0
            while (true) {
                if (stopped.get()) throw StoppedException()
                try {
                    return probeOnce()
                } catch (e: TransientFailure) {
                    if (stopped.get()) throw StoppedException()
                    attempt += 1
                    if (attempt > maxRetries) throw e
                    sleepBeforeRetry(attempt)
                } catch (e: IOException) {
                    if (stopped.get()) throw StoppedException()
                    attempt += 1
                    if (attempt > maxRetries) throw e
                    sleepBeforeRetry(attempt)
                }
            }
        }

        private fun probeOnce(): DirectProbe {
            val response = client.send(
                baseRequest(url).header("Range", "bytes=0-0").build(),
                HttpResponse.BodyHandlers.ofInputStream(),
            )
            val body = response.body()
            activeStreams.add(body)
            try {
                val code = response.statusCode()
                if (isTransientStatus(code)) throw TransientFailure(httpFailureMessage(code))
                if (code == 416) {
                    activeStreams.remove(body)
                    runCatching { body.close() }
                    return plainProbe()
                }
                if (code !in 200..299) throw DirectFailure(httpFailureMessage(code))
                val headers = response.headers()
                val finalUrl = response.uri().toString().ifBlank { url }
                val cd = headers.firstValue("Content-Disposition").orElse(null)
                val ct = headers.firstValue("Content-Type").orElse(null)
                val etag = headers.firstValue("ETag").orElse(null)
                val lm = headers.firstValue("Last-Modified").orElse(null)
                if (code == 206) {
                    val range = parseContentRange(headers.firstValue("Content-Range").orElse(null))
                    val total = range?.total
                    return DirectProbe(finalUrl, total, total != null, cd, ct, etag, lm)
                }
                val length = headers.firstValueAsLong("Content-Length")
                val size = if (length.isPresent && length.asLong >= 0) length.asLong else null
                return DirectProbe(finalUrl, size, acceptsRanges = false, cd, ct, etag, lm)
            } finally {
                activeStreams.remove(body)
                runCatching { body.close() }
            }
        }

        private fun plainProbe(): DirectProbe {
            val response = client.send(
                baseRequest(url).build(),
                HttpResponse.BodyHandlers.ofInputStream(),
            )
            val body = response.body()
            activeStreams.add(body)
            try {
                val code = response.statusCode()
                if (isTransientStatus(code)) throw TransientFailure(httpFailureMessage(code))
                if (code !in 200..299) throw DirectFailure(httpFailureMessage(code))
                val headers = response.headers()
                val length = headers.firstValueAsLong("Content-Length")
                val size = if (length.isPresent && length.asLong >= 0) length.asLong else null
                return DirectProbe(
                    finalUrl = response.uri().toString().ifBlank { url },
                    totalSize = size,
                    acceptsRanges = false,
                    contentDisposition = headers.firstValue("Content-Disposition").orElse(null),
                    contentType = headers.firstValue("Content-Type").orElse(null),
                    etag = headers.firstValue("ETag").orElse(null),
                    lastModified = headers.firstValue("Last-Modified").orElse(null),
                )
            } finally {
                activeStreams.remove(body)
                runCatching { body.close() }
            }
        }

        // -------------------------------------------------------------- naming

        private fun chooseTarget(dir: File, probe: DirectProbe): File {
            val name = DirectFileName.resolve(
                contentDisposition = probe.contentDisposition,
                url = probe.finalUrl.ifBlank { url },
                suggestedName = request.suggestedFilename,
            )
            val candidate = File(dir, name)
            val meta = metaFileFor(candidate)
            val part = partFileFor(candidate)
            if (part.exists() && meta.exists() && readMeta(meta)?.url == url) {
                return candidate
            }
            if (candidate.exists() || part.exists() || meta.exists()) {
                return DirectFileName.uniqueTarget(dir, name)
            }
            return candidate
        }

        private fun cleanupPartial(target: File) {
            partFileFor(target).delete()
            metaFileFor(target).delete()
        }

        // ------------------------------------------------------ segmented mode

        private fun runSegmented(probe: DirectProbe, target: File, total: Long) {
            val part = partFileFor(target)
            val meta = metaFileFor(target)
            currentPart = part
            currentMeta = meta
            currentProbe = probe
            currentTotal = total
            val resumed = resumeSegments(probe, target, total)
            val segments = resumed ?: planSegments(total, request.concurrentFragments.coerceIn(1, 32), minSegmentBytes)
                .map { ActiveSegment(it.start, it.end, AtomicLong(0)) }
            if (resumed == null) {
                part.delete()
                meta.delete()
                RandomAccessFile(part, "rw").use { it.setLength(total) }
            } else {
                RandomAccessFile(part, "rw").use { it.setLength(total) }
            }
            currentSegments = segments
            val initialDone = segments.sumOf { it.done.get() }
            totalDone.set(initialDone)
            synchronized(progressLock) {
                lastReportAt = System.currentTimeMillis()
                lastReportBytes = initialDone
            }
            logger.log(
                request.downloadId,
                "INFO",
                if (resumed != null) "Resuming direct download: ${initialDone}/${total} bytes already done"
                else "Segmented download: ${segments.size} connection(s), $total bytes",
            )
            saveMeta()
            val throttle = Throttle(speedLimit)
            val pool = Executors.newFixedThreadPool(segments.size.coerceAtLeast(1)) { runnable ->
                Thread(runnable, "pakgrab-direct-seg").apply { isDaemon = true }
            }
            executor = pool
            var completed = false
            try {
                val futures = segments.map { segment ->
                    pool.submit { runSegment(segment, part, throttle) }
                }
                awaitSegments(futures, pool)
                if (stopped.get()) throw StoppedException()
                Files.move(part.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
                meta.delete()
                completed = true
            } finally {
                if (!completed) saveMeta()
                pool.shutdownNow()
                currentSegments = null
            }
        }

        private fun resumeSegments(probe: DirectProbe, target: File, total: Long): List<ActiveSegment>? {
            val part = partFileFor(target)
            val metaFile = metaFileFor(target)
            if (!part.exists() || !metaFile.exists()) return null
            val saved = readMeta(metaFile) ?: return null
            if (saved.url != url || saved.totalSize != total) return null
            val etag = probe.etag
            val modified = probe.lastModified
            if (etag != null && saved.etag != null && etag != saved.etag) return null
            if (modified != null && saved.lastModified != null && modified != saved.lastModified) return null
            if (saved.segments.isEmpty()) return null
            var expectedStart = 0L
            val active = ArrayList<ActiveSegment>(saved.segments.size)
            for (seg in saved.segments) {
                if (seg.start != expectedStart || seg.end < seg.start || seg.end >= total) return null
                val done = seg.done.coerceIn(0L, seg.end - seg.start + 1)
                active += ActiveSegment(seg.start, seg.end, AtomicLong(done))
                expectedStart = seg.end + 1
            }
            if (expectedStart != total) return null
            return active
        }

        private fun runSegment(segment: ActiveSegment, part: File, throttle: Throttle) {
            var attempt = 0
            while (true) {
                if (stopped.get() || aborted.get()) return
                val from = segment.start + segment.done.get()
                if (from > segment.end) return
                try {
                    val response = client.send(
                        baseRequest(url).header("Range", "bytes=$from-${segment.end}").build(),
                        HttpResponse.BodyHandlers.ofInputStream(),
                    )
                    val body = response.body()
                    activeStreams.add(body)
                    try {
                        val code = response.statusCode()
                        if (code == 206) {
                            val range = parseContentRange(response.headers().firstValue("Content-Range").orElse(null))
                            if (range == null || range.start != from) throw FileChangedException()
                            RandomAccessFile(part, "rw").use { raf ->
                                raf.seek(from)
                                val buffer = ByteArray(BUFFER_SIZE)
                                while (segment.done.get() < segment.length) {
                                    if (stopped.get() || aborted.get()) return
                                    val want = minOf(buffer.size.toLong(), segment.length - segment.done.get()).toInt()
                                    val n = body.read(buffer, 0, want)
                                    if (n < 0) break
                                    if (n == 0) continue
                                    raf.write(buffer, 0, n)
                                    segment.done.addAndGet(n.toLong())
                                    totalDone.addAndGet(n.toLong())
                                    throttle.onBytes(n.toLong())
                                    reportProgress()
                                }
                            }
                            if (segment.done.get() >= segment.length) return
                            throw IOException("Connection closed before the segment finished")
                        }
                        if (code == 200) throw RangeUnsupported()
                        if (isTransientStatus(code)) throw TransientFailure(httpFailureMessage(code))
                        throw DirectFailure(httpFailureMessage(code))
                    } finally {
                        activeStreams.remove(body)
                        runCatching { body.close() }
                    }
                } catch (e: RangeUnsupported) {
                    throw e
                } catch (e: FileChangedException) {
                    throw e
                } catch (e: DirectFailure) {
                    throw e
                } catch (e: TransientFailure) {
                    if (stopped.get() || aborted.get()) return
                    attempt += 1
                    if (attempt > maxRetries) throw e
                    sleepBeforeRetry(attempt)
                } catch (e: IOException) {
                    if (stopped.get() || aborted.get()) return
                    attempt += 1
                    if (attempt > maxRetries) throw e
                    sleepBeforeRetry(attempt)
                }
            }
        }

        private fun awaitSegments(futures: List<Future<*>>, pool: ExecutorService) {
            while (true) {
                if (stopped.get()) throw StoppedException()
                var allDone = true
                for (future in futures) {
                    if (!future.isDone) {
                        allDone = false
                        continue
                    }
                    val error = try {
                        future.get()
                        null
                    } catch (e: ExecutionException) {
                        e.cause ?: e
                    } catch (_: CancellationException) {
                        null
                    }
                    if (error != null) {
                        aborted.set(true)
                        closeStreams()
                        futures.forEach { it.cancel(true) }
                        pool.shutdownNow()
                        throw error
                    }
                }
                if (allDone) return
                Thread.sleep(15)
            }
        }

        private fun saveMeta() {
            val part = currentPart ?: return
            val metaFile = currentMeta ?: return
            val probe = currentProbe ?: return
            val total = currentTotal ?: return
            val segments = currentSegments ?: return
            if (!part.exists()) return
            synchronized(metaLock) {
                val json = buildJsonObject {
                    put("url", url)
                    put("totalSize", total)
                    probe.etag?.let { put("etag", it) }
                    probe.lastModified?.let { put("lastModified", it) }
                    put(
                        "segments",
                        JsonArray(
                            segments.map { seg ->
                                buildJsonObject {
                                    put("start", seg.start)
                                    put("end", seg.end)
                                    put("done", seg.done.get())
                                }
                            },
                        ),
                    )
                }.toString()
                runCatching { FileUtil.atomicWriteText(metaFile, json) }
            }
        }

        // --------------------------------------------------- single-stream mode

        private fun runSingleStream(probe: DirectProbe, target: File) {
            val part = partFileFor(target)
            val meta = metaFileFor(target)
            meta.delete()
            currentPart = part
            currentMeta = meta
            currentProbe = probe
            currentSegments = null
            currentTotal = probe.totalSize
            val throttle = Throttle(speedLimit)
            var attempt = 0
            while (true) {
                if (stopped.get()) throw StoppedException()
                part.delete()
                totalDone.set(0)
                synchronized(progressLock) {
                    lastReportAt = System.currentTimeMillis()
                    lastReportBytes = 0
                }
                try {
                    downloadSingleOnce(probe, part, throttle)
                    if (stopped.get()) throw StoppedException()
                    Files.move(part.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
                    return
                } catch (e: StoppedException) {
                    throw e
                } catch (e: DirectFailure) {
                    throw e
                } catch (e: TransientFailure) {
                    if (stopped.get()) throw StoppedException()
                    attempt += 1
                    if (attempt > maxRetries) throw e
                    sleepBeforeRetry(attempt)
                } catch (e: IOException) {
                    if (stopped.get()) throw StoppedException()
                    attempt += 1
                    if (attempt > maxRetries) throw e
                    sleepBeforeRetry(attempt)
                }
            }
        }

        private fun downloadSingleOnce(probe: DirectProbe, part: File, throttle: Throttle) {
            val response = client.send(baseRequest(url).build(), HttpResponse.BodyHandlers.ofInputStream())
            val body = response.body()
            activeStreams.add(body)
            try {
                val code = response.statusCode()
                if (isTransientStatus(code)) throw TransientFailure(httpFailureMessage(code))
                if (code !in 200..299) throw DirectFailure(httpFailureMessage(code))
                val contentType = response.headers().firstValue("Content-Type").orElse(null)
                if (isHtml(contentType)) {
                    throw DirectFailure("This link is a web page, not a file. Use the video/page download for web pages.")
                }
                val length = response.headers().firstValueAsLong("Content-Length")
                val total = if (length.isPresent && length.asLong >= 0) length.asLong else probe.totalSize
                currentTotal = total
                var written = 0L
                FileOutputStream(part).use { out ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        if (stopped.get()) throw StoppedException()
                        val n = body.read(buffer)
                        if (n < 0) break
                        if (n == 0) continue
                        out.write(buffer, 0, n)
                        written += n
                        totalDone.addAndGet(n.toLong())
                        throttle.onBytes(n.toLong())
                        reportProgress()
                    }
                }
                if (!stopped.get() && total != null && total > 0 && written < total) {
                    throw IOException("Connection closed before the download finished")
                }
            } finally {
                activeStreams.remove(body)
                runCatching { body.close() }
            }
        }

        // ------------------------------------------------------------- progress

        private fun reportProgress() {
            val now = System.currentTimeMillis()
            val throttleUpdate: ProgressUpdate?
            var save = false
            synchronized(progressLock) {
                val elapsed = now - lastReportAt
                if (elapsed >= progressIntervalMs) {
                    val done = totalDone.get()
                    val total = currentTotal
                    val delta = done - lastReportBytes
                    val speed = if (elapsed > 0) (delta * 1000L / elapsed).coerceAtLeast(0L) else 0L
                    val percent = if (total != null && total > 0) {
                        (done.toDouble() * 100.0 / total).coerceIn(0.0, 99.9)
                    } else {
                        null
                    }
                    val eta = if (total != null && speed > 0 && total > done) (total - done) / speed else null
                    lastReportAt = now
                    lastReportBytes = done
                    throttleUpdate = ProgressUpdate(percent, speed, eta)
                } else {
                    throttleUpdate = null
                }
                if (now - lastMetaSavedAt >= META_SAVE_INTERVAL_MS) {
                    lastMetaSavedAt = now
                    save = true
                }
            }
            if (save) saveMeta()
            throttleUpdate?.let { listener.onProgress(it) }
        }

        private fun sleepBeforeRetry(attempt: Int) {
            var remainingMs = retryDelayMs * attempt
            while (remainingMs > 0 && !stopped.get() && !aborted.get()) {
                val slice = minOf(remainingMs, 25L)
                try {
                    Thread.sleep(slice)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return
                }
                remainingMs -= slice
            }
        }

        private fun baseRequest(targetUrl: String): HttpRequest.Builder {
            val builder = HttpRequest.newBuilder(URI(targetUrl))
                .timeout(Duration.ofSeconds(30))
                .header("User-Agent", USER_AGENT)
                .header("Accept", "*/*")
            val referrer = request.referrer?.trim()
            if (!referrer.isNullOrEmpty() && runCatching { UrlValidator.validate(referrer) }.isSuccess) {
                builder.header("Referer", referrer)
            }
            return builder
        }

        private inner class Throttle(private val bytesPerSec: Long) {
            private var nextNanos = System.nanoTime()

            fun onBytes(n: Long) {
                if (bytesPerSec <= 0 || n <= 0) return
                val waitNanos: Long
                synchronized(this) {
                    nextNanos += n * 1_000_000_000L / bytesPerSec
                    waitNanos = nextNanos - System.nanoTime()
                }
                var remaining = waitNanos
                while (remaining > 0) {
                    if (stopped.get() || aborted.get()) return
                    val slice = minOf(remaining, 25_000_000L)
                    try {
                        Thread.sleep(slice / 1_000_000L, (slice % 1_000_000L).toInt())
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        return
                    }
                    remaining -= slice
                }
            }
        }
    }

    private class ActiveSegment(val start: Long, val end: Long, val done: AtomicLong) {
        val length: Long get() = end - start + 1
    }

    private class DirectFailure(message: String) : Exception(message)
    private class TransientFailure(message: String) : Exception(message)
    private class StoppedException : Exception()
    private class FileChangedException : Exception()
    private class RangeUnsupported : Exception()

    companion object {
        private const val BUFFER_SIZE = 32 * 1024
        private const val META_SAVE_INTERVAL_MS = 1000L
        private const val USER_AGENT = "PakGrab/0.2"
        private val CONTENT_RANGE = Regex("""bytes\s+(\d+)-(\d+)/(\d+|\*)""", RegexOption.IGNORE_CASE)

        fun defaultClient(): HttpClient = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(15))
            .build()

        internal fun partFileFor(target: File): File = File(target.parentFile, "${target.name}.pakgrab-part")
        internal fun metaFileFor(target: File): File = File(target.parentFile, "${target.name}.pakgrab-part.json")

        internal fun planSegments(totalSize: Long, connections: Int, minSegmentBytes: Long): List<SegmentState> {
            if (totalSize <= 0) return emptyList()
            val minBytes = minSegmentBytes.coerceAtLeast(1L)
            val wanted = connections.coerceIn(1, 32).toLong()
            val maxUseful = maxOf(1L, totalSize / minBytes)
            val count = minOf(wanted, maxUseful, totalSize).toInt().coerceAtLeast(1)
            val base = totalSize / count
            val extra = totalSize % count
            val result = ArrayList<SegmentState>(count)
            var start = 0L
            for (i in 0 until count) {
                val length = base + if (i < extra) 1L else 0L
                val end = start + length - 1
                result += SegmentState(start, end, 0L)
                start = end + 1
            }
            return result
        }

        internal fun parseContentRange(header: String?): ContentRange? {
            val match = CONTENT_RANGE.find(header ?: return null) ?: return null
            val start = match.groupValues[1].toLongOrNull() ?: return null
            val end = match.groupValues[2].toLongOrNull() ?: return null
            val total = match.groupValues[3].takeIf { it != "*" }?.toLongOrNull()
            return ContentRange(start, end, total)
        }

        internal fun readMeta(file: File): DirectPartMeta? {
            val text = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return null
            return try {
                val obj = Json.parseToJsonElement(text).jsonObject
                val url = obj["url"]?.jsonPrimitive?.contentOrNull ?: return null
                val total = obj["totalSize"]?.jsonPrimitive?.longOrNull ?: return null
                val segments = obj["segments"]?.jsonArray?.mapNotNull { element ->
                    val seg = element.jsonObject
                    val start = seg["start"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
                    val end = seg["end"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
                    val done = seg["done"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
                    SegmentState(start, end, done)
                } ?: emptyList()
                DirectPartMeta(
                    url = url,
                    totalSize = total,
                    etag = obj["etag"]?.jsonPrimitive?.contentOrNull,
                    lastModified = obj["lastModified"]?.jsonPrimitive?.contentOrNull,
                    segments = segments,
                )
            } catch (_: Exception) {
                null
            }
        }

        private fun isTransientStatus(code: Int): Boolean =
            code == 408 || code == 425 || code == 429 || code in 500..599

        private fun isHtml(contentType: String?): Boolean {
            val type = contentType?.substringBefore(';')?.trim()?.lowercase() ?: return false
            return type == "text/html" || type == "application/xhtml+xml"
        }

        private fun httpFailureMessage(code: Int, reason: String? = null): String = when (code) {
            401, 403 -> "The server blocked the download (HTTP $code). The link may be expired, need sign-in, or the site may block your network or VPN."
            404, 410 -> "The file was not found on the server (HTTP $code)."
            429 -> "The server is rate-limiting downloads (HTTP 429 Too Many Requests). Wait a while and press Retry."
            in 500..599 -> "Server error (HTTP $code). The server could not send the file right now."
            else -> "The server returned HTTP $code" +
                (reason?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "") + "."
        }
    }
}

internal data class ContentRange(val start: Long, val end: Long, val total: Long?)
