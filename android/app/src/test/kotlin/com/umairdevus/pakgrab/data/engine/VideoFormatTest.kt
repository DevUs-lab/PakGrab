package com.umairdevus.pakgrab.data.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoFormatTest {

    @Test
    fun `video-only format has no audio`() {
        val format = VideoFormat(
            formatId = "137",
            extension = "mp4",
            resolution = "1920x1080",
            filesize = 50_000_000L,
            hasAudio = false,
            hasVideo = true,
        )
        assertTrue(format.hasVideo)
        assertFalse(format.hasAudio)
        assertEquals("137", format.formatId)
        assertEquals(50_000_000L, format.filesize)
    }

    @Test
    fun `audio-only format has no video`() {
        val format = VideoFormat(
            formatId = "140",
            extension = "m4a",
            resolution = "",
            filesize = 5_000_000L,
            hasAudio = true,
            hasVideo = false,
        )
        assertFalse(format.hasVideo)
        assertTrue(format.hasAudio)
    }

    @Test
    fun `combined format has both`() {
        val format = VideoFormat(
            formatId = "18",
            extension = "mp4",
            resolution = "640x360",
            filesize = null,
            hasAudio = true,
            hasVideo = true,
        )
        assertTrue(format.hasVideo)
        assertTrue(format.hasAudio)
        assertEquals(null, format.filesize)
    }

    @Test
    fun `data class copy works`() {
        val original = VideoFormat("137", "mp4", "1080p", 1024L, false, true)
        val copy = original.copy(formatId = "138")
        assertEquals("138", copy.formatId)
        assertEquals(original.extension, copy.extension)
    }
}
