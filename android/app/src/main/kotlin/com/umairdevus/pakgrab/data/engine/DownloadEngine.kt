package com.umairdevus.pakgrab.data.engine

import com.umairdevus.pakgrab.data.auth.YoutubeAuthManager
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
 * Download options applied to every request (see [DownloadRequestBuilder]):
 * - `--concurrent-fragments 4`  — faster fragmented streams
 * - `--socket-timeout 30`       — connection timeout (seconds)
 * - `--retries 3`               — conservative transient-error retries
 * - `--fragment-retries 3`      — stall detection without hammering
 * - `--extractor-retries 0`     — do not repeatedly retry extractor/HTTP 429
 * - `--retry-sleep 5`           — seconds between retries
 * - `--no-part`                 — write directly; easier to resume
 * - `--cookies <private file>`  — ONLY for YouTube URLs when the user imported
 *                                 a cookies.txt in Settings; never for other sites.
 *
 * Resume is implemented by restarting the request with `--continue`.
 * Pause destroys the in-progress yt-dlp process by its [DownloadRequest.downloadId].
 */
@Singleton
class DownloadEngine @Inject constructor(
    private val youtubeAuthManager: YoutubeAuthManager,
) {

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
        destroyStaleProcess(request.downloadId)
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
        destroyStaleProcess(request.downloadId)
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

    /**
     * youtubedl-android keeps a process map keyed by download id. If an earlier
     * worker was stopped by WorkManager/OEM job scheduling, its process can
     * still be registered and the next run fails with "Process ID already
     * exists". Clear any stale entry before registering this run.
     */
    private fun destroyStaleProcess(downloadId: String) {
        runCatching { YoutubeDL.getInstance().destroyProcessById(downloadId) }
    }

    private fun buildRequest(request: DownloadRequest, resume: Boolean): YoutubeDLRequest {
        // Deterministic filename per download id: the worker can reliably find
        // and rename the finished file (title-based names may be rewritten by
        // yt-dlp, carry odd characters, or collide).
        val sanitizedTemplate = FilenameSanitizer.sanitize("${request.downloadId}.%(ext)s")
        val outputPath = "${request.outputDir}/$sanitizedTemplate"
        val authArgs = youtubeAuthManager.authArgsFor(request.url)
        return DownloadRequestBuilder.buildDownload(
            url = request.url,
            formatId = request.formatId,
            outputPath = outputPath,
            resume = resume,
            authArgs = authArgs,
        )
    }
}
