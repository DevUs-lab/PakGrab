package com.umairdevus.pakgrab.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.umairdevus.pakgrab.data.engine.DownloadErrorMessages
import com.umairdevus.pakgrab.data.engine.DownloadFormat
import com.umairdevus.pakgrab.data.engine.VideoFormat
import com.umairdevus.pakgrab.data.engine.VideoInfo
import com.umairdevus.pakgrab.data.engine.VideoInfoFetcher
import com.umairdevus.pakgrab.data.log.SecretRedactor
import com.umairdevus.pakgrab.data.model.DownloadRecord
import com.umairdevus.pakgrab.data.model.DownloadStatus
import com.umairdevus.pakgrab.data.settings.SettingsRepository
import com.umairdevus.pakgrab.service.DownloadQueue
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

/** UI state for [DownloadBottomSheet]. */
sealed interface SheetUiState {
    /** Video info is being fetched. */
    data object Loading : SheetUiState

    /** Video info is available and the user can configure the download. */
    data class Loaded(
        val info: VideoInfo,
        /** Video formats sorted by resolution descending (highest first). */
        val videoFormats: List<VideoFormat>,
        val selectedFormat: VideoFormat?,
        /** true = MP4 (video), false = MP3 (audio-only). */
        val isMp4: Boolean,
        val downloadFolderUri: Uri?,
    ) : SheetUiState

    /** Info fetch failed. */
    data class Error(val rawMessage: String) : SheetUiState
}

/**
 * Returns the compatibility code or user-facing message for [rawMessage].
 *
 * - 403 / blocked / geo → `"vpn_block"`.
 * - DRM / encrypted     → `"drm_protected"`.
 * - YouTube auth / HTTP 429 / HTTP 400 / precondition / cookies → distinct
 *   plain-language messages.
 * - Everything else     → the (redacted) original message.
 */
fun friendlyErrorMessage(rawMessage: String): String =
    DownloadErrorMessages.code(SecretRedactor.redact(rawMessage))

/** Full user-facing error text, resolving legacy sentinels and redacting secrets. */
fun friendlyErrorUserMessage(rawMessage: String): String =
    DownloadErrorMessages.userMessage(rawMessage)

@HiltViewModel
class DownloadBottomSheetViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val videoInfoFetcher: VideoInfoFetcher,
    private val settingsRepository: SettingsRepository,
    private val downloadQueue: DownloadQueue,
) : ViewModel() {

    private val _uiState = MutableStateFlow<SheetUiState>(SheetUiState.Loading)
    val uiState: StateFlow<SheetUiState> = _uiState.asStateFlow()

    private var currentUrl: String = ""

    // -------------------------------------------------------------------------
    // Public API
    // -------------------------------------------------------------------------

    /** Load video info for [url]. Safe to call multiple times (re-fetches). */
    fun loadVideoInfo(url: String) {
        currentUrl = url
        _uiState.value = SheetUiState.Loading
        viewModelScope.launch {
            runCatching { videoInfoFetcher.fetch(url) }
                .onSuccess { info -> handleSuccess(info) }
                .onFailure { t ->
                    _uiState.value = SheetUiState.Error(
                        SecretRedactor.redact(t.message ?: "Unknown error"),
                    )
                }
        }
    }

    /** Retry after an error. */
    fun retry() {
        if (currentUrl.isNotBlank()) loadVideoInfo(currentUrl)
    }

    /** Update the selected video format in Loaded state. */
    fun selectFormat(format: VideoFormat) {
        _uiState.update { state ->
            (state as? SheetUiState.Loaded)?.copy(selectedFormat = format) ?: state
        }
    }

    /** Toggle between MP4 (video) and MP3 (audio-only). */
    fun setMp4(isMp4: Boolean) {
        _uiState.update { state ->
            if (state !is SheetUiState.Loaded) return@update state
            val selected = if (isMp4) state.videoFormats.firstOrNull() else null
            state.copy(isMp4 = isMp4, selectedFormat = selected)
        }
    }

    /** Persist the folder chosen by the user via SAF. */
    fun setDownloadFolder(uri: Uri) {
        _uiState.update { state ->
            (state as? SheetUiState.Loaded)?.copy(downloadFolderUri = uri) ?: state
        }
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

    /**
     * Start the download.  Creates a [DownloadRecord] and enqueues it.
     * Returns `true` if the download was enqueued, `false` if the state was
     * not Loaded (should not happen in practice).
     */
    fun startDownload(): Boolean {
        val state = _uiState.value as? SheetUiState.Loaded ?: return false
        val format = if (state.isMp4) {
            val selected = state.selectedFormat ?: return false
            DownloadFormat.videoSelector(selected.formatId, selected.hasAudio)
        } else {
            DownloadFormat.MP3
        }
        val record = DownloadRecord(
            id = UUID.randomUUID().toString(),
            url = currentUrl,
            title = state.info.title,
            thumbnailUrl = state.info.thumbnailUrl,
            format = format,
            filePath = "",
            status = DownloadStatus.QUEUED,
            progressPercent = 0,
            speedBytesPerSec = 0L,
            etaSeconds = null,
            createdAt = System.currentTimeMillis(),
            completedAt = null,
            errorMessage = null,
        )
        // Use the queue's application-lifetime scope: ShareActivity finishes
        // immediately after onDismiss(), which cancels viewModelScope before a
        // coroutine launched here would finish persisting/enqueuing the record.
        downloadQueue.enqueueNew(record)
        return true
    }

    // -------------------------------------------------------------------------
    // Internal helpers
    // -------------------------------------------------------------------------

    private suspend fun handleSuccess(info: VideoInfo) {
        // Sort video formats: highest resolution first (parse height from "NxM" or "Mp").
        // If the site report has no video formats, offer a "best" fallback so
        // the Download button is not permanently disabled.
        val sorted = info.formats
            .filter { it.hasVideo }
            .sortedByDescending { resolutionHeight(it.resolution) }
            .ifEmpty {
                listOf(
                    VideoFormat(
                        formatId = "best",
                        extension = "mp4",
                        resolution = "Best available",
                        filesize = null,
                        hasAudio = true,
                        hasVideo = true,
                    )
                )
            }

        // Restore previously chosen folder from settings.
        val folderStr = settingsRepository.downloadFolder.first()
        val folderUri = folderStr.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }

        _uiState.value = SheetUiState.Loaded(
            info = info,
            videoFormats = sorted,
            selectedFormat = sorted.firstOrNull(),
            isMp4 = true,
            downloadFolderUri = folderUri,
        )
    }

    /** Parse height pixels from strings like "1920x1080", "1080p", or "1080". */
    private fun resolutionHeight(resolution: String): Int {
        if (resolution.isBlank()) return 0
        // "WxH" pattern
        val x = resolution.indexOf('x', ignoreCase = true)
        if (x >= 0) return resolution.substring(x + 1).trimEnd('p').toIntOrNull() ?: 0
        // "Hp" or plain "H"
        return resolution.trimEnd('p').toIntOrNull() ?: 0
    }
}
