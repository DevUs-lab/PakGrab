package com.umairdevus.pakgrab.data.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoQualityTest {

    private fun video(
        id: String,
        resolution: String,
        ext: String = "mp4",
        size: Long? = null,
        hasAudio: Boolean = false,
    ) = VideoFormat(
        formatId = id,
        extension = ext,
        resolution = resolution,
        filesize = size,
        hasAudio = hasAudio,
        hasVideo = true,
    )

    @Test
    fun `offers best plus only actually available buckets`() {
        val formats = listOf(
            VideoFormat("140", "m4a", "", 5_000_000L, hasAudio = true, hasVideo = false),
            video("137", "1920x1080", size = 250_000_000L),
            video("136", "1280x720", size = 120_000_000L, hasAudio = true),
            video("18", "640x360", size = 30_000_000L, hasAudio = true),
        )
        val options = VideoQuality.options(formats)
        assertEquals(listOf("Best available", "1080p", "720p", "360p"), options.map { it.label })
    }

    @Test
    fun `best option uses yt-dlp default best selector and top format details`() {
        val formats = listOf(
            video("137", "1920x1080", size = 250_000_000L),
            video("136", "1280x720", size = 120_000_000L, hasAudio = true),
        )
        val best = VideoQuality.options(formats).first()
        assertEquals("Best available", best.label)
        assertNull(best.bucketHeight)
        assertEquals(VideoQuality.BEST_SELECTOR, best.selector)
        assertTrue(best.detail.contains("1920x1080"))
        assertTrue(best.detail.contains("MP4"))
        assertTrue(best.detail.contains("~238.4 MB"))
    }

    @Test
    fun `video-only quality is paired with best audio and progressive keeps its format`() {
        val formats = listOf(
            video("137", "1920x1080", size = 250_000_000L),
            video("22", "1280x720", size = 90_000_000L, hasAudio = true),
        )
        val options = VideoQuality.options(formats)
        assertEquals("137+bestaudio/137/best", options.first { it.label == "1080p" }.selector)
        assertEquals("22", options.first { it.label == "720p" }.selector)
        assertTrue(options.first { it.label == "1080p" }.detail.contains("~238.4 MB"))
    }

    @Test
    fun `empty formats fall back to sensible best available option`() {
        val options = VideoQuality.options(emptyList())
        assertEquals(1, options.size)
        val only = options.single()
        assertEquals("Best available", only.label)
        assertEquals(VideoQuality.BEST_SELECTOR, only.selector)
        assertEquals(VideoQuality.FALLBACK_DETAIL, only.detail)
    }

    @Test
    fun `audio-only formats produce best fallback since no video quality exists`() {
        val formats = listOf(
            VideoFormat("140", "m4a", "", 5_000_000L, hasAudio = true, hasVideo = false),
        )
        val options = VideoQuality.options(formats)
        assertEquals(1, options.size)
        assertEquals(VideoQuality.BEST_SELECTOR, options.single().selector)
    }

    @Test
    fun `bucket mapping rounds to standard labels and supports 1440p and 2160p`() {
        val formats = listOf(
            video("313", "3840x2160", ext = "webm"),
            video("271", "2560x1440", ext = "webm"),
            video("137", "1920x1080"),
        )
        val labels = VideoQuality.options(formats).map { it.label }
        assertEquals(listOf("Best available", "2160p", "1440p", "1080p"), labels)
    }

    @Test
    fun `selectorForBucket returns null when requested quality is not available`() {
        val formats = listOf(video("137", "1920x1080"))
        assertNotNull(VideoQuality.selectorForBucket(1080, formats))
        assertNull(VideoQuality.selectorForBucket(2160, formats))
        assertNull(VideoQuality.selectorForBucket(720, formats))
    }

    @Test
    fun `same bucket prefers progressive and larger format when heights match`() {
        val formats = listOf(
            video("small", "1280x720", size = 10_000_000L, hasAudio = true),
            video("large", "1280x720", size = 200_000_000L, hasAudio = true),
        )
        val p720 = VideoQuality.options(formats).first { it.label == "720p" }
        assertEquals("large", p720.format.formatId)
    }

    @Test
    fun `resolveHeight parses common resolution strings`() {
        assertEquals(1080, VideoQuality.resolveHeight("1920x1080"))
        assertEquals(720, VideoQuality.resolveHeight("720p"))
        assertEquals(480, VideoQuality.resolveHeight("480"))
        assertEquals(0, VideoQuality.resolveHeight(""))
    }
}
