package com.umairdevus.pakgrab.data.engine

import android.content.Context
import android.util.Log
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages yt-dlp auto-update.
 *
 * On success the new binary is in place and [YoutubeDL.UpdateStatus] is returned.
 * On any failure the error is logged and `null` is returned — the existing
 * working binary is left unchanged.
 */
@Singleton
class YtDlpUpdater @Inject constructor() {

    companion object {
        private const val TAG = "YtDlpUpdater"
    }

    /**
     * Attempt to update yt-dlp to the latest stable release.
     *
     * @param context Application context (used by the library to locate the binary).
     * @return [YoutubeDL.UpdateStatus] on success, `null` on failure.
     */
    suspend fun updateToStable(context: Context): YoutubeDL.UpdateStatus? =
        withContext(Dispatchers.IO) {
            try {
                YoutubeDL.getInstance().updateYoutubeDL(
                    context,
                    YoutubeDL.UpdateChannel.STABLE,
                )
            } catch (e: Exception) {
                // Log the error and keep the current working version.
                Log.e(TAG, "yt-dlp update failed — keeping current version", e)
                null
            }
        }
}
