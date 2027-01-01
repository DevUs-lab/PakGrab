package com.umairdevus.pakgrab.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Foreground service that keeps the download queue alive while downloads
 * are in progress.
 *
 * The service is started (and kept alive) by [DownloadQueue] whenever at
 * least one download is active, and stopped when the queue is empty.
 *
 * The notification is updated by [DownloadQueue] via [update].
 */
@AndroidEntryPoint
class DownloadService : Service() {

    @Inject
    lateinit var notificationHelper: NotificationHelper

    override fun onCreate() {
        super.onCreate()
        notificationHelper.createChannels()
        val notification = notificationHelper.buildForegroundNotification(
            title = "PakGrab",
            progressPercent = 0,
            indeterminate = true,
        )
        startForeground(NotificationHelper.FOREGROUND_NOTIFICATION_ID, notification)
        if (markCreatedAndConsumePendingStop()) stopSelf()
    }

    override fun onDestroy() {
        markDestroyed()
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_UPDATE -> {
                val title = intent.getStringExtra(EXTRA_TITLE) ?: "Downloading…"
                val progress = intent.getIntExtra(EXTRA_PROGRESS, 0)
                val indeterminate = intent.getBooleanExtra(EXTRA_INDETERMINATE, false)
                val notification = notificationHelper.buildForegroundNotification(
                    title = title,
                    progressPercent = progress,
                    indeterminate = indeterminate,
                )
                val nm = getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager
                nm.notify(NotificationHelper.FOREGROUND_NOTIFICATION_ID, notification)
            }
            ACTION_STOP -> stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_UPDATE = "com.umairdevus.pakgrab.action.DOWNLOAD_UPDATE"
        const val ACTION_STOP = "com.umairdevus.pakgrab.action.DOWNLOAD_STOP"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_PROGRESS = "extra_progress"
        const val EXTRA_INDETERMINATE = "extra_indeterminate"

        private val stateLock = Any()
        private var instanceCreated = false
        private var pendingStop = false

        /**
         * Clears a deferred stop request just before the queue requests a new
         * foreground start, so a quick pause -> resume cycle keeps the service
         * alive instead of stopping the instance that is about to be created.
         */
        fun onStartRequested() {
            synchronized(stateLock) { pendingStop = false }
        }

        /**
         * Stops the service, or defers the stop until [onCreate] has called
         * [startForeground] when the service has not been created yet. Calling
         * Context.stopService during that window makes Android report
         * ForegroundServiceDidNotStartInTimeException and kill the app.
         */
        fun stopFromQueue(context: Context) {
            val stopNow = synchronized(stateLock) {
                if (instanceCreated) {
                    true
                } else {
                    pendingStop = true
                    false
                }
            }
            if (stopNow) {
                runCatching {
                    context.stopService(Intent(context, DownloadService::class.java))
                }
            }
        }

        private fun markCreatedAndConsumePendingStop(): Boolean =
            synchronized(stateLock) {
                instanceCreated = true
                val stop = pendingStop
                pendingStop = false
                stop
            }

        private fun markDestroyed() = synchronized(stateLock) {
            instanceCreated = false
            pendingStop = false
        }
    }
}
