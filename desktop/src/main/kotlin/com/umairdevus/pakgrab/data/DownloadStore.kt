package com.umairdevus.pakgrab.data

import com.umairdevus.pakgrab.model.DownloadRecord
import com.umairdevus.pakgrab.util.FileUtil
import com.umairdevus.pakgrab.util.JsonCodec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * Persistent list of downloads (queue + history) backed by a JSON file.
 * All reads/writes are small and synchronized, so UI and worker callbacks can
 * share one instance safely.
 */
class DownloadStore(private val file: File) {

    private val lock = Any()
    private val _records: MutableStateFlow<List<DownloadRecord>>
    val records: StateFlow<List<DownloadRecord>>

    init {
        val loaded = runCatching {
            if (file.exists()) JsonCodec.decodeRecords(file.readText(Charsets.UTF_8)) else emptyList()
        }.getOrDefault(emptyList())
        _records = MutableStateFlow(loaded)
        records = _records.asStateFlow()
    }

    fun get(id: String): DownloadRecord? = _records.value.firstOrNull { it.id == id }

    fun upsert(record: DownloadRecord) {
        synchronized(lock) {
            val current = _records.value
            val index = current.indexOfFirst { it.id == record.id }
            val updated = if (index >= 0) {
                current.toMutableList().also { it[index] = record }
            } else {
                current + record
            }
            save(updated)
        }
    }

    fun update(id: String, transform: (DownloadRecord) -> DownloadRecord): DownloadRecord? {
        synchronized(lock) {
            val current = _records.value
            val index = current.indexOfFirst { it.id == id }
            if (index < 0) return null
            val updated = transform(current[index])
            val list = current.toMutableList().also { it[index] = updated }
            save(list)
            return updated
        }
    }

    fun remove(id: String) {
        synchronized(lock) {
            val updated = _records.value.filterNot { it.id == id }
            if (updated.size != _records.value.size) save(updated)
        }
    }

    /** Case-insensitive search across title and URL. */
    fun search(query: String): List<DownloadRecord> {
        val needle = query.trim().lowercase()
        val all = _records.value
        val filtered = if (needle.isEmpty()) all else all.filter {
            it.title.lowercase().contains(needle) || it.url.lowercase().contains(needle)
        }
        return filtered.sortedByDescending { it.createdAt }
    }

    private fun save(updated: List<DownloadRecord>) {
        _records.value = updated
        runCatching {
            FileUtil.atomicWriteText(file, JsonCodec.encodeRecords(updated))
        }
    }
}
