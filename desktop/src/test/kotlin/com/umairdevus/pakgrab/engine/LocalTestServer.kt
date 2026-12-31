package com.umairdevus.pakgrab.engine

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.IOException
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/** Tiny local HTTP server for direct-download tests; no internet needed. */
internal class LocalTestServer(port: Int = 0) : AutoCloseable {

    class Resource(
        var bytes: ByteArray,
        var supportRanges: Boolean = true,
        var contentDisposition: String? = null,
        var contentType: String? = "application/octet-stream",
        var etag: String? = null,
        var lastModified: String? = null,
        var delayPerChunkMs: Long = 0L,
        var chunkSize: Int = 16 * 1024,
        var forcedStatus: Int? = null,
        /** First N real range requests (not the 1-byte probe) fail with this status. */
        var failFirstRangeRequests: Int = 0,
        var failFirstRangeStatus: Int = 500,
        /** First N real range requests drop the connection before sending headers. */
        var resetFirstRangeRequests: Int = 0,
    )

    data class RecordedRequest(
        val path: String,
        val range: String?,
        val referer: String? = null,
        var status: Int = 0,
    )

    val resources = ConcurrentHashMap<String, Resource>()
    val requests = CopyOnWriteArrayList<RecordedRequest>()
    val servedBytes = AtomicLong(0)
    val activeRangeResponses = AtomicInteger(0)
    val maxConcurrentRangeResponses = AtomicInteger(0)

    private val executor = Executors.newCachedThreadPool()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", port), 0)

    init {
        server.executor = executor
        server.createContext("/") { exchange -> handle(exchange) }
        server.start()
    }

    val port: Int get() = server.address.port
    val baseUrl: String get() = "http://127.0.0.1:$port"

    fun url(path: String): String = baseUrl + path

    override fun close() {
        server.stop(0)
        executor.shutdownNow()
    }

    private fun handle(exchange: HttpExchange) {
        val path = exchange.requestURI.path
        val rangeHeader = exchange.requestHeaders.getFirst("Range")
        val recorded = RecordedRequest(
            path = path,
            range = rangeHeader,
            referer = exchange.requestHeaders.getFirst("Referer"),
        )
        requests += recorded
        try {
            val resource = resources[path]
            if (resource == null) {
                recorded.status = 404
                exchange.sendResponseHeaders(404, -1)
                exchange.close()
                return
            }
            val forced = resource.forcedStatus
            if (forced != null) {
                recorded.status = forced
                val body = "forced error".toByteArray()
                exchange.sendResponseHeaders(forced, body.size.toLong())
                exchange.responseBody.use { it.write(body) }
                exchange.close()
                return
            }
            resource.contentDisposition?.let { exchange.responseHeaders.add("Content-Disposition", it) }
            resource.contentType?.let { exchange.responseHeaders.add("Content-Type", it) }
            resource.etag?.let { exchange.responseHeaders.add("ETag", it) }
            resource.lastModified?.let { exchange.responseHeaders.add("Last-Modified", it) }
            val bytes = resource.bytes
            val total = bytes.size
            val range = if (resource.supportRanges) parseRange(rangeHeader, total) else null
            if (resource.supportRanges && rangeHeader != null && range == null) {
                recorded.status = 416
                exchange.responseHeaders.add("Content-Range", "bytes */$total")
                exchange.sendResponseHeaders(416, -1)
                exchange.close()
                return
            }
            if (range != null) {
                val (start, end) = range
                val length = end - start + 1
                val isProbe = rangeHeader == "bytes=0-0"
                if (!isProbe) {
                    val injected = synchronized(resource) {
                        if (resource.resetFirstRangeRequests > 0) {
                            resource.resetFirstRangeRequests -= 1
                            "reset"
                        } else if (resource.failFirstRangeRequests > 0) {
                            resource.failFirstRangeRequests -= 1
                            "fail"
                        } else {
                            null
                        }
                    }
                    if (injected == "reset") throw IOException("simulated connection reset")
                    if (injected == "fail") {
                        val status = resource.failFirstRangeStatus
                        recorded.status = status
                        exchange.sendResponseHeaders(status, -1)
                        exchange.close()
                        return
                    }
                }
                recorded.status = 206
                exchange.responseHeaders.add("Content-Range", "bytes $start-$end/$total")
                exchange.sendResponseHeaders(206, length.toLong())
                val active = activeRangeResponses.incrementAndGet()
                maxConcurrentRangeResponses.updateAndGet { maxOf(it, active) }
                try {
                    stream(exchange, bytes, start, end, resource)
                } finally {
                    activeRangeResponses.decrementAndGet()
                }
            } else {
                recorded.status = 200
                exchange.sendResponseHeaders(200, if (total > 0) total.toLong() else 0L)
                stream(exchange, bytes, 0, total - 1, resource)
            }
        } catch (_: IOException) {
            runCatching { exchange.close() }
        }
    }

    private fun stream(
        exchange: HttpExchange,
        bytes: ByteArray,
        start: Int,
        end: Int,
        resource: Resource,
    ) {
        val out = exchange.responseBody
        try {
            var pos = start
            while (pos <= end) {
                val n = minOf(resource.chunkSize, end - pos + 1)
                out.write(bytes, pos, n)
                out.flush()
                servedBytes.addAndGet(n.toLong())
                pos += n
                if (resource.delayPerChunkMs > 0 && pos <= end) Thread.sleep(resource.delayPerChunkMs)
            }
        } catch (_: IOException) {
            // Client closed the connection (for example after pause/stop).
        } finally {
            runCatching { out.close() }
            runCatching { exchange.close() }
        }
    }

    private fun parseRange(header: String?, total: Int): Pair<Int, Int>? {
        if (header == null) return null
        val match = Regex("""bytes=(\d+)-(\d*)""").find(header) ?: return null
        val start = match.groupValues[1].toIntOrNull() ?: return null
        if (start < 0 || start >= total) return null
        val endText = match.groupValues[2]
        val end = if (endText.isEmpty()) total - 1 else minOf(endText.toIntOrNull() ?: return null, total - 1)
        if (end < start) return null
        return start to end
    }
}
