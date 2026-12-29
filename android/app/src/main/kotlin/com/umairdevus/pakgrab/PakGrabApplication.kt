package com.umairdevus.pakgrab

import android.app.Application
import android.util.Log
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class PakGrabApplication : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        // youtubedl-android requires an explicit one-time init before any
        // YoutubeDL/FFmpeg call; otherwise getInstance() throws
        // "instance not initialized". FFmpeg is needed for MP3 extraction and
        // merging video+audio streams.
        try {
            YoutubeDL.getInstance().init(this)
            FFmpeg.getInstance().init(this)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize download engine", e)
        }
    }

    private companion object {
        const val TAG = "PakGrabApplication"
    }
}
