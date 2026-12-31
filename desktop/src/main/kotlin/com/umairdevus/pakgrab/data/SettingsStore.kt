package com.umairdevus.pakgrab.data

import com.umairdevus.pakgrab.model.AppSettings
import com.umairdevus.pakgrab.util.FileUtil
import com.umairdevus.pakgrab.util.JsonCodec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/** Persistent user settings backed by a JSON file. */
class SettingsStore(
    private val file: File,
    defaults: AppSettings = AppSettings(),
) {
    private val lock = Any()
    private val defaults = defaults
    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    val current: AppSettings get() = _settings.value

    fun update(transform: (AppSettings) -> AppSettings): AppSettings {
        synchronized(lock) {
            val updated = transform(_settings.value).let {
                it.copy(
                    concurrentDownloads = it.concurrentDownloads.coerceIn(1, 5),
                    fragmentConnections = it.fragmentConnections.coerceIn(1, 32),
                    speedLimitKbps = it.speedLimitKbps.coerceIn(0, AppSettings.MAX_SPEED_LIMIT_KBPS),
                )
            }
            _settings.value = updated
            runCatching {
                FileUtil.atomicWriteText(file, JsonCodec.encodeSettings(updated))
            }
            return updated
        }
    }

    private fun load(): AppSettings = runCatching {
        if (file.exists()) {
            JsonCodec.decodeSettings(file.readText(Charsets.UTF_8), defaults)
        } else {
            defaults
        }
    }.getOrDefault(defaults)
}
