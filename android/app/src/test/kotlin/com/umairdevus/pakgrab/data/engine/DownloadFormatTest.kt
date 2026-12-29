package com.umairdevus.pakgrab.data.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadFormatTest {

    @Test
    fun `mp3 marker is detected as audio only`() {
        assertTrue(DownloadFormat.isAudioOnly(DownloadFormat.MP3))
    }

    @Test
    fun `video format id is not audio only`() {
        assertFalse(DownloadFormat.isAudioOnly("137"))
    }

    @Test
    fun `video-only format is paired with bestaudio`() {
        assertEquals(
            "137+bestaudio/137/best",
            DownloadFormat.videoSelector("137", hasAudio = false),
        )
    }

    @Test
    fun `progressive format with audio is used as is`() {
        assertEquals("18", DownloadFormat.videoSelector("18", hasAudio = true))
    }

    @Test
    fun `explicit format expression is kept`() {
        assertEquals("137+140", DownloadFormat.videoSelector("137+140", hasAudio = false))
    }
}
