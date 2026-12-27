package com.umairdevus.pakgrab.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.umairdevus.pakgrab.data.model.DownloadRecord
import com.umairdevus.pakgrab.data.model.DownloadStatus
import com.umairdevus.pakgrab.data.repository.DownloadRepository
import com.umairdevus.pakgrab.service.DownloadQueue
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * ViewModel for the Downloads tab.
 *
 * Exposes [downloads] — a filtered + ordered list that contains only records
 * with active or queued status (QUEUED, DOWNLOADING, PAUSED, FAILED, CANCELLED).
 * COMPLETED records are shown in the History tab only.
 */
@HiltViewModel
class DownloadListViewModel @Inject constructor(
    private val repository: DownloadRepository,
    private val queue: DownloadQueue,
) : ViewModel() {

    /** Active and queued downloads, sorted newest first. */
    val downloads: StateFlow<List<DownloadRecord>> = repository
        .getAll()
        .map { all ->
            all.filter { it.status != DownloadStatus.COMPLETED }
                .sortedByDescending { it.createdAt }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    fun pause(downloadId: String) {
        queue.pause(downloadId)
    }

    fun resume(record: DownloadRecord) {
        queue.resume(record)
    }

    fun cancel(downloadId: String) {
        queue.cancel(downloadId)
    }

    fun retry(record: DownloadRecord) {
        viewModelScope.launch {
            repository.updateStatus(record.id, DownloadStatus.QUEUED)
            queue.enqueue(record.copy(status = DownloadStatus.QUEUED))
        }
    }
}
