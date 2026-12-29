package com.umairdevus.pakgrab.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.umairdevus.pakgrab.data.model.DownloadRecord
import com.umairdevus.pakgrab.data.model.DownloadStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadRecordDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(record: DownloadRecord)

    @Query("UPDATE download_records SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: String, status: DownloadStatus)

    @Query("UPDATE download_records SET status = :status, errorMessage = :errorMessage WHERE id = :id")
    suspend fun updateStatusWithError(id: String, status: DownloadStatus, errorMessage: String?)

    @Query(
        "UPDATE download_records " +
        "SET status = :status, filePath = :filePath, completedAt = :completedAt, " +
        "    progressPercent = 100, speedBytesPerSec = 0, etaSeconds = NULL, errorMessage = NULL " +
        "WHERE id = :id"
    )
    suspend fun markCompleted(id: String, status: DownloadStatus, filePath: String, completedAt: Long)

    @Query(
        "UPDATE download_records " +
        "SET progressPercent = :progressPercent, " +
        "    speedBytesPerSec = :speedBytesPerSec, " +
        "    etaSeconds = :etaSeconds " +
        "WHERE id = :id"
    )
    suspend fun updateProgress(
        id: String,
        progressPercent: Int,
        speedBytesPerSec: Long,
        etaSeconds: Long?
    )

    @Query("SELECT * FROM download_records ORDER BY createdAt DESC")
    fun getAll(): Flow<List<DownloadRecord>>

    @Query("SELECT * FROM download_records WHERE id = :id")
    suspend fun getById(id: String): DownloadRecord?

    @Delete
    suspend fun delete(record: DownloadRecord)

    /**
     * Full-text search over title and URL using LIKE with a bound parameter.
     * The caller must wrap [query] with '%' wildcards if needed.
     */
    @Query("SELECT * FROM download_records WHERE title LIKE :query OR url LIKE :query ORDER BY createdAt DESC")
    fun search(query: String): Flow<List<DownloadRecord>>
}
