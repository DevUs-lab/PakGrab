package com.umairdevus.pakgrab.data.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DownloadRequestBuilderTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun downloadRequestUsesConservativeRetriesAndNoExtractorRetries() {
        val request = DownloadRequestBuilder.buildDownload(
            url = "https://example.com/video",
            formatId = "137+140",
            outputPath = "/downloads/id.%(ext)s",
            resume = false,
        )
        assertEquals("3", request.getOption("--retries"))
        assertEquals("3", request.getOption("--fragment-retries"))
        assertEquals("0", request.getOption("--extractor-retries"))
        assertEquals("5", request.getOption("--retry-sleep"))
        assertEquals("30", request.getOption("--socket-timeout"))
        assertEquals("4", request.getOption("--concurrent-fragments"))
        assertEquals("10M", request.getOption("--http-chunk-size"))
        assertEquals("137+140", request.getOption("-f"))
        assertTrue(request.hasOption("--no-part"))
        assertFalse(request.hasOption("--continue"))
        assertFalse(request.hasOption("--cookies"))
        assertEquals("https://example.com/video", request.buildCommand().last())
    }

    @Test
    fun resumeAddsContinueAndMp3UsesAudioOptions() {
        val request = DownloadRequestBuilder.buildDownload(
            url = "https://example.com/video",
            formatId = DownloadFormat.MP3,
            outputPath = "/downloads/id.%(ext)s",
            resume = true,
        )
        assertTrue(request.hasOption("--continue"))
        assertTrue(request.hasOption("--extract-audio"))
        assertEquals("mp3", request.getOption("--audio-format"))
        assertEquals("bestaudio/best", request.getOption("-f"))
    }

    @Test
    fun authArgsAreAppliedAsOptionAndValue() {
        val cookies = temp.newFile("cookies.txt")
        val request = DownloadRequestBuilder.buildDownload(
            url = "https://www.youtube.com/watch?v=abc",
            formatId = "137+140",
            outputPath = "/downloads/id.%(ext)s",
            resume = false,
            authArgs = listOf("--cookies", cookies.absolutePath),
        )
        assertEquals(cookies.absolutePath, request.getOption("--cookies"))
        val command = request.buildCommand()
        assertEquals("--cookies", command[command.indexOf("--cookies")])
        assertEquals(cookies.absolutePath, command[command.indexOf("--cookies") + 1])
        assertEquals("https://www.youtube.com/watch?v=abc", command.last())
    }

    @Test
    fun directFileUsesBestSelectorWithoutMergeOrAudioOptions() {
        val request = DownloadRequestBuilder.buildDownload(
            url = "https://example.com/files/archive.zip",
            formatId = DownloadFormat.DIRECT,
            outputPath = "/downloads/id.%(ext)s",
            resume = false,
        )
        assertEquals("best", request.getOption("-f"))
        assertFalse(request.hasOption("--merge-output-format"))
        assertFalse(request.hasOption("--extract-audio"))
        assertTrue(request.hasOption("--no-part"))
        assertEquals("3", request.getOption("--retries"))
        assertEquals("10M", request.getOption("--http-chunk-size"))
        assertEquals("https://example.com/files/archive.zip", request.buildCommand().last())
    }

    @Test
    fun httpChunkSizeIsPassedAsSingleOptionValue() {
        val request = DownloadRequestBuilder.buildDownload(
            url = "https://example.com/video",
            formatId = "137+140",
            outputPath = "/downloads/id.%(ext)s",
            resume = true,
        )
        val command = request.buildCommand()
        val index = command.indexOf("--http-chunk-size")
        assertTrue(index >= 0)
        assertEquals("10M", command[index + 1])
        assertTrue(request.hasOption("--continue"))
    }

    @Test
    fun infoRequestHasNoExtractorRetriesAndCanCarryCookies() {
        val cookies = temp.newFile("cookies.txt")
        val request = DownloadRequestBuilder.buildInfo(
            url = "https://youtu.be/abc",
            authArgs = listOf("--cookies", cookies.absolutePath),
        )
        assertTrue(request.hasOption("--skip-download"))
        assertEquals("0", request.getOption("--extractor-retries"))
        assertEquals("3", request.getOption("--retries"))
        assertEquals(cookies.absolutePath, request.getOption("--cookies"))
        assertEquals("https://youtu.be/abc", request.buildCommand().last())
    }
}
