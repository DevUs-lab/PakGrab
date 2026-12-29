package com.umairdevus.pakgrab.service

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.umairdevus.pakgrab.data.engine.DownloadEngine
import com.umairdevus.pakgrab.data.model.DownloadRecord
import com.umairdevus.pakgrab.data.model.DownloadStatus
import com.umairdevus.pakgrab.data.repository.DownloadRepository
import com.umairdevus.pakgrab.data.settings.SettingsRepository
import com.umairdevus.pakgrab.worker.DownloadWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages the download queue with bounded concurrency.
 *
 * - Reads the allowed-concurrent-downloads limit from [SettingsRepository].
 * - Enqueues [DownloadWorker] jobs via WorkManager, keeping at most N active
 *   at a time (where N comes from settings).
 * - Exposes [activeDownloads] as a [StateFlow] of currently-running IDs.
 * - Registers a [ConnectivityManager.NetworkCallback] that resumes any
 *   PAUSED or DOWNLOADING records when connectivity is regained.
 * - Starts/stops [DownloadService] automatically based on queue activity.
 */
@Singleton
class DownloadQueue @Inject constructor(
    @ApplicationContext private val context: Context,
    private val workManager: WorkManager,
    private val repository: DownloadRepository,
    private val settingsRepository: SettingsRepository,
    private val notificationHelper: NotificationHelper,
    private val downloadEngine: DownloadEngine,
) {

    companion object {
        private const val TAG = "DownloadQueue"
        private const val WORK_TAG = "pakgrab_download"
        private const val BACKOFF_DELAY_SECONDS = 30L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * Input data of the most recent work request enqueued per download id.
     * Lets instrumented tests assert on the worker request contract (resume
     * flag, download id, url) without running any worker body.
     */
    private val enqueuedInputDataById = ConcurrentHashMap<String, Data>()

    // IDs currently running in WorkManager
    private val _activeDownloads = MutableStateFlow<Set<String>>(emptySet())
    val activeDownloads: StateFlow<Set<String>> = _activeDownloads.asStateFlow()

    // Waiting to be promoted to active once a slot opens
    private val pending = ArrayDeque<DownloadRecord>()

    private var connectivityRegistered = false

    /**
     * When false, the connectivity callback is never registered, so network
     * regained cannot auto-resume records. Instrumented tests set this to
     * false to keep the pause → resume segment of the lifecycle deterministic
     * on a connected emulator (otherwise an onAvailable callback firing while
     * a record is PAUSED re-enqueues it outside the test's control).
     */
    @VisibleForTesting
    @Volatile
    var autoResumeOnConnectivityRegained = true

    // -------------------------------------------------------------------------
    // Public API
    // -------------------------------------------------------------------------

    /**
     * Add [record] to the queue.  If a slot is available it starts immediately;
     * otherwise the record is held in [pending] and started when a slot opens.
     */
    fun enqueue(record: DownloadRecord) {
        scope.launch {
            val limit = settingsRepository.concurrentDownloads.first()
            if (_activeDownloads.value.size < limit) {
                startWorker(record, resume = false)
            } else {
                pending.addLast(record)
                Log.d(TAG, "[${record.id}] queued (pending: ${pending.size})")
            }
            ensureServiceRunning()
            ensureConnectivityCallback()
        }
    }

    /**
     * Inserts a new [record] and enqueues it using the queue's
     * application-lifetime scope. Safe to call from a ViewModel whose Activity
     * is about to finish (e.g. the share bottom sheet).
     */
    fun enqueueNew(record: DownloadRecord) {
        scope.launch {
            repository.insert(record)
            enqueue(record)
        }
    }

    /** Pause the download identified by [downloadId]. */
    fun pause(downloadId: String) {
        scope.launch {
            repository.updateStatus(downloadId, DownloadStatus.PAUSED)
            runCatching { downloadEngine.pause(downloadId) }
            workManager.cancelUniqueWork(downloadId)
            _activeDownloads.value = _activeDownloads.value - downloadId
            promotePending()
            updateForegroundNotification()
            if (_activeDownloads.value.isEmpty()) stopService()
        }
    }

    /**
     * Input data of the most recent work request enqueued for [downloadId];
     * test-visible so instrumented tests can assert the worker request
     * contract (resume flag, download id, url) without running worker bodies.
     */
    @VisibleForTesting
    fun lastEnqueuedInputData(downloadId: String): Data? =
        enqueuedInputDataById[downloadId]

    /** Resume a previously PAUSED download. */
    fun resume(record: DownloadRecord) {
        scope.launch {
            val limit = settingsRepository.concurrentDownloads.first()
            if (_activeDownloads.value.size < limit) {
                startWorker(record, resume = true)
                ensureServiceRunning()
            } else {
                // Push to front so it's next in line
                pending.addFirst(record)
            }
        }
    }

    /** Cancel a download — it will not be retried. */
    fun cancel(downloadId: String) {
        scope.launch {
            repository.updateStatus(downloadId, DownloadStatus.CANCELLED)
            runCatching { downloadEngine.pause(downloadId) }
            workManager.cancelUniqueWork(downloadId)
            _activeDownloads.value = _activeDownloads.value - downloadId
            pending.removeAll { it.id == downloadId }
            notificationHelper.cancel(downloadId)
            promotePending()
            updateForegroundNotification()
            if (_activeDownloads.value.isEmpty()) stopService()
        }
    }

    // -------------------------------------------------------------------------
    // Internal helpers
    // -------------------------------------------------------------------------

    private fun startWorker(record: DownloadRecord, resume: Boolean) {
        val baseDir = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS)
            ?: File(context.filesDir, "downloads")
        if (!baseDir.exists()) baseDir.mkdirs()
        val outputDir = baseDir.absolutePath

        val inputData = Data.Builder()
            .putString(DownloadWorker.KEY_DOWNLOAD_ID, record.id)
            .putString(DownloadWorker.KEY_URL, record.url)
            .putString(DownloadWorker.KEY_FORMAT_ID, record.format)
            .putString(DownloadWorker.KEY_OUTPUT_DIR, outputDir)
            .putBoolean(DownloadWorker.KEY_RESUME, resume)
            .build()

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        // Recorded before the enqueue call so a test observing the new work
        // chain always finds the request data already in place.
        enqueuedInputDataById[record.id] = inputData

        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(inputData)
            .setConstraints(constraints)
            .addTag(WORK_TAG)
            .addTag(record.id)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_DELAY_SECONDS, TimeUnit.SECONDS)
            .build()

        workManager.enqueueUniqueWork(
            record.id,
            androidx.work.ExistingWorkPolicy.KEEP,
            request,
        )

        _activeDownloads.value = _activeDownloads.value + record.id
        Log.d(TAG, "[${record.id}] worker enqueued (resume=$resume)")

        // Observe completion to drain the pending queue
        scope.launch {
            workManager.getWorkInfosForUniqueWorkFlow(record.id)
                .collect { infos ->
                    val info = infos.firstOrNull() ?: return@collect
                    if (info.state.isFinished) {
                        onWorkerFinished(record, info)
                    }
                }
        }
    }

    private suspend fun onWorkerFinished(record: DownloadRecord, info: WorkInfo) {
        _activeDownloads.value = _activeDownloads.value - record.id
        when (info.state) {
            WorkInfo.State.SUCCEEDED -> {
                // A worker can also finish as SUCCEEDED when it observed a
                // pause/cancel before running; only notify completion when the
                // record actually reached COMPLETED.
                if (repository.getById(record.id)?.status == DownloadStatus.COMPLETED) {
                    notificationHelper.notifyCompleted(record.id, record.title)
                }
            }
            WorkInfo.State.FAILED -> {
                val error = info.outputData.getString(DownloadWorker.KEY_OUT_ERROR) ?: "Unknown error"
                notificationHelper.notifyError(record.id, record.title, error)
            }
            else -> Unit
        }
        promotePending()
        updateForegroundNotification()
        if (_activeDownloads.value.isEmpty()) stopService()
    }

    private suspend fun promotePending() {
        val limit = settingsRepository.concurrentDownloads.first()
        while (_activeDownloads.value.size < limit && pending.isNotEmpty()) {
            val next = pending.removeFirst()
            startWorker(next, resume = false)
        }
    }

    private fun updateForegroundNotification() {
        val active = _activeDownloads.value
        if (active.isEmpty()) return
        // Show generic "N download(s) in progress" in the persistent notification
        val intent = Intent(context, DownloadService::class.java).apply {
            action = DownloadService.ACTION_UPDATE
            putExtra(DownloadService.EXTRA_TITLE, "${active.size} download(s) in progress")
            putExtra(DownloadService.EXTRA_PROGRESS, 0)
            putExtra(DownloadService.EXTRA_INDETERMINATE, true)
        }
        context.startService(intent)
    }

    private fun ensureServiceRunning() {
        val intent = Intent(context, DownloadService::class.java).apply {
            action = DownloadService.ACTION_UPDATE
            putExtra(DownloadService.EXTRA_TITLE, "Downloading…")
            putExtra(DownloadService.EXTRA_PROGRESS, 0)
            putExtra(DownloadService.EXTRA_INDETERMINATE, true)
        }
        runCatching { ContextCompat.startForegroundService(context, intent) }
            .onFailure { Log.w(TAG, "Could not start foreground service", it) }
    }

    private fun stopService() {
        runCatching { context.stopService(Intent(context, DownloadService::class.java)) }
            .onFailure { Log.w(TAG, "Could not stop foreground service", it) }
    }

    // -------------------------------------------------------------------------
    // Network change detection
    // -------------------------------------------------------------------------

    private fun ensureConnectivityCallback() {
        if (connectivityRegistered) return
        if (!autoResumeOnConnectivityRegained) return
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        cm.registerNetworkCallback(request, networkCallback)
        connectivityRegistered = true
        Log.d(TAG, "ConnectivityManager callback registered")
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            Log.d(TAG, "Network available — checking for paused downloads")
            scope.launch { resumePausedDownloads() }
        }
    }

    private suspend fun resumePausedDownloads() {
        val records = repository.getAll().first()
        records.filter { it.status == DownloadStatus.PAUSED || it.status == DownloadStatus.DOWNLOADING }
            .forEach { record ->
                if (record.id !in _activeDownloads.value) {
                    Log.d(TAG, "[${record.id}] resuming after network regained")
                    val limit = settingsRepository.concurrentDownloads.first()
                    if (_activeDownloads.value.size < limit) {
                        startWorker(record, resume = true)
                        ensureServiceRunning()
                    } else {
                        pending.addLast(record)
                    }
                }
            }
    }
}
