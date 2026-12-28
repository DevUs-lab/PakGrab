package com.umairdevus.pakgrab.engine

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class YtDlpUpdaterTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val newBytes = "new yt-dlp binary".toByteArray()

    @Test
    fun verifiesChecksumReplacesBinaryAndKeepsBackup() {
        val dir = temp.newFolder("tools")
        val target = File(dir, "yt-dlp.exe").apply { writeText("old") }
        val updater = YtDlpUpdater(
            toolsDir = dir,
            fetchText = { "${YtDlpUpdater.sha256Hex(newBytes)}  yt-dlp.exe\n" },
            fetchBytes = { newBytes },
            osName = "Windows 11",
        )
        val result = runBlocking { updater.update() }
        assertTrue(result.message, result.updated)
        assertEquals("new yt-dlp binary", target.readText())
        assertEquals("old", File(dir, "yt-dlp.exe.bak").readText())
        assertFalse(File(dir, "yt-dlp.exe.tmp").exists())
    }

    @Test
    fun rejectsChecksumMismatchWithoutTouchingCurrentBinary() {
        val dir = temp.newFolder("tools")
        val target = File(dir, "yt-dlp.exe").apply { writeText("old") }
        val updater = YtDlpUpdater(
            toolsDir = dir,
            fetchText = { "${"0".repeat(64)}  yt-dlp.exe\n" },
            fetchBytes = { newBytes },
            osName = "Windows 11",
        )
        val result = runBlocking { updater.update() }
        assertFalse(result.updated)
        assertTrue(result.message.contains("checksum"))
        assertEquals("old", target.readText())
        assertFalse(File(dir, "yt-dlp.exe.bak").exists())
    }

    @Test
    fun missingChecksumEntryAndDownloadFailureKeepOldBinary() {
        val dir = temp.newFolder("tools")
        val target = File(dir, "yt-dlp").apply { writeText("old") }
        val noSum = YtDlpUpdater(
            toolsDir = dir,
            fetchText = { "abc  yt-dlp.exe" },
            fetchBytes = { newBytes },
            osName = "Linux",
        )
        assertFalse(runBlocking { noSum.update() }.updated)
        assertEquals("old", target.readText())

        val failing = YtDlpUpdater(
            toolsDir = dir,
            fetchText = { "${YtDlpUpdater.sha256Hex(newBytes)}  yt-dlp\n" },
            fetchBytes = { error("network down") },
            osName = "Linux",
        )
        val result = runBlocking { failing.update() }
        assertFalse(result.updated)
        assertTrue(result.message.contains("network down"))
        assertEquals("old", target.readText())
        assertFalse(File(dir, "yt-dlp.bak").exists())
    }

    @Test
    fun parsesChecksumFileFormats() {
        val sums = """
            ${"A".repeat(64)}  yt-dlp.exe
            ${"b".repeat(64)} *yt-dlp_linux
            not-a-hash  yt-dlp
        """.trimIndent()
        assertEquals("a".repeat(64), YtDlpUpdater.parseChecksum(sums, "yt-dlp.exe"))
        assertEquals("b".repeat(64), YtDlpUpdater.parseChecksum(sums, "yt-dlp_linux"))
        assertNull(YtDlpUpdater.parseChecksum(sums, "yt-dlp"))
    }
}
