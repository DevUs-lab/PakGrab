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
        assertEquals("4", args[args.indexOf("--concurrent-fragments") + 1])
    }

    @Test
    fun clampsConcurrentFragmentsAndRejectsBlankOutputDir() {
        val args = YtDlpArguments.buildDownloadArgs(
            url = "https://example.com/v",
            mode = DownloadMode.MP4,
            outputDir = "/out",
            concurrentFragments = 999,
        )
        assertEquals("16", args[args.indexOf("--concurrent-fragments") + 1])
        assertTrue(runCatching {
            YtDlpArguments.buildDownloadArgs("https://example.com/v", DownloadMode.MP4, "  ")
        }.isFailure)
    }

    @Test
    fun buildsInfoArgsWithoutDownloading() {
        val args = YtDlpArguments.buildInfoArgs("https://example.com/v")
        assertTrue(args.contains("--dump-single-json"))
        assertTrue(args.contains("--skip-download"))
        assertEquals("https://example.com/v", args.last())
    }
}
