package com.umairdevus.pakgrab.data.log

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Writes per-download JSON log entries to app-private storage at
 * `<filesDir>/logs/downloads.jsonl`.
 *
 * Any query parameter whose name is `oauth_token`, `access_token`, or `token`
 * is stripped from URLs before they are written to disk, and cookie values
 * are removed by [SecretRedactor].
 */
@Singleton
class DownloadLogger @Inject constructor(
    @ApplicationContext private val context: Context
) {

    private val logFile: File by lazy {
        val dir = File(context.filesDir, "logs")
        dir.mkdirs()
        File(dir, "downloads.jsonl")
    }

    private val dateFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)

    /**
     * Append a JSON log entry for a download event.
     *
     * @param downloadId  Unique ID of the download.
     * @param event       Short event name, e.g. "STARTED", "COMPLETED", "FAILED".
     * @param url         The original URL — private tokens are stripped automatically.
     * @param message     Optional human-readable detail.
     */
    suspend fun log(
        downloadId: String,
        event: String,
        url: String,
        message: String? = null
    ) = withContext(Dispatchers.IO) {
        val entry = JSONObject().apply {
            put("id", downloadId)
            put("event", event)
            put("url", SecretRedactor.redact(stripSensitiveParams(url)))
            put("ts", dateFormat.format(Date()))
            if (message != null) put("message", SecretRedactor.redact(message))
        }
        logFile.appendText(entry.toString() + "\n", Charsets.UTF_8)
    }

    /**
     * Remove query parameters named `oauth_token`, `access_token`, or `token`
     * (case-insensitive) from [url].  Returns the original string unchanged if
     * it cannot be parsed as a URL.
     */
    fun stripSensitiveParams(url: String): String {
        return try {
            val uri = android.net.Uri.parse(url)
            val sensitiveKeys = setOf("oauth_token", "access_token", "token")
            val builder = uri.buildUpon().clearQuery()
            uri.queryParameterNames.forEach { key ->
                if (key.lowercase(Locale.ROOT) !in sensitiveKeys) {
                    // uri.getQueryParameter returns the first value for that key
                    builder.appendQueryParameter(key, uri.getQueryParameter(key))
                }
            }
            builder.build().toString()
        } catch (_: Exception) {
            url
        }
    }

    /** Delete the log file (e.g. when the user clears history). */
    suspend fun clearLogs() = withContext(Dispatchers.IO) {
        logFile.delete()
    }

    /** Return the raw log content as a string for the "Copy log" button. */
    suspend fun readLogs(): String = withContext(Dispatchers.IO) {
        if (logFile.exists()) logFile.readText(Charsets.UTF_8) else ""
    }
}
