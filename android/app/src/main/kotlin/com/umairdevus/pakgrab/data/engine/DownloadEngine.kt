package com.umairdevus.pakgrab.data.engine

import android.util.Log
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Executes, pauses and resumes yt-dlp downloads via the YoutubeDL-Android
 * request-object API.  URLs are NEVER passed through a shell string.
 *
 * Download options applied to every request:
 * - `--concurrent-fragments 4`  — faster fragmented streams
 * - `--socket-timeout 30`       — connection timeout (seconds)
 * - `--retries 10`              — retry count on transient errors
 * - `--retry-sleep 5`           — seconds between retries
 * - stall detection: `--fragment-retries 10` + download archive keeps progress
 * - output template `%(title)s.%(ext)s`
 *
 * Resume is implemented by restarting the request with `--continue`.
 * Pause destroys the in-progress yt-dlp process by its [DownloadRequest.downloadId].
 */
@Singleton
class DownloadEngine @Inject constructor() {

    companion object {
        private const val TAG = "DownloadEngine"
        private const val CONCURRENT_FRAGMENTS = 4
        private const val SOCKET_TIMEOUT_SECS = 30
        private const val RETRIES = 10
        private const val RETRY_SLEEP_SECS = 5
    }

    /**
     * Start a new download for [request].
     *
     * @param request  Validated [DownloadRequest].  The URL is re-validated
     *                 here as a defence-in-depth measure.
     * @param onProgress  Called on every progress update from yt-dlp.
     *                    Parameters: (progressPercent, etaSeconds, speedString).
     * @throws IllegalArgumentException if the URL fails validation.
     * @throws com.yausername.youtubedl_android.YoutubeDLException on engine errors.
     */
    suspend fun start(
        request: DownloadRequest,
        onProgress: ((Float, Long, String) -> Unit)? = null,
    ) = withContext(Dispatchers.IO) {
        UrlValidator.validate(request.url)
        val ytRequest = buildRequest(request, resume = false)
        YoutubeDL.getInstance().execute(
            ytRequest,
            request.downloadId,
            onProgress,
        )
    }

    /**
     * Resume a previously paused download.
     *
     * Passes `--continue` so yt-dlp skips already-downloaded fragments.
     *
     * @throws IllegalArgumentException if the URL fails validation.
     */
    suspend fun resume(
        request: DownloadRequest,
        onProgress: ((Float, Long, String) -> Unit)? = null,
    ) = withContext(Dispatchers.IO) {
        UrlValidator.validate(request.url)
        val ytRequest = buildRequest(request, resume = true)
        YoutubeDL.getInstance().execute(
            ytRequest,
            request.downloadId,
            onProgress,
        )
    }

    /**
     * Pause (kill) the in-progress download identified by
     * [DownloadRequest.downloadId].
     *
     * @return `true` if the process was found and destroyed.
     */
    fun pause(downloadId: String): Boolean {
        return YoutubeDL.getInstance().destroyProcessById(downloadId)
    }

    // -------------------------------------------------------------------------
    // Internal helpers
    // -------------------------------------------------------------------------

    private fun buildRequest(request: DownloadRequest, resume: Boolean): YoutubeDLRequest {
        // Deterministic filename per download id: the worker can reliably find
        // and rename the finished file (title-based names may be rewritten by
        // yt-dlp, carry odd characters, or collide).
        val sanitizedTemplate = FilenameSanitizer.sanitize("${request.downloadId}.%(ext)s")
        val outputPath = "${request.outputDir}/$sanitizedTemplate"

        return YoutubeDLRequest(request.url).apply {
            if (DownloadFormat.isAudioOnly(request.formatId)) {
                addOption("-f", "bestaudio/best")
                addOption("--extract-audio")
                addOption("--audio-format", "mp3")
                addOption("--audio-quality", "0")
            } else {
                addOption("-f", request.formatId)
                addOption("--merge-output-format", "mp4")
            }
            addOption("-o", outputPath)
            addOption("--concurrent-fragments", CONCURRENT_FRAGMENTS)
            addOption("--socket-timeout", SOCKET_TIMEOUT_SECS)
            addOption("--retries", RETRIES)
            addOption("--retry-sleep", RETRY_SLEEP_SECS)
            addOption("--no-part")          // write directly; easier to resume
            if (resume) {
                addOption("--continue")
            }
        }
    }
}
