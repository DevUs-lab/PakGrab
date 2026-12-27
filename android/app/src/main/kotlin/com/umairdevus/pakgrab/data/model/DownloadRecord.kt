package com.umairdevus.pakgrab.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "download_records")
data class DownloadRecord(
    @PrimaryKey val id: String,
    val url: String,
    val title: String,
    val thumbnailUrl: String?,
    val filePath: String,
    val format: String,
    val status: DownloadStatus,
    val createdAt: Long,
    val completedAt: Long?,
    val errorMessage: String?,
    val progressPercent: Int = 0,
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long? = null
)
