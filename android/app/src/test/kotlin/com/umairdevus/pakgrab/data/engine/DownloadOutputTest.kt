package com.umairdevus.pakgrab.data.engine

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DownloadOutputTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `uniqueFile returns plain name when no collision exists`() {
        val dir = tempFolder.newFolder()
        val file = DownloadOutput.uniqueFile(dir, "My Video", "mp4")
        assertEquals("My Video.mp4", file.name)
    }

    @Test
    fun `uniqueFile appends counter on name collision`() {
        val dir = tempFolder.newFolder()
        File(dir, "My Video.mp4").writeText("existing")
        val file = DownloadOutput.uniqueFile(dir, "My Video", "mp4")
        assertEquals("My Video (1).mp4", file.name)
    }

    @Test
    fun `uniqueFile falls back when base name is blank`() {
        val dir = tempFolder.newFolder()
        val file = DownloadOutput.uniqueFile(dir, "   ", "mp3")
        assertEquals("download.mp3", file.name)
    }

    @Test
    fun `baseNameFor drops duplicate extension in direct file titles`() {
        assertEquals("archive", DownloadOutput.baseNameFor("archive.zip", "zip"))
        assertEquals("ARCHIVE", DownloadOutput.baseNameFor("ARCHIVE.ZIP", "ZIP"))
        assertEquals("My Video", DownloadOutput.baseNameFor("My Video", "mp4"))
        assertEquals("file.tar", DownloadOutput.baseNameFor("file.tar.gz", "gz"))
        assertEquals("download", DownloadOutput.baseNameFor("   ", "zip"))
    }

    @Test
    fun `resolveExtension uses URL extension for direct files when yt-dlp reports unknown`() {
        assertEquals(
            "pdf",
            DownloadOutput.resolveExtension(
                "unknown_video",
                DownloadFormat.DIRECT,
                "https://example.com/files/dummy.pdf?x=1",
            ),
        )
        assertEquals(
            "zip",
            DownloadOutput.resolveExtension("", DownloadFormat.DIRECT, "https://example.com/a.ZIP"),
        )
        assertEquals(
            "bin",
            DownloadOutput.resolveExtension("unknown_video", DownloadFormat.DIRECT, "https://example.com/a"),
        )
        assertEquals(
            "zip",
            DownloadOutput.resolveExtension("zip", DownloadFormat.DIRECT, "https://example.com/a.zip"),
        )
    }

    @Test
    fun `resolveExtension keeps video and audio fallbacks`() {
        assertEquals("mp4", DownloadOutput.resolveExtension("", "137+140", "https://example.com/v"))
        assertEquals("mp3", DownloadOutput.resolveExtension("", DownloadFormat.MP3, "https://example.com/v"))
        assertEquals("mp4", DownloadOutput.resolveExtension("MP4", "137+140", "https://example.com/v"))
    }

    @Test
    fun `mimeTypeFor maps common video and audio extensions`() {
        assertEquals("video/mp4", DownloadOutput.mimeTypeFor("clip.mp4"))
        assertEquals("audio/mpeg", DownloadOutput.mimeTypeFor("song.MP3"))
        assertEquals("video/webm", DownloadOutput.mimeTypeFor("stream.webm"))
        assertEquals("application/octet-stream", DownloadOutput.mimeTypeFor("archive.zip"))
    }
}
