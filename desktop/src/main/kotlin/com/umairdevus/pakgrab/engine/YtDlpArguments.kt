package com.umairdevus.pakgrab.engine

import com.umairdevus.pakgrab.model.DownloadMode

/**
 * Builds the yt-dlp argument list. Arguments are always passed as a list to
 * ProcessBuilder, never through a shell; the URL is last and already
 * validated by [com.umairdevus.pakgrab.util.UrlValidator].
 */
object YtDlpArguments {

    const val FILE_MARKER = "PAKGRAB_FILE:"

    fun buildDownloadArgs(
        url: String,
        mode: DownloadMode,
        outputDir: String,
        formatId: String? = null,
        ffmpegPath: String? = null,
        concurrentFragments: Int = 4,
        retries: Int = 10,
        socketTimeoutSeconds: Int = 15,
    ): List<String> {
        require(outputDir.isNotBlank()) { "Output folder is empty" }
        val fragments = concurrentFragments.coerceIn(1, 16)
        val args = mutableListOf(
            "--newline",
            "--no-color",
            "--progress",
            "--continue",
            "--concurrent-fragments", fragments.toString(),
            "--retries", retries.coerceAtLeast(0).toString(),
            "--fragment-retries", retries.coerceAtLeast(0).toString(),
            "--socket-timeout", socketTimeoutSeconds.coerceAtLeast(1).toString(),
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
        }
        args += url
        return args
    }

    fun buildInfoArgs(url: String, socketTimeoutSeconds: Int = 15): List<String> = listOf(
        "--dump-single-json",
        "--skip-download",
        "--no-warnings",
        "--socket-timeout", socketTimeoutSeconds.coerceAtLeast(1).toString(),
        url,
    )
}
