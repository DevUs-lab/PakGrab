package com.umairdevus.pakgrab.model

enum class DownloadMode { MP4, MP3 }

enum class DownloadStatus {
    QUEUED,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED,
}

enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class DownloadRecord(
    val id: String,
    val url: String,
    val title: String = "",
    val thumbnailUrl: String? = null,
    val mode: DownloadMode = DownloadMode.MP4,
    val formatId: String? = null,
    val filePath: String = "",
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val progressPercent: Double = 0.0,
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null,
    val errorMessage: String? = null,
)

data class AppSettings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val downloadFolder: String = "",
    val concurrentDownloads: Int = 2,
    val clipboardDetection: Boolean = true,
    val autoUpdateYtDlp: Boolean = true,
    val notificationsEnabled: Boolean = true,
    val ytDlpPath: String = "",
)

data class VideoFormat(
    val formatId: String,
    val extension: String,
    val resolution: String,
    val fps: Double? = null,
    val filesize: Long? = null,
    val hasVideo: Boolean = true,
    val hasAudio: Boolean = true,
)

data class VideoInfo(
    val title: String,
    val thumbnailUrl: String? = null,
    val durationSeconds: Long? = null,
    val formats: List<VideoFormat> = emptyList(),
    val entriesCount: Int = 1,
)
