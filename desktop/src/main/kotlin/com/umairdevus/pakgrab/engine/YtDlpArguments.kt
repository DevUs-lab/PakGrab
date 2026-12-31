package com.umairdevus.pakgrab.engine

import com.umairdevus.pakgrab.model.AppSettings
import com.umairdevus.pakgrab.model.DownloadMode

/**
 * Builds the yt-dlp argument list. Arguments are always passed as a list to
 * ProcessBuilder, never through a shell; the URL is last and already
 * validated by [com.umairdevus.pakgrab.util.UrlValidator].
 */
object YtDlpArguments {

    const val FILE_MARKER = "PAKGRAB_FILE:"
    const val HTTP_CHUNK_SIZE = "10M"
    const val RETRY_SLEEP_SECONDS = 5

    fun buildDownloadArgs(
        url: String,
        mode: DownloadMode,
        outputDir: String,
        formatId: String? = null,
        ffmpegPath: String? = null,
        concurrentFragments: Int = 16,
        httpChunkSize: String = HTTP_CHUNK_SIZE,
        speedLimitKbps: Int = 0,
        retries: Int = 3,
        extractorRetries: Int = 0,
        socketTimeoutSeconds: Int = 15,
        authArgs: List<String> = emptyList(),
    ): List<String> {
        require(mode != DownloadMode.FILE) { "Direct file downloads do not use yt-dlp." }
        require(outputDir.isNotBlank()) { "Output folder is empty" }
        val fragments = concurrentFragments.coerceIn(1, 32)
        val args = mutableListOf(
            "--newline",
            "--no-color",
            "--progress",
            "--continue",
            // Split single-file HTTP formats into chunks downloaded over
            // several connections. This bypasses per-connection throttling
            // (large speed-up on YouTube and similar sites).
            "--concurrent-fragments", fragments.toString(),
            "--http-chunk-size", httpChunkSize,
            "--retries", retries.coerceAtLeast(0).toString(),
            "--fragment-retries", retries.coerceAtLeast(0).toString(),
            "--extractor-retries", extractorRetries.coerceAtLeast(0).toString(),
            "--retry-sleep", RETRY_SLEEP_SECONDS.toString(),
            "--socket-timeout", socketTimeoutSeconds.coerceAtLeast(1).toString(),
        )
        if (speedLimitKbps > 0) {
            val clamped = speedLimitKbps.coerceAtMost(AppSettings.MAX_SPEED_LIMIT_KBPS)
            args += listOf("--limit-rate", "${clamped}K")
        }
        if (authArgs.isNotEmpty()) {
            args += authArgs
        }
        args += listOf(
            "--paths", outputDir,
            "--output", "%(title).200B [%(id)s].%(ext)s",
            "--print", "after_move:${FILE_MARKER}%(filepath)s",
        )
        if (!ffmpegPath.isNullOrBlank()) {
            args += listOf("--ffmpeg-location", ffmpegPath)
        }
        when (mode) {
            DownloadMode.MP3 -> {
                args += listOf("-x", "--audio-format", "mp3", "--audio-quality", "0")
                args += listOf("-f", formatId?.takeIf { it.isNotBlank() } ?: "ba/b")
            }
            DownloadMode.MP4 -> {
                args += listOf("-f", formatId?.takeIf { it.isNotBlank() } ?: "bv*+ba/b")
                args += listOf("--merge-output-format", "mp4")
            }
            DownloadMode.FILE -> throw IllegalArgumentException("Direct file downloads do not use yt-dlp.")
        }
        args += url
        return args
    }

    fun buildInfoArgs(
        url: String,
        socketTimeoutSeconds: Int = 15,
        authArgs: List<String> = emptyList(),
    ): List<String> {
        val args = mutableListOf(
            "--dump-single-json",
            "--skip-download",
            "--no-warnings",
            "--extractor-retries", "0",
            "--socket-timeout", socketTimeoutSeconds.coerceAtLeast(1).toString(),
        )
        if (authArgs.isNotEmpty()) {
            args += authArgs
        }
        args += url
        return args
    }
}
