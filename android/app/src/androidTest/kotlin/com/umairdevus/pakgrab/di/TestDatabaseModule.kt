package com.umairdevus.pakgrab.di

import android.content.Context
import androidx.room.Room
import com.umairdevus.pakgrab.data.db.DownloadDatabase
import com.umairdevus.pakgrab.data.db.DownloadRecordDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import javax.inject.Singleton

/**
 * Replaces [DatabaseModule] in the instrumented tests with a Room
 * in-memory database, so DB tests never touch persisted user data.
 */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [DatabaseModule::class])
object TestDatabaseModule {

    @Provides
    @Singleton
    fun provideDownloadDatabase(
        @ApplicationContext context: Context
    ): DownloadDatabase = Room.inMemoryDatabaseBuilder(
        context,
        DownloadDatabase::class.java
    )
        .allowMainThreadQueries()
        .build()

    @Provides
    @Singleton
    fun provideDownloadRecordDao(db: DownloadDatabase): DownloadRecordDao =
        db.downloadRecordDao()
}
