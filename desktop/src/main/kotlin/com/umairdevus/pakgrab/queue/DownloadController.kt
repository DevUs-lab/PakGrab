package com.umairdevus.pakgrab.queue

import com.umairdevus.pakgrab.data.DownloadStore
import com.umairdevus.pakgrab.data.SettingsStore
import com.umairdevus.pakgrab.engine.DownloadEngine
import com.umairdevus.pakgrab.engine.EngineHandle
import com.umairdevus.pakgrab.engine.EngineListener
import com.umairdevus.pakgrab.engine.EngineRequest
import com.umairdevus.pakgrab.engine.ProgressUpdate
import com.umairdevus.pakgrab.log.DownloadLogger
import com.umairdevus.pakgrab.model.DownloadMode
import com.umairdevus.pakgrab.model.DownloadRecord
import com.umairdevus.pakgrab.model.DownloadStatus
import com.umairdevus.pakgrab.util.ErrorKind
import com.umairdevus.pakgrab.util.ErrorMessages
import com.umairdevus.pakgrab.util.UrlValidator
import java.io.File
import java.util.UUID

/**
 * Persistent download queue with bounded concurrency.
 *
 * A record is created immediately (QUEUED), the engine starts it when a slot
 * is free, and every state change is written to [DownloadStore]. Pause and
 * cancel stop the process; resume/retry start a fresh process with yt-dlp's
 * --continue flag so partial files are reused.
 */
class DownloadController(
    private val store: DownloadStore,
    private val settingsStore: SettingsStore,
    private val engine: DownloadEngine,
    private val logger: DownloadLogger,
    private val defaultDownloadDir: () -> File,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private val lock = Any()
    private val active = mutableMapOf<String, ActiveJob>()
    private val pending = ArrayDeque<String>()

    init {
        // Recover cleanly from an app crash/close: interrupted items become
        // paused so the user can resume them without losing partial files.
        store.records.value
            .filter { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED }
            .forEach { record ->
                store.update(record.id) {
                    it.copy(status = DownloadStatus.PAUSED, speedBytesPerSec = 0L, etaSeconds = null)
                }
            }
    }

    /** Creates a record, validates the URL and starts/pends the download. */
    fun enqueue(
        rawUrl: String,
        mode: DownloadMode,
        formatId: String? = null,
        title: String? = null,
        thumbnailUrl: String? = null,
        referrer: String? = null,
        suggestedFilename: String? = null,
    ): DownloadRecord {
        val url = UrlValidator.validate(rawUrl)
        val cleanReferrer = referrer?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { value -> runCatching { UrlValidator.validate(value) }.getOrNull() }
        val cleanFilename = suggestedFilename?.trim()?.takeIf { it.isNotEmpty() }
        val record = DownloadRecord(
            id = idGenerator(),
            url = url,
            title = title?.trim()?.takeIf { it.isNotEmpty() } ?: UrlValidator.host(url),
            thumbnailUrl = thumbnailUrl,
            mode = mode,
            formatId = formatId,
            referrer = cleanReferrer,
            suggestedFilename = cleanFilename,
            status = DownloadStatus.QUEUED,
            createdAt = clock(),
        )
        synchronized(lock) {
            store.upsert(record)
            pending.addLast(record.id)
            pumpLocked()
        }
        logger.log(record.id, "INFO", "Queued download (${mode.name}): ${UrlValidator.redactUrl(url)}")
        return store.get(record.id) ?: record
    }

    fun pause(id: String) {
        synchronized(lock) {
            pending.remove(id)
            val job = active.remove(id)
            if (job != null) {
                job.stopReason = StopReason.PAUSE
                job.handle?.stop()
            }
            store.update(id) { current ->
                if (current.status == DownloadStatus.DOWNLOADING || current.status == DownloadStatus.QUEUED) {
                    current.copy(
                        status = DownloadStatus.PAUSED,
                        speedBytesPerSec = 0L,
                        etaSeconds = null,
                    )
                } else {
                    current
                }
            }
            pumpLocked()
        }
        logger.log(id, "INFO", "Paused download")
    }

    /** Resumes a paused/failed/cancelled record, keeping partial files. */
    fun resume(id: String) = requeue(id, resetProgress = false)

    /** Retries a failed/cancelled/paused record from the beginning of progress. */
    fun retry(id: String) = requeue(id, resetProgress = true)

    private fun requeue(id: String, resetProgress: Boolean) {
        var started = false
        synchronized(lock) {
            val record = store.get(id) ?: return
            if (record.status != DownloadStatus.PAUSED &&
                record.status != DownloadStatus.FAILED &&
                record.status != DownloadStatus.CANCELLED
            ) {
                return
            }
            store.update(id) { current ->
                current.copy(
                    status = DownloadStatus.QUEUED,
                    progressPercent = if (resetProgress) 0.0 else current.progressPercent,
                    speedBytesPerSec = 0L,
                    etaSeconds = null,
                    completedAt = null,
                    errorMessage = null,
                )
            }
            if (id !in active && id !in pending) {
                pending.addFirst(id)
                started = true
            }
            pumpLocked()
        }
        if (started) logger.log(id, "INFO", if (resetProgress) "Retrying download" else "Resuming download")
    }

    fun cancel(id: String) {
        synchronized(lock) {
            pending.remove(id)
            val job = active.remove(id)
            if (job != null) {
                job.stopReason = StopReason.CANCEL
                job.handle?.stop()
            }
            store.update(id) { current ->
                if (current.status == DownloadStatus.COMPLETED) current
                else current.copy(
                    status = DownloadStatus.CANCELLED,
                    speedBytesPerSec = 0L,
                    etaSeconds = null,
                )
            }
            pumpLocked()
        }
        logger.log(id, "INFO", "Cancelled download")
    }

    /** Removes a non-active record from the list/history. */
    fun remove(id: String): Boolean {
        var removed = false
        synchronized(lock) {
            if (id in active) return false
            pending.remove(id)
            if (store.get(id) != null) {
                store.remove(id)
                removed = true
            }
        }
        return removed
    }

    /**
     * Called when the network comes back: automatically retries items that
     * failed because of a network error. Manually paused items stay paused.
     */
    fun onNetworkRegained() {
        val failed = store.records.value.filter { record ->
            record.status == DownloadStatus.FAILED &&
                ErrorMessages.classify(record.errorMessage.orEmpty()) == ErrorKind.NETWORK
        }
        failed.forEach { retry(it.id) }
    }

    /** Stops running processes and marks them paused before the app exits. */
    fun shutdown() {
        val running = synchronized(lock) {
            val copy = active.values.toList()
            copy.forEach { job ->
                job.stopReason = StopReason.SHUTDOWN
                job.handle?.stop()
                store.update(job.id) { current ->
                    if (current.status == DownloadStatus.DOWNLOADING) {
                        current.copy(status = DownloadStatus.PAUSED, speedBytesPerSec = 0L, etaSeconds = null)
                    } else current
                }
            }
            active.clear()
            pending.clear()
            copy
        }
        running.forEach { logger.log(it.id, "INFO", "Stopped on app exit") }
    }

    private fun pumpLocked() {
        val limit = settingsStore.current.concurrentDownloads.coerceIn(1, 5)
        while (active.size < limit && pending.isNotEmpty()) {
            val id = pending.removeFirst()
            val record = store.get(id) ?: continue
            if (record.status != DownloadStatus.QUEUED) continue
            startLocked(record)
        }
    }

    private fun startLocked(record: DownloadRecord) {
        val job = ActiveJob(record.id)
        active[record.id] = job
        val outputDir = resolveOutputDir()
        store.upsert(
            record.copy(
                status = DownloadStatus.DOWNLOADING,
                speedBytesPerSec = 0L,
                etaSeconds = null,
                completedAt = null,
                errorMessage = null,
            ),
        )
        val request = EngineRequest(
            downloadId = record.id,
            url = record.url,
            mode = record.mode,
            formatId = record.formatId,
            outputDir = outputDir,
            concurrentFragments = settingsStore.current.fragmentConnections,
            referrer = record.referrer,
            suggestedFilename = record.suggestedFilename,
            speedLimitBytesPerSec = settingsStore.current.speedLimitKbps.toLong() * 1024L,
        )
        val listener = object : EngineListener {
            override fun onProgress(update: ProgressUpdate) {
                synchronized(lock) {
                    if (active[record.id] !== job) return
                    store.update(record.id) { current ->
                        current.copy(
                            progressPercent = update.percent ?: current.progressPercent,
                            speedBytesPerSec = update.speedBytesPerSec ?: 0L,
                            etaSeconds = update.etaSeconds,
                        )
                    }
                }
            }

            override fun onFilePath(path: String) {
                synchronized(lock) {
                    if (active[record.id] !== job) return
                    if (path.isNotBlank()) {
                        store.update(record.id) { it.copy(filePath = path) }
                    }
                }
            }

            override fun onLogLine(line: String) = Unit

            override fun onExit(exitCode: Int, errorMessage: String?) {
                synchronized(lock) {
                    if (active[record.id] !== job) return
                    active.remove(record.id)
                    if (job.stopReason != StopReason.NONE) return
                    if (exitCode == 0) {
                        store.update(record.id) { current ->
                            current.copy(
                                status = DownloadStatus.COMPLETED,
                                progressPercent = 100.0,
                                speedBytesPerSec = 0L,
                                etaSeconds = null,
                                completedAt = clock(),
                                errorMessage = null,
                            )
                        }
                    } else {
                        store.update(record.id) { current ->
                            current.copy(
                                status = DownloadStatus.FAILED,
                                speedBytesPerSec = 0L,
                                etaSeconds = null,
                                completedAt = null,
                                errorMessage = errorMessage ?: "Download failed",
                            )
                        }
                    }
                    pumpLocked()
                }
            }
        }
        val handle: EngineHandle = try {
            engine.start(request, listener)
        } catch (e: Exception) {
            active.remove(record.id)
            store.update(record.id) { current ->
                current.copy(
                    status = DownloadStatus.FAILED,
                    speedBytesPerSec = 0L,
                    etaSeconds = null,
                    errorMessage = "Could not start download: ${e.message ?: e.javaClass.simpleName}",
                )
            }
            return
        }
        if (active[record.id] === job) {
            job.handle = handle
        } else {
            handle.stop()
        }
    }

    private fun resolveOutputDir(): File {
        val configured = settingsStore.current.downloadFolder.trim()
        return if (configured.isNotEmpty()) File(configured) else defaultDownloadDir()
    }

    private enum class StopReason { NONE, PAUSE, CANCEL, SHUTDOWN }

    private class ActiveJob(val id: String) {
        var handle: EngineHandle? = null
        var stopReason: StopReason = StopReason.NONE
    }
}
