package com.umairdevus.pakgrab.data.engine

/**
 * A single downloadable format returned by [VideoInfoFetcher].
 *
 * [hasAudio] and [hasVideo] are derived from the yt-dlp codec strings:
 * - vcodec == "none" (or blank) → video track absent
 * - acodec == "none" (or blank) → audio track absent
 */
data class VideoFormat(
    val formatId: String,
    val extension: String,
    val resolution: String,
    val filesize: Long?,
    val hasAudio: Boolean,
    val hasVideo: Boolean,
)
