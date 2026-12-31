package com.umairdevus.pakgrab.data.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectFileDetectorTest {

    @Test
    fun detectsDirectFileLinksAcrossCategories() {
        val urls = listOf(
            "https://example.com/files/archive.zip",
            "https://example.com/files/ARCHIVE.ZIP?token=abc",
            "https://cdn.example.com/video/clip.mp4#t=10",
            "https://example.com/docs/report.pdf",
            "https://example.com/app/setup.exe",
            "https://example.com/dl/app.apk",
            "https://example.com/img/photo%20one.jpg",
            "https://example.com/music/song.flac",
            "https://example.com/disk/ubuntu-24.iso",
            "https://example.com/book/book.epub",
        )
        urls.forEach { assertTrue(it, DirectFileDetector.isDirectFileUrl(it)) }
    }

    @Test
    fun treatsPagesAndUnknownPathsAsNotDirect() {
        val urls = listOf(
            "https://example.com/",
            "https://example.com/watch?v=abc123",
            "https://example.com/files/archive",
            "https://example.com/page.html",
            "https://example.com/page.php?file=a.zip",
            "https://example.zip/",
            "https://example.com/files/",
            "https://example.com/.hidden",
            "not a url",
            "",
        )
        urls.forEach { assertFalse(it, DirectFileDetector.isDirectFileUrl(it)) }
    }

    @Test
    fun extractsLowercaseExtensionAndDecodedFileName() {
        assertEquals("zip", DirectFileDetector.fileExtension("https://example.com/a/B.ZIP?x=1"))
        assertEquals("mp4", DirectFileDetector.fileExtension("https://example.com/a/clip.mp4"))
        assertEquals("My File.zip", DirectFileDetector.fileNameFromUrl("https://example.com/a/My%20File.zip?x=1"))
        assertEquals("a+b.txt", DirectFileDetector.fileNameFromUrl("https://example.com/a+b.txt"))
        assertNull(DirectFileDetector.fileExtension("https://example.com/a/"))
        assertNull(DirectFileDetector.fileNameFromUrl("https://example.com/.."))
        assertNull(DirectFileDetector.fileNameFromUrl("::::"))
    }
}
