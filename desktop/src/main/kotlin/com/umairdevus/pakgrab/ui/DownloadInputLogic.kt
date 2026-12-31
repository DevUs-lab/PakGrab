package com.umairdevus.pakgrab.ui

import com.umairdevus.pakgrab.engine.DirectFileDetector
import com.umairdevus.pakgrab.engine.DirectFileName
import com.umairdevus.pakgrab.model.DownloadMode
import com.umairdevus.pakgrab.util.UrlValidator

/** Result of choosing a download mode after the link input changed. */
data class ModeDecision(
    val mode: DownloadMode,
    val autoSelectedFile: Boolean,
)

/**
 * Pure input logic for the Downloads screen: auto-detecting direct file
 * links, deciding when to fetch video info, and picking the output format.
 */
object DownloadInputLogic {

    fun isValidUrl(url: String): Boolean =
        runCatching { UrlValidator.validate(url) }.isSuccess

    fun isDirectFileUrl(url: String): Boolean =
        isValidUrl(url) && DirectFileDetector.isDirectFileUrl(url.trim())

    /**
     * Direct file links switch to File mode automatically. When the link
     * changes away from a direct link, an automatic File selection reverts
     * to MP4, while a manual File selection is kept.
     */
    fun modeAfterUrlChange(
        url: String,
        currentMode: DownloadMode,
        autoSelectedFile: Boolean,
    ): ModeDecision {
        if (isDirectFileUrl(url)) {
            return ModeDecision(DownloadMode.FILE, autoSelectedFile = true)
        }
        if (autoSelectedFile) {
            return ModeDecision(DownloadMode.MP4, autoSelectedFile = false)
        }
        return ModeDecision(currentMode, autoSelectedFile = false)
    }

    /** Video info is fetched for video/audio links, never for direct files. */
    fun shouldFetchInfo(url: String, mode: DownloadMode): Boolean =
        mode != DownloadMode.FILE && isValidUrl(url)

    /** A format id is only needed for MP4 quality selection. */
    fun formatIdFor(mode: DownloadMode, selectedFormatId: String?): String? =
        if (mode == DownloadMode.MP4) selectedFormatId else null

    /** Filename shown before the server's Content-Disposition arrives. */
    fun filePreviewName(url: String): String? {
        val trimmed = url.trim()
        if (!isValidUrl(trimmed)) return null
        return DirectFileName.resolve(contentDisposition = null, url = trimmed)
    }
}
