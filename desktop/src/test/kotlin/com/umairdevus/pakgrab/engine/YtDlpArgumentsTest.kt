package com.umairdevus.pakgrab.engine

import com.umairdevus.pakgrab.model.DownloadMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YtDlpArgumentsTest {

    @Test
    fun buildsMp4ArgsWithResumeAndConcurrentFragments() {
        val url = "https://example.com/watch?v=abc&token=SECRET"
        val args = YtDlpArguments.buildDownloadArgs(
            url = url,
            mode = DownloadMode.MP4,
            outputDir = "/videos",
            formatId = "137+140",
            ffmpegPath = "/tools/ffmpeg",
            concurrentFragments = 8,
        )
        assertTrue(args.contains("--continue"))
        assertTrue(args.contains("--progress"))
        assertTrue(args.contains("--newline"))
        assertEquals("8", args[args.indexOf("--concurrent-fragments") + 1])
        assertEquals(YtDlpArguments.HTTP_CHUNK_SIZE, args[args.indexOf("--http-chunk-size") + 1])
        assertEquals("0", args[args.indexOf("--extractor-retries") + 1])
        assertEquals("3", args[args.indexOf("--retries") + 1])
        assertEquals("5", args[args.indexOf("--retry-sleep") + 1])
        assertEquals("/videos", args[args.indexOf("--paths") + 1])
        assertEquals("/tools/ffmpeg", args[args.indexOf("--ffmpeg-location") + 1])
        assertEquals("137+140", args[args.indexOf("-f") + 1])
        assertEquals("mp4", args[args.indexOf("--merge-output-format") + 1])
        assertEquals("after_move:${YtDlpArguments.FILE_MARKER}%(filepath)s", args[args.indexOf("--print") + 1])
        assertEquals(url, args.last())
        assertFalse(args.any { it.contains("shell") })
    }

    @Test
    fun buildsMp3ArgsWithAudioExtraction() {
        val args = YtDlpArguments.buildDownloadArgs(
            url = "https://example.com/v",
            mode = DownloadMode.MP3,
            outputDir = "/videos",
        )
        assertTrue(args.contains("-x"))
        assertEquals("mp3", args[args.indexOf("--audio-format") + 1])
        assertEquals("ba/b", args[args.indexOf("-f") + 1])
        assertFalse(args.contains("--merge-output-format"))
        assertEquals("16", args[args.indexOf("--concurrent-fragments") + 1])
        assertEquals("10M", args[args.indexOf("--http-chunk-size") + 1])
    }

    @Test
    fun clampsConcurrentFragmentsAndRejectsBlankOutputDir() {
        val args = YtDlpArguments.buildDownloadArgs(
            url = "https://example.com/v",
            mode = DownloadMode.MP4,
            outputDir = "/out",
            concurrentFragments = 999,
            httpChunkSize = "4M",
        )
        assertEquals("32", args[args.indexOf("--concurrent-fragments") + 1])
        assertEquals("4M", args[args.indexOf("--http-chunk-size") + 1])
        assertTrue(runCatching {
            YtDlpArguments.buildDownloadArgs("https://example.com/v", DownloadMode.MP4, "  ")
        }.isFailure)
    }

    @Test
    fun addsLimitRateOnlyWhenSpeedLimitIsSet() {
        val unlimited = YtDlpArguments.buildDownloadArgs(
            url = "https://example.com/v",
            mode = DownloadMode.MP4,
            outputDir = "/out",
        )
        assertFalse(unlimited.contains("--limit-rate"))

        val limited = YtDlpArguments.buildDownloadArgs(
            url = "https://example.com/v",
            mode = DownloadMode.MP4,
            outputDir = "/out",
            speedLimitKbps = 500,
        )
        assertEquals("500K", limited[limited.indexOf("--limit-rate") + 1])
        assertEquals("https://example.com/v", limited.last())

        val clamped = YtDlpArguments.buildDownloadArgs(
            url = "https://example.com/v",
            mode = DownloadMode.MP3,
            outputDir = "/out",
            speedLimitKbps = 9_999_999,
        )
        assertEquals("1000000K", clamped[clamped.indexOf("--limit-rate") + 1])
    }

    @Test
    fun rejectsFileModeBecauseDirectEngineHandlesFiles() {
        val error = runCatching {
            YtDlpArguments.buildDownloadArgs(
                url = "https://example.com/file.zip",
                mode = DownloadMode.FILE,
                outputDir = "/videos",
            )
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
        assertTrue(error!!.message.orEmpty().contains("do not use yt-dlp"))
    }

    @Test
    fun buildsInfoArgsWithoutDownloading() {
        val args = YtDlpArguments.buildInfoArgs("https://example.com/v")
        assertTrue(args.contains("--dump-single-json"))
        assertTrue(args.contains("--skip-download"))
        assertEquals("0", args[args.indexOf("--extractor-retries") + 1])
        assertEquals("https://example.com/v", args.last())
    }

    @Test
    fun placesAuthArgumentsBeforeOutputOptionsAndKeepsUrlLast() {
        val args = YtDlpArguments.buildDownloadArgs(
            url = "https://youtu.be/abc",
            mode = DownloadMode.MP4,
            outputDir = "/videos",
            authArgs = listOf("--cookies-from-browser", "chrome:Default"),
        )
        val authIndex = args.indexOf("--cookies-from-browser")
        assertTrue(authIndex >= 0)
        assertEquals("chrome:Default", args[authIndex + 1])
        assertTrue(authIndex < args.indexOf("--paths"))
        assertEquals("https://youtu.be/abc", args.last())

        val info = YtDlpArguments.buildInfoArgs(
            "https://youtu.be/abc",
            authArgs = listOf("--cookies", "/private/cookies.txt"),
        )
        assertEquals("/private/cookies.txt", info[info.indexOf("--cookies") + 1])
        assertEquals("https://youtu.be/abc", info.last())
    }
}
