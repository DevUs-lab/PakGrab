package com.umairdevus.pakgrab.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

@Singleton
class SettingsRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {

    companion object {
        private val KEY_CONCURRENT_DOWNLOADS = intPreferencesKey("concurrent_downloads")
        private val KEY_DOWNLOAD_FOLDER = stringPreferencesKey("download_folder")
        private val KEY_THEME = stringPreferencesKey("theme")

        const val DEFAULT_CONCURRENT_DOWNLOADS = 2
        const val MIN_CONCURRENT_DOWNLOADS = 1
        const val MAX_CONCURRENT_DOWNLOADS = 5
    }

    /** Number of simultaneous downloads allowed (1–5, default 2). */
    val concurrentDownloads: Flow<Int> = context.dataStore.data.map { prefs ->
        prefs[KEY_CONCURRENT_DOWNLOADS]?.coerceIn(
            MIN_CONCURRENT_DOWNLOADS,
            MAX_CONCURRENT_DOWNLOADS
        ) ?: DEFAULT_CONCURRENT_DOWNLOADS
    }

    suspend fun setConcurrentDownloads(count: Int) {
        require(count in MIN_CONCURRENT_DOWNLOADS..MAX_CONCURRENT_DOWNLOADS) {
            "concurrentDownloads must be between $MIN_CONCURRENT_DOWNLOADS and $MAX_CONCURRENT_DOWNLOADS"
        }
        context.dataStore.edit { prefs ->
            prefs[KEY_CONCURRENT_DOWNLOADS] = count
        }
    }

    /** Absolute path of the folder where downloads are saved. Empty string means app default. */
    val downloadFolder: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_DOWNLOAD_FOLDER] ?: ""
    }

    suspend fun setDownloadFolder(path: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_DOWNLOAD_FOLDER] = path
        }
    }

    /** Active UI theme. Defaults to SYSTEM. */
    val theme: Flow<Theme> = context.dataStore.data.map { prefs ->
        prefs[KEY_THEME]?.let { name ->
            runCatching { Theme.valueOf(name) }.getOrDefault(Theme.SYSTEM)
        } ?: Theme.SYSTEM
    }

    suspend fun setTheme(theme: Theme) {
        context.dataStore.edit { prefs ->
            prefs[KEY_THEME] = theme.name
        }
    }
}
