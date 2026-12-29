package com.umairdevus.pakgrab.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.umairdevus.pakgrab.data.auth.YoutubeAuthManager
import com.umairdevus.pakgrab.data.engine.YtDlpUpdater
import com.umairdevus.pakgrab.data.settings.SettingsRepository
import com.umairdevus.pakgrab.data.settings.Theme
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** UI state for the yt-dlp update button. */
sealed interface UpdateState {
    data object Idle : UpdateState
    data object Running : UpdateState
    data class Done(val message: String) : UpdateState
}

/** UI state for the YouTube Authentication section. */
sealed interface YoutubeAuthUiState {
    data object Idle : YoutubeAuthUiState
    data object Working : YoutubeAuthUiState
    data class Result(val message: String, val isError: Boolean) : YoutubeAuthUiState
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val ytDlpUpdater: YtDlpUpdater,
    private val youtubeAuthManager: YoutubeAuthManager,
) : ViewModel() {

    val concurrentDownloads: StateFlow<Int> = settingsRepository.concurrentDownloads
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = SettingsRepository.DEFAULT_CONCURRENT_DOWNLOADS,
        )

    val downloadFolder: StateFlow<String> = settingsRepository.downloadFolder
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = "",
        )

    val theme: StateFlow<Theme> = settingsRepository.theme
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = Theme.SYSTEM,
        )

    /**
     * Same flow as [theme], but null until DataStore emits the persisted value.
     * MainActivity gates first composition on it so no frame renders with the
     * SYSTEM scheme before the stored Light/Dark choice arrives.
     */
    val themeSelection: StateFlow<Theme?> = settingsRepository.theme
        .map { it as Theme? }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null,
        )

    private val _updateState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val updateState: StateFlow<UpdateState> = _updateState.asStateFlow()

    /** True when a private YouTube cookies.txt is stored; no cookie values are exposed. */
    val youtubeAuthConfigured: StateFlow<Boolean> = youtubeAuthManager.configured

    private val _youtubeAuthUiState = MutableStateFlow<YoutubeAuthUiState>(YoutubeAuthUiState.Idle)
    val youtubeAuthUiState: StateFlow<YoutubeAuthUiState> = _youtubeAuthUiState.asStateFlow()

    fun setConcurrentDownloads(count: Int) {
        viewModelScope.launch {
            settingsRepository.setConcurrentDownloads(count)
        }
    }

    fun setDownloadFolder(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            settingsRepository.setDownloadFolder(uri.toString())
        }
    }

    fun setTheme(theme: Theme) {
        viewModelScope.launch {
            settingsRepository.setTheme(theme)
        }
    }

    fun checkForYtDlpUpdate() {
        if (_updateState.value is UpdateState.Running) return
        _updateState.value = UpdateState.Running
        viewModelScope.launch {
            val result = ytDlpUpdater.updateToStable(context)
            _updateState.value = if (result != null) {
                UpdateState.Done("yt-dlp updated successfully: $result")
            } else {
                UpdateState.Done("Update failed — current version kept")
            }
        }
    }

    fun clearUpdateState() {
        _updateState.value = UpdateState.Idle
    }

    /** Import a Netscape cookies.txt picked with the Storage Access Framework. */
    fun importYoutubeCookies(uri: Uri) {
        if (_youtubeAuthUiState.value is YoutubeAuthUiState.Working) return
        _youtubeAuthUiState.value = YoutubeAuthUiState.Working
        viewModelScope.launch {
            val result = youtubeAuthManager.importFromUri(uri)
            _youtubeAuthUiState.value = YoutubeAuthUiState.Result(result.message, !result.ok)
        }
    }

    /** Remove saved YouTube authentication and delete the private cookies file. */
    fun removeYoutubeCookies() {
        if (_youtubeAuthUiState.value is YoutubeAuthUiState.Working) return
        _youtubeAuthUiState.value = YoutubeAuthUiState.Working
        viewModelScope.launch {
            val removed = youtubeAuthManager.remove()
            _youtubeAuthUiState.value = if (removed) {
                YoutubeAuthUiState.Result("Saved YouTube authentication was removed.", false)
            } else {
                YoutubeAuthUiState.Result(
                    "Could not remove the saved cookies file. Try again.",
                    true,
                )
            }
        }
    }
}
