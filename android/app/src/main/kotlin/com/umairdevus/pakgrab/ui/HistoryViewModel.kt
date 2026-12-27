package com.umairdevus.pakgrab.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.umairdevus.pakgrab.data.model.DownloadRecord
import com.umairdevus.pakgrab.data.model.DownloadStatus
import com.umairdevus.pakgrab.data.repository.DownloadRepository
import com.umairdevus.pakgrab.service.DownloadQueue
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

/**
 * ViewModel for the History tab.
 *
 * - Exposes completed/failed records via [history].
 * - [searchQuery] is debounced by 300 ms before hitting the database.
 */
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val repository: DownloadRepository,
    private val queue: DownloadQueue,
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    /** History records filtered by search query, newest first. */
    val history: StateFlow<List<DownloadRecord>> = _searchQuery
        .debounce(300)
        .flatMapLatest { query ->
            if (query.isBlank()) {
                repository.getAll()
            } else {
                repository.search(query)
            }
        }
        .map { all ->
            all.filter {
                it.status == DownloadStatus.COMPLETED ||
                        it.status == DownloadStatus.FAILED ||
                        it.status == DownloadStatus.CANCELLED
            }.sortedByDescending { it.createdAt }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun delete(record: DownloadRecord) {
        viewModelScope.launch {
            repository.delete(record)
        }
    }

    /** Re-queue a completed/failed record as a new download. */
    fun reDownload(record: DownloadRecord) {
        viewModelScope.launch {
            val newRecord = record.copy(
                id = UUID.randomUUID().toString(),
                status = DownloadStatus.QUEUED,
                progressPercent = 0,
                speedBytesPerSec = 0L,
                etaSeconds = null,
                createdAt = System.currentTimeMillis(),
                completedAt = null,
                errorMessage = null,
            )
            repository.insert(newRecord)
            queue.enqueue(newRecord)
        }
    }
}
