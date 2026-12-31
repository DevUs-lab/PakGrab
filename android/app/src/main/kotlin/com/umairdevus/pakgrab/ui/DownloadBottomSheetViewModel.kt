package com.umairdevus.pakgrab.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.umairdevus.pakgrab.data.engine.DirectFileDetector
import com.umairdevus.pakgrab.data.engine.DownloadErrorMessages
import com.umairdevus.pakgrab.data.engine.DownloadFormat
import com.umairdevus.pakgrab.data.engine.FilenameSanitizer
import com.umairdevus.pakgrab.data.engine.VideoInfo
import com.umairdevus.pakgrab.data.engine.VideoInfoFetcher
import com.umairdevus.pakgrab.data.engine.VideoQuality
import com.umairdevus.pakgrab.data.engine.VideoQualityOption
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
        /** Available quality choices: Best available plus available standard buckets. */
        val qualityOptions: List<VideoQualityOption>,
        val selectedQuality: VideoQualityOption,
        /** true = MP4 (video), false = MP3 (audio-only). */
        val isMp4: Boolean,
        val downloadFolderUri: Uri?,
    ) : SheetUiState

    /** Direct file link: no metadata fetch, no quality/format choices. */
    data class DirectFile(
        val title: String,
        val downloadFolderUri: Uri?,
    ) : SheetUiState

    /** Info fetch failed. */
    data class Error(val rawMessage: String) : SheetUiState
}

/**
 * Pure decision for how the sheet handles a URL. Direct file links skip the
 * yt-dlp metadata fetch; everything else is treated as a video page.
 */
sealed interface SheetEntry {
    data class DirectFile(val title: String) : SheetEntry
    data object VideoPage : SheetEntry

    companion object {
        fun decide(url: String): SheetEntry {
            if (!DirectFileDetector.isDirectFileUrl(url)) return VideoPage
            val fileName = DirectFileDetector.fileNameFromUrl(url) ?: "download"
            return DirectFile(title = FilenameSanitizer.sanitize(fileName).take(120))
        }

        /** Queue record for a direct file link (generic yt-dlp selector). */
        fun directFileRecord(
            url: String,
            title: String,
            id: String = UUID.randomUUID().toString(),
            now: Long = System.currentTimeMillis(),
        ): DownloadRecord = DownloadRecord(
            id = id,
            url = url,
            title = title,
            thumbnailUrl = null,
            format = DownloadFormat.DIRECT,
            filePath = "",
            status = DownloadStatus.QUEUED,
            progressPercent = 0,
            speedBytesPerSec = 0L,
            etaSeconds = null,
            createdAt = now,
            completedAt = null,
            errorMessage = null,
        )
    }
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
fun friendlyErrorUserMessage(rawMessage: String, vpnActive: Boolean? = null): String =
    DownloadErrorMessages.userMessage(rawMessage, vpnActive)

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

    /** Load info for [url]. Direct file links skip the metadata fetch. */
    fun loadVideoInfo(url: String) {
        currentUrl = url
        _uiState.value = SheetUiState.Loading
        when (val entry = SheetEntry.decide(url)) {
            is SheetEntry.DirectFile -> {
                viewModelScope.launch {
                    _uiState.value = SheetUiState.DirectFile(
                        title = entry.title,
                        downloadFolderUri = storedFolderUri(),
                    )
                }
            }
            SheetEntry.VideoPage -> {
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
        }
    }

    /** Retry after an error. */
    fun retry() {
        if (currentUrl.isNotBlank()) loadVideoInfo(currentUrl)
    }

    /** Update the selected quality in Loaded state (must be one of the available options). */
    fun selectQuality(option: VideoQualityOption) {
        _uiState.update { state ->
            if (state !is SheetUiState.Loaded) return@update state
            if (state.qualityOptions.none { it.label == option.label && it.selector == option.selector }) {
                return@update state
            }
            state.copy(selectedQuality = option)
        }
    }

    /** Toggle between MP4 (video) and MP3 (audio-only). Keeps the chosen quality. */
    fun setMp4(isMp4: Boolean) {
        _uiState.update { state ->
            (state as? SheetUiState.Loaded)?.copy(isMp4 = isMp4) ?: state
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
     * Start a best-quality video download when video info could not be loaded.
     * Mirrors the desktop fallback so a metadata error (for example a YouTube
     * bot check) does not block trying the download itself.
     */
    fun startDownloadWithFallback(): Boolean {
        if (currentUrl.isBlank()) return false
        val record = DownloadRecord(
            id = UUID.randomUUID().toString(),
            url = currentUrl,
            title = "Video",
            thumbnailUrl = null,
            format = VideoQuality.BEST_SELECTOR,
            filePath = "",
            status = DownloadStatus.QUEUED,
            progressPercent = 0,
            speedBytesPerSec = 0L,
            etaSeconds = null,
            createdAt = System.currentTimeMillis(),
            completedAt = null,
            errorMessage = null,
        )
        downloadQueue.enqueueNew(record)
        return true
    }

    /**
     * Start a direct file download. Creates a [DownloadRecord] with the
     * direct-file marker and enqueues it.
     */
    fun startDirectFileDownload(): Boolean {
        val state = _uiState.value as? SheetUiState.DirectFile ?: return false
        if (currentUrl.isBlank()) return false
        downloadQueue.enqueueNew(SheetEntry.directFileRecord(currentUrl, state.title))
        return true
    }

    /**
     * Start the download.  Creates a [DownloadRecord] and enqueues it.
     * Returns `true` if the download was enqueued, `false` if the state was
     * not Loaded (should not happen in practice).
     */
    fun startDownload(): Boolean {
        val state = _uiState.value as? SheetUiState.Loaded ?: return false
        val format = if (state.isMp4) {
            val selected = state.selectedQuality
            // Only select a quality that is still actually available.
            if (selected.bucketHeight != null &&
                VideoQuality.selectorForBucket(selected.bucketHeight, state.info.formats) == null
            ) {
                return false
            }
            selected.selector.ifBlank { VideoQuality.BEST_SELECTOR }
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
        // Offer "Best available" plus only the standard quality buckets the
        // site actually returned. If the report has no video formats, the
        // fallback keeps the Download button usable with yt-dlp's best selector.
        val options = VideoQuality.options(info.formats)

        _uiState.value = SheetUiState.Loaded(
            info = info,
            qualityOptions = options,
            selectedQuality = options.first(),
            isMp4 = true,
            downloadFolderUri = storedFolderUri(),
        )
    }

    private suspend fun storedFolderUri(): Uri? {
        val folderStr = settingsRepository.downloadFolder.first()
        return folderStr.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
    }
}
