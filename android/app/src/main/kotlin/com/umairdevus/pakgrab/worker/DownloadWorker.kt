package com.umairdevus.pakgrab.worker

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.umairdevus.pakgrab.data.engine.DownloadEngine
import com.umairdevus.pakgrab.data.engine.DownloadErrorKind
import com.umairdevus.pakgrab.data.engine.DownloadErrorMessages
import com.umairdevus.pakgrab.data.engine.DownloadExporter
import com.umairdevus.pakgrab.data.engine.DownloadFormat
import com.umairdevus.pakgrab.data.engine.DownloadOutput
import com.umairdevus.pakgrab.data.engine.DownloadRequest
import com.umairdevus.pakgrab.data.engine.FilenameSanitizer
import com.umairdevus.pakgrab.data.engine.VpnStatus
import com.umairdevus.pakgrab.data.log.DownloadLogger
import com.umairdevus.pakgrab.data.log.SecretRedactor
import com.umairdevus.pakgrab.data.model.DownloadStatus
import com.umairdevus.pakgrab.data.repository.DownloadRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException

/**
 * WorkManager worker that drives a single yt-dlp download to completion.
 *
 * Input data keys ([KEY_*]) are set by [DownloadQueue] when enqueuing work.
 * The worker calls [DownloadEngine.start] or [DownloadEngine.resume] depending
 * on the current [DownloadStatus] of the record, streams progress back to
 * [DownloadRepository], and transitions the record through the status lifecycle:
 *
 *   QUEUED → DOWNLOADING → COMPLETED
 *                       └→ FAILED    (on exception)
 *
 * If the status is already PAUSED or CANCELLED when the worker runs, it
 * exits without starting the engine.
 *
 * Output data key [KEY_OUT_DOWNLOAD_ID] carries the download ID on success
 * so [DownloadQueue] can dequeue the job and release a slot.
 */
@HiltWorker
class DownloadWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val engine: DownloadEngine,
    private val repository: DownloadRepository,
    private val logger: DownloadLogger,
    private val exporter: DownloadExporter,
) : CoroutineWorker(appContext, params) {

    companion object {
        private const val TAG = "DownloadWorker"

        const val KEY_DOWNLOAD_ID = "download_id"
        const val KEY_URL = "url"
        const val KEY_FORMAT_ID = "format_id"
        const val KEY_OUTPUT_DIR = "output_dir"
        const val KEY_RESUME = "resume"

        const val KEY_OUT_DOWNLOAD_ID = "out_download_id"
        const val KEY_OUT_ERROR = "out_error"
    }

    override suspend fun doWork(): Result {
        val downloadId = inputData.getString(KEY_DOWNLOAD_ID)
            ?: return Result.failure(workDataOf(KEY_OUT_ERROR to "Missing download_id"))
        val url = inputData.getString(KEY_URL)
            ?: return Result.failure(workDataOf(KEY_OUT_ERROR to "Missing url"))
        val formatId = inputData.getString(KEY_FORMAT_ID)
            ?: return Result.failure(workDataOf(KEY_OUT_ERROR to "Missing format_id"))
        val outputDir = inputData.getString(KEY_OUTPUT_DIR)
            ?: return Result.failure(workDataOf(KEY_OUT_ERROR to "Missing output_dir"))
        val resume = inputData.getBoolean(KEY_RESUME, false)

        // Respect PAUSED / CANCELLED states set externally
        val record = repository.getById(downloadId)
        if (record != null) {
            when (record.status) {
                // A fresh start must respect a pause requested before the
                // worker began.  A resume run (KEY_RESUME=true) is expected to
                // begin from PAUSED and transitions to DOWNLOADING below.
                DownloadStatus.PAUSED -> if (!resume) {
                    Log.d(TAG, "[$downloadId] still PAUSED — aborting worker run")
                    return Result.success(workDataOf(KEY_OUT_DOWNLOAD_ID to downloadId))
                }
                DownloadStatus.CANCELLED -> {
                    Log.d(TAG, "[$downloadId] CANCELLED — aborting worker run")
                    repository.updateStatus(downloadId, DownloadStatus.CANCELLED)
                    return Result.success(workDataOf(KEY_OUT_DOWNLOAD_ID to downloadId))
                }
                else -> Unit
            }
        }

        repository.updateStatusWithError(downloadId, DownloadStatus.DOWNLOADING, null)
        logger.log(downloadId, if (resume) "RESUMED" else "STARTED", url)

        return try {
            val request = DownloadRequest(
                url = url,
                formatId = formatId,
                outputDir = outputDir,
                downloadId = downloadId,
            )

            val onProgress = { progress: Float, eta: Long, _: String ->
                // isStopped is set by WorkManager when the worker is cancelled
                if (!isStopped) {
                    val percent = progress.roundToInt().coerceIn(0, 100)
                    // Update progress best-effort; ignore suspend here — called from non-suspend lambda
                    kotlinx.coroutines.runBlocking {
                        repository.updateProgress(
                            id = downloadId,
                            progressPercent = percent,
                            speedBytesPerSec = 0L,
                            etaSeconds = eta.takeIf { it >= 0 },
                        )
                    }
                }
            }

            if (resume) {
                engine.resume(request, onProgress)
            } else {
                engine.start(request, onProgress)
            }

            val title = record?.title.orEmpty().ifBlank { "video" }
            val produced = finalizeOutput(outputDir, downloadId, title, formatId)
            val filePath = produced?.absolutePath ?: ""
            if (produced != null) {
                val published = exporter.publish(produced, DownloadOutput.mimeTypeFor(produced.name))
                if (published != null) {
                    logger.log(downloadId, "SAVED", url, published)
                } else {
                    logger.log(downloadId, "SAVED_PRIVATE", url, filePath)
                }
            }
            repository.markCompleted(downloadId, filePath, System.currentTimeMillis())
            logger.log(downloadId, "COMPLETED", url, filePath.takeIf { it.isNotBlank() })

            Result.success(workDataOf(KEY_OUT_DOWNLOAD_ID to downloadId))
        } catch (ex: CancellationException) {
            // Worker was stopped/cancelled by WorkManager; keep the record for retry.
            throw ex
        } catch (ex: Exception) {
            // Never log the raw exception: yt-dlp stderr could contain cookie
            // values or tokens. Redact before logging, storing or notifying.
            val rawMessage = SecretRedactor.redact(ex.message ?: "Unknown error")
            Log.e(TAG, "[$downloadId] download failed: $rawMessage")
            // Check if cancelled externally
            val current = repository.getById(downloadId)
            when (current?.status) {
                DownloadStatus.PAUSED -> {
                    logger.log(downloadId, "PAUSED", url)
                    Result.success(workDataOf(KEY_OUT_DOWNLOAD_ID to downloadId))
                }
                DownloadStatus.CANCELLED -> {
                    logger.log(downloadId, "CANCELLED", url)
                    Result.success(workDataOf(KEY_OUT_DOWNLOAD_ID to downloadId))
                }
                else -> {
                    val vpnActive = VpnStatus.isVpnActive(applicationContext)
                    val userMessage = DownloadErrorMessages.userMessage(rawMessage, vpnActive)
                    if (DownloadErrorMessages.classify(rawMessage) == DownloadErrorKind.NETWORK) {
                        // Keep the partial file and mark PAUSED so the
                        // connectivity callback can resume automatically when
                        // the network (or VPN) comes back.
                        repository.updateStatusWithError(downloadId, DownloadStatus.PAUSED, userMessage)
                        logger.log(downloadId, "NETWORK_ERROR", url, rawMessage)
                        Result.success(workDataOf(KEY_OUT_DOWNLOAD_ID to downloadId))
                    } else {
                        repository.updateStatusWithError(downloadId, DownloadStatus.FAILED, userMessage)
                        logger.log(downloadId, "FAILED", url, rawMessage)
                        Result.failure(workDataOf(
                            KEY_OUT_DOWNLOAD_ID to downloadId,
                            KEY_OUT_ERROR to userMessage,
                        ))
                    }
                }
            }
        }
    }

    /**
     * Finds the file yt-dlp produced for [downloadId] in [outputDir], renames it
     * to a sanitized version of [title] and returns the resulting file.
     */
    private fun finalizeOutput(
        outputDir: String,
        downloadId: String,
        title: String,
        formatId: String,
    ): File? {
        val dir = File(outputDir)
        val produced = dir.listFiles()
            ?.filter { file ->
                file.isFile &&
                    file.name.startsWith("$downloadId.") &&
                    !file.name.endsWith(".part") &&
                    !file.name.endsWith(".ytdl") &&
                    !Regex("""\.f\d+\.""").containsMatchIn(file.name)
            }
            ?.maxByOrNull { it.lastModified() }
        if (produced == null) {
            Log.w(TAG, "No output file found for $downloadId in $outputDir")
            return null
        }
        val extension = produced.extension.ifBlank {
            if (DownloadFormat.isAudioOnly(formatId)) "mp3" else "mp4"
        }
        val base = FilenameSanitizer.sanitize(title).take(120)
        val destination = DownloadOutput.uniqueFile(dir, base, extension)
        return if (produced.renameTo(destination)) destination else produced
    }
}
