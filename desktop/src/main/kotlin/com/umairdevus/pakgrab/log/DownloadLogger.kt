package com.umairdevus.pakgrab.log

import com.umairdevus.pakgrab.util.SecretRedactor
import com.umairdevus.pakgrab.util.UrlValidator
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.time.Instant

/**
 * Local JSON-lines log. Every entry carries a timestamp, level and download
 * id, and URLs are redacted before writing so private tokens stay out of logs.
 */
class DownloadLogger(private val logDir: File) {

    private val lock = Any()

    val logFile: File get() = File(logDir, "pakgrab.log")

    fun log(downloadId: String, level: String = "INFO", message: String) {
        val safeMessage = SecretRedactor.redact(UrlValidator.redactUrlsInText(message))
        val line = buildJsonObject {
            put("time", Instant.now().toString())
            put("level", level)
            put("downloadId", downloadId)
            put("message", safeMessage)
        }.toString()
        synchronized(lock) {
            runCatching {
                logDir.mkdirs()
                logFile.appendText("$line\n", Charsets.UTF_8)
            }
        }
    }

    /** Returns the most recent log lines for [downloadId], newest last. */
    fun readFor(downloadId: String, maxLines: Int = 200): List<String> =
        synchronized(lock) {
            runCatching {
                if (!logFile.exists()) return emptyList()
                logFile.readLines(Charsets.UTF_8)
                    .filter { it.contains("\"downloadId\":\"$downloadId\"") }
                    .takeLast(maxLines)
            }.getOrDefault(emptyList())
        }

    /** Returns recent lines (all downloads) newest last, capped. */
    fun readRecent(maxLines: Int = 200): List<String> =
        synchronized(lock) {
            runCatching {
                if (!logFile.exists()) return emptyList()
                logFile.readLines(Charsets.UTF_8).takeLast(maxLines)
            }.getOrDefault(emptyList())
        }
}
