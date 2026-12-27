package com.umairdevus.pakgrab.di

import android.content.Context
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import java.util.concurrent.Executor
import javax.inject.Singleton

/**
 * Replaces [WorkerModule] in the instrumented tests.
 *
 * WorkManager is initialized with the test implementation and a no-op
 * executor: unique work for a download can be enqueued, observed and
 * cancelled, but worker bodies never execute.  That is how the download
 * engine is mocked at the queue boundary — [com.umairdevus.pakgrab.worker.DownloadWorker]
 * (and therefore yt-dlp) is never started on the test device.
 */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [WorkerModule::class])
object TestWorkManagerModule {

    @Provides
    @Singleton
    fun provideWorkManager(
        @ApplicationContext context: Context
    ): WorkManager {
        if (!WorkManager.isInitialized()) {
            val config = Configuration.Builder()
                .setExecutor(Executor { /* never run workers in tests */ })
                .build()
            WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
        }
        return WorkManager.getInstance(context)
    }
}
