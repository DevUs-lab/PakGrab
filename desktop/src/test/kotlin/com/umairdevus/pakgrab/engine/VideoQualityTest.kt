package com.umairdevus.pakgrab.engine

import com.umairdevus.pakgrab.model.VideoFormat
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
        fps: Double? = null,
        hasAudio: Boolean = false,
    ) = VideoFormat(
        formatId = id,
        extension = ext,
        resolution = resolution,
        fps = fps,
        filesize = size,
        hasVideo = true,
        hasAudio = hasAudio,
    )

    @Test
    fun offersBestAndOnlyAvailableBuckets() {
        val formats = listOf(
            VideoFormat("140", "m4a", "", filesize = 5_000_000L, hasVideo = false, hasAudio = true),
            video("137", "1920x1080", size = 250_000_000L, fps = 30.0),
            video("22", "1280x720", size = 90_000_000L, hasAudio = true),
            video("18", "640x360", size = 30_000_000L, hasAudio = true),
        )
        val labels = VideoQuality.options(formats).map { it.label }
        assertEquals(listOf("Best available", "1080p", "720p", "360p"), labels)
    }

    @Test
    fun videoOnlyFormatIsPairedWithBestAudioAndMergeUsesFfmpeg() {
        val formats = listOf(video("137", "1920x1080", size = 250_000_000L))
        val options = VideoQuality.options(formats)
        val best = options.first()
        assertEquals(VideoQuality.BEST_SELECTOR, best.formatId)
        val p1080 = options.first { it.label == "1080p" }
        assertEquals("137+bestaudio/137/best", p1080.formatId)
        assertTrue(p1080.detail.contains("1920x1080"))
        assertTrue(p1080.detail.contains("MP4"))
        assertTrue(p1080.detail.contains("~238.4 MB"))
    }

    @Test
    fun progressiveFormatKeepsItsOwnId() {
        val formats = listOf(video("22", "1280x720", hasAudio = true))
        assertEquals("22", VideoQuality.options(formats).first { it.label == "720p" }.formatId)
    }

    @Test
    fun emptyFormatsFallBackToBestAvailable() {
        val options = VideoQuality.options(emptyList())
        assertEquals(1, options.size)
        assertEquals("Best available", options.single().label)
        assertEquals(VideoQuality.BEST_SELECTOR, options.single().formatId)
        assertEquals(VideoQuality.FALLBACK_DETAIL, options.single().detail)
    }

    @Test
    fun audioOnlyFormatsProduceBestFallback() {
        val formats = listOf(
            VideoFormat("140", "m4a", "", hasVideo = false, hasAudio = true),
        )
        assertEquals(VideoQuality.BEST_SELECTOR, VideoQuality.options(formats).single().formatId)
    }

    @Test
    fun supports2160pAnd1440pBuckets() {
        val formats = listOf(
            video("313", "3840x2160", ext = "webm"),
            video("271", "2560x1440", ext = "webm"),
        )
        val labels = VideoQuality.options(formats).map { it.label }
        assertEquals(listOf("Best available", "2160p", "1440p"), labels)
    }

    @Test
    fun selectorForBucketReturnsNullWhenUnavailable() {
        val formats = listOf(video("137", "1920x1080"))
        assertNotNull(VideoQuality.selectorForBucket(1080, formats))
        assertNull(VideoQuality.selectorForBucket(2160, formats))
        assertNull(VideoQuality.selectorForBucket(480, formats))
    }

    @Test
    fun sameHeightPrefersHigherFpsThenLargerFile() {
        val formats = listOf(
            video("30fps", "1920x1080", fps = 30.0, size = 300_000_000L),
            video("60fps", "1920x1080", fps = 60.0, size = 200_000_000L),
        )
        assertEquals("60fps", VideoQuality.options(formats).first { it.label == "1080p" }.formatId.removeSuffix("+bestaudio/60fps/best"))
    }

    @Test
    fun resolveHeightParsesCommonResolutionStrings() {
        assertEquals(1080, VideoQuality.resolveHeight("1920x1080"))
        assertEquals(720, VideoQuality.resolveHeight("720p"))
        assertEquals(0, VideoQuality.resolveHeight(""))
    }
}
