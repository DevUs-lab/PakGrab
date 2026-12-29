package com.umairdevus.pakgrab.data.repository

import com.umairdevus.pakgrab.data.db.DownloadRecordDao
import com.umairdevus.pakgrab.data.model.DownloadRecord
import com.umairdevus.pakgrab.data.model.DownloadStatus
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DownloadRepository @Inject constructor(
    private val dao: DownloadRecordDao
) {

    fun getAll(): Flow<List<DownloadRecord>> = dao.getAll()

    suspend fun getById(id: String): DownloadRecord? = dao.getById(id)

    suspend fun insert(record: DownloadRecord) = dao.insert(record)

    suspend fun updateStatus(id: String, status: DownloadStatus) =
        dao.updateStatus(id, status)

    suspend fun updateStatusWithError(id: String, status: DownloadStatus, errorMessage: String?) =
        dao.updateStatusWithError(id, status, errorMessage)

    suspend fun markCompleted(id: String, filePath: String, completedAt: Long) =
        dao.markCompleted(id, DownloadStatus.COMPLETED, filePath, completedAt)

    suspend fun updateProgress(
        id: String,
        progressPercent: Int,
        speedBytesPerSec: Long,
        etaSeconds: Long?
    ) = dao.updateProgress(id, progressPercent, speedBytesPerSec, etaSeconds)

    suspend fun delete(record: DownloadRecord) = dao.delete(record)

    /**
     * Search downloads by title or URL.
     * Pass the search term without wildcards; this method wraps it with '%'.
     */
    fun search(term: String): Flow<List<DownloadRecord>> =
        dao.search("%$term%")
}
