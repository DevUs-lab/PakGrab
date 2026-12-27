package com.umairdevus.pakgrab.data.db

import androidx.room.TypeConverter
import com.umairdevus.pakgrab.data.model.DownloadStatus

class Converters {
    @TypeConverter
    fun fromDownloadStatus(status: DownloadStatus): String = status.name

    @TypeConverter
    fun toDownloadStatus(value: String): DownloadStatus = DownloadStatus.valueOf(value)
}
