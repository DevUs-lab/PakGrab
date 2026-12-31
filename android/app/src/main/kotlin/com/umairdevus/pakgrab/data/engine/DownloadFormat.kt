package com.umairdevus.pakgrab.data.engine

/**
 * Format selection conventions shared by the sheet, worker and engine.
 */
object DownloadFormat {

    /** Marker stored in [com.umairdevus.pakgrab.data.model.DownloadRecord.format] for MP3. */
    const val MP3 = "mp3"

    /** Format selector for direct file links (downloaded by yt-dlp's generic extractor). */
    const val DIRECT = "best"

    fun isAudioOnly(formatId: String): Boolean = formatId == MP3

    fun isDirectFile(formatId: String): Boolean = formatId == DIRECT

    /**
     * Builds the yt-dlp `-f` selector for an MP4 choice. A video-only format is
     * paired with the best audio track so the resulting MP4 is not silent.
     */
    fun videoSelector(formatId: String, hasAudio: Boolean): String = when {
        formatId.contains("+") -> formatId
        hasAudio -> formatId
        else -> "$formatId+bestaudio/$formatId/best"
    }
}
