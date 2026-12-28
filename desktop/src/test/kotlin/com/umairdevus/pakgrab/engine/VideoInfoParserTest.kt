package com.umairdevus.pakgrab.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoInfoParserTest {

    @Test
    fun parsesSingleVideoFormats() {
        val json = """
            {
              "title": "Test Video",
              "thumbnail": "https://img.example/thumb.jpg",
              "duration": 125,
              "formats": [
                {"format_id": "140", "ext": "m4a", "acodec": "mp4a.40.2", "vcodec": "none", "filesize": 2000},
                {"format_id": "137", "ext": "mp4", "width": 1920, "height": 1080, "fps": 30, "vcodec": "avc1", "acodec": "none", "filesize_approx": 10000},
                {"format_id": "18", "ext": "mp4", "width": 640, "height": 360, "vcodec": "avc1", "acodec": "mp4a"}
              ]
            }
        """.trimIndent()
        val info = VideoInfoParser.parse(json)
        assertEquals("Test Video", info.title)
        assertEquals(125L, info.durationSeconds)
        assertEquals("https://img.example/thumb.jpg", info.thumbnailUrl)
        assertEquals(3, info.formats.size)
        val audio = info.formats[0]
        assertFalse(audio.hasVideo)
        assertTrue(audio.hasAudio)
        assertEquals(2000L, audio.filesize)
        val video = info.formats[1]
        assertEquals("1920x1080", video.resolution)
        assertEquals(30.0, video.fps!!, 0.001)
        assertTrue(video.hasVideo)
        assertFalse(video.hasAudio)
        assertEquals(10000L, video.filesize)
    }

    @Test
    fun parsesPlaylistFromFirstEntryAndReportsCount() {
        val json = """
            {"_type":"playlist","title":"My Playlist","entries":[
              {"title":"One","formats":[{"format_id":"22","ext":"mp4","height":720,"vcodec":"avc1","acodec":"mp4a"}]},
              {"title":"Two","formats":[]}
            ]}
        """.trimIndent()
        val info = VideoInfoParser.parse(json)
        assertEquals("My Playlist", info.title)
        assertEquals(2, info.entriesCount)
        assertEquals(1, info.formats.size)
        assertEquals("720p", info.formats.first().resolution)
    }

    @Test
    fun parsesJsonSurroundedByProcessLogs() {
        val info = VideoInfoParser.parse("WARNING something\n{\"title\":\"Ok\",\"formats\":[]}\n")
        assertEquals("Ok", info.title)
    }
}
