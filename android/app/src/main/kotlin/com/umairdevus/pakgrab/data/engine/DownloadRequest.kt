package com.umairdevus.pakgrab.data.engine

import java.util.UUID

/**
 * All inputs needed to start or resume a single download.
 *
 * @param url        The page URL (must pass [UrlValidator] before creation).
 * @param formatId   yt-dlp format ID (e.g. "137+140").
 * @param outputDir  Absolute path to the destination directory.
 * @param downloadId Stable UUID used as the yt-dlp process ID and log key.
 */
data class DownloadRequest(
    val url: String,
    val formatId: String,
    val outputDir: String,
    val downloadId: String = UUID.randomUUID().toString(),
)
