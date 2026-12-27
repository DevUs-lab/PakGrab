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
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDownloadDatabase(
        @ApplicationContext context: Context
    ): DownloadDatabase = Room.databaseBuilder(
        context,
        DownloadDatabase::class.java,
        "pakgrab_downloads.db"
    ).build()

    @Provides
    @Singleton
    fun provideDownloadRecordDao(db: DownloadDatabase): DownloadRecordDao =
        db.downloadRecordDao()
}
