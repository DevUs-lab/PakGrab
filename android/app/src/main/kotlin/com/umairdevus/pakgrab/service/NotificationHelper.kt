package com.umairdevus.pakgrab.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.umairdevus.pakgrab.MainActivity
import com.umairdevus.pakgrab.R
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Creates and manages the three notification channels required by PakGrab:
 * - [CHANNEL_DOWNLOADS] – ongoing, used while a download is active.
 * - [CHANNEL_COMPLETED] – one-shot, fired when a download finishes.
 * - [CHANNEL_ERRORS]    – one-shot, fired on failure.
 *
 * All channels are registered inside [createChannels], which is called
 * once from [DownloadService.onCreate].
 */
@Singleton
class NotificationHelper @Inject constructor(
    @ApplicationContext private val context: Context
) {

    companion object {
        const val CHANNEL_DOWNLOADS = "downloads_ongoing"
        const val CHANNEL_COMPLETED = "downloads_completed"
        const val CHANNEL_ERRORS = "downloads_errors"

        private const val NOTIFICATION_ID_BASE = 1_000
        const val FOREGROUND_NOTIFICATION_ID = 999

        fun notificationIdFor(downloadId: String): Int =
            NOTIFICATION_ID_BASE + downloadId.hashCode().and(0x7FFFFFFF) % 10_000
    }

    private val manager: NotificationManager by lazy {
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    }

    fun createChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channels = listOf(
            NotificationChannel(
                CHANNEL_DOWNLOADS,
                "Downloads",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shown while downloads are active"
                setShowBadge(false)
            },
            NotificationChannel(
                CHANNEL_COMPLETED,
                "Completed",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Shown when a download finishes"
            },
            NotificationChannel(
                CHANNEL_ERRORS,
                "Errors",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Shown when a download fails"
            },
        )
        channels.forEach { manager.createNotificationChannel(it) }
    }

    private fun launchIntent(): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Builds the persistent foreground-service notification shown while any download is active. */
    fun buildForegroundNotification(
        title: String,
        progressPercent: Int,
        indeterminate: Boolean = false,
    ): Notification = NotificationCompat.Builder(context, CHANNEL_DOWNLOADS)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(title)
        .setContentText("$progressPercent%")
        .setProgress(100, progressPercent, indeterminate)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setContentIntent(launchIntent())
        .build()

    /** Posts a one-shot "completed" notification. */
    fun notifyCompleted(downloadId: String, title: String) {
        val n = NotificationCompat.Builder(context, CHANNEL_COMPLETED)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Download complete")
            .setContentText(title)
            .setAutoCancel(true)
            .setContentIntent(launchIntent())
            .build()
        manager.notify(notificationIdFor(downloadId), n)
    }

    /** Posts a one-shot "error" notification. */
    fun notifyError(downloadId: String, title: String, reason: String) {
        val n = NotificationCompat.Builder(context, CHANNEL_ERRORS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Download failed: $title")
            .setContentText(reason)
            .setAutoCancel(true)
            .setContentIntent(launchIntent())
            .build()
        manager.notify(notificationIdFor(downloadId), n)
    }

    fun cancel(downloadId: String) {
        manager.cancel(notificationIdFor(downloadId))
    }
}
