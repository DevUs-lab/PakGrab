package com.umairdevus.pakgrab.data.engine

import com.yausername.youtubedl_android.YoutubeDLRequest

/**
 * Pure builder for yt-dlp requests. Kept separate from [DownloadEngine] so
 * option values (retry limits, cookies scoping) can be unit-tested on the JVM.
 */
object DownloadRequestBuilder {

    const val CONCURRENT_FRAGMENTS = 4
    const val HTTP_CHUNK_SIZE = "10M"
    const val SOCKET_TIMEOUT_SECS = 30
    const val RETRIES = 3
    const val FRAGMENT_RETRIES = 3
    const val EXTRACTOR_RETRIES = 0
    const val RETRY_SLEEP_SECS = 5

    /** Build the request used for a download or resume. */
    fun buildDownload(
        url: String,
        formatId: String,
        outputPath: String,
        resume: Boolean,
        authArgs: List<String> = emptyList(),
    ): YoutubeDLRequest = YoutubeDLRequest(url).apply {
        when {
            DownloadFormat.isAudioOnly(formatId) -> {
                addOption("-f", "bestaudio/best")
                addOption("--extract-audio")
                addOption("--audio-format", "mp3")
                addOption("--audio-quality", "0")
            }
            DownloadFormat.isDirectFile(formatId) -> {
                // Direct file links: no merge step, the generic extractor
                // already writes the server's file (zip, pdf, ...).
                addOption("-f", DownloadFormat.DIRECT)
            }
            else -> {
                addOption("-f", formatId)
                addOption("--merge-output-format", "mp4")
            }
        }
        addOption("-o", outputPath)
        addOption("--concurrent-fragments", CONCURRENT_FRAGMENTS)
        addOption("--http-chunk-size", HTTP_CHUNK_SIZE)
        addOption("--socket-timeout", SOCKET_TIMEOUT_SECS)
        addOption("--retries", RETRIES)
        addOption("--fragment-retries", FRAGMENT_RETRIES)
        addOption("--extractor-retries", EXTRACTOR_RETRIES)
        addOption("--retry-sleep", RETRY_SLEEP_SECS)
        addOption("--no-part") // write directly; easier to resume
        applyAuthArgs(authArgs)
        if (resume) {
            addOption("--continue")
        }
    }

    /** Build the metadata request used by [VideoInfoFetcher] (getInfo adds --dump-json). */
    fun buildInfo(
        url: String,
        authArgs: List<String> = emptyList(),
    ): YoutubeDLRequest = YoutubeDLRequest(url).apply {
        addOption("--skip-download")
        addOption("--socket-timeout", SOCKET_TIMEOUT_SECS)
        addOption("--retries", RETRIES)
        addOption("--extractor-retries", EXTRACTOR_RETRIES)
        applyAuthArgs(authArgs)
    }

    private fun YoutubeDLRequest.applyAuthArgs(args: List<String>) {
        var index = 0
        while (index < args.size) {
            val option = args[index]
            val value = args.getOrNull(index + 1)
            if (value != null && !value.startsWith("--")) {
                addOption(option, value)
                index += 2
            } else {
                addOption(option)
                index += 1
            }
        }
    }
}
