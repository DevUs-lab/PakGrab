package com.umairdevus.pakgrab

import com.umairdevus.pakgrab.data.model.DownloadRecord
import com.umairdevus.pakgrab.data.model.DownloadStatus

/**
 * Shared [DownloadRecord] factory for the instrumented tests.
 *
 * Ids and URLs must be unique per test so tests sharing the process-wide
 * in-memory database cannot observe each other's rows.
 */
object TestRecords {

    fun record(
        id: String,
        url: String,
        title: String = "Test video $id",
        status: DownloadStatus = DownloadStatus.QUEUED,
        filePath: String = "/downloads/$id.mp4",
        createdAt: Long = System.currentTimeMillis(),
    ): DownloadRecord = DownloadRecord(
        id = id,
        url = url,
        title = title,
        thumbnailUrl = null,
        filePath = filePath,
        format = "bestvideo+bestaudio",
        status = status,
        createdAt = createdAt,
        completedAt = null,
        errorMessage = null,
    )
}
