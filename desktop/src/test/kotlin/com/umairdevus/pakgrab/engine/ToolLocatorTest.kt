package com.umairdevus.pakgrab.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ToolLocatorTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun findsBundledToolBeforePath() {
        val bundled = temp.newFolder("bundled")
        val onPath = temp.newFolder("path")
        File(bundled, "yt-dlp.exe").writeText("bundled")
        File(onPath, "yt-dlp.exe").writeText("path")
        File(onPath, "ffmpeg.exe").writeText("path")
        val locator = ToolLocator(
            searchDirs = listOf(bundled),
            pathEnv = onPath.absolutePath,
            windows = true,
        )
        assertEquals(File(bundled, "yt-dlp.exe"), locator.find(Tool.YT_DLP))
        assertEquals(File(onPath, "ffmpeg.exe"), locator.find(Tool.FFMPEG))
        assertNull(locator.find(Tool.DENO))
    }

    @Test
    fun findsToolOnPathWhenNotBundled() {
        val onPath = temp.newFolder("path")
        File(onPath, "ffmpeg.exe").writeText("ffmpeg")
        val locator = ToolLocator(listOf(temp.newFolder("empty")), pathEnv = onPath.absolutePath, windows = true)
        assertNotNull(locator.find(Tool.FFMPEG))
        assertNull(locator.find(Tool.DENO))
    }

    @Test
    fun ytDlpOverrideAcceptsFileOrDirectory() {
        val dir = temp.newFolder("override")
        val exe = File(dir, "yt-dlp.exe").apply { writeText("custom") }
        val locator = ToolLocator(emptyList(), pathEnv = "", windows = true)
        assertEquals(exe, locator.findYtDlp(exe.absolutePath))
        assertEquals(exe, locator.findYtDlp(dir.absolutePath))
        assertNull(locator.findYtDlp(""))
        assertNull(locator.findYtDlp(temp.root.absolutePath))
    }

    @Test
    fun toolEnvironmentPrependsToolDirectories() {
        val dirA = temp.newFolder("a")
        val dirB = temp.newFolder("b")
        val locator = ToolLocator(emptyList(), windows = true)
        val env = locator.toolEnvironment(listOf(File(dirA, "yt-dlp.exe"), File(dirB, "ffmpeg.exe"), File(dirA, "deno.exe")))
        val pathEntry = env.entries.single()
        assertTrue(pathEntry.key.equals("PATH", ignoreCase = true))
        val prefix = pathEntry.value.split(File.pathSeparator).take(2)
        assertEquals(2, prefix.distinct().size)
        assertTrue(pathEntry.value.startsWith(dirA.absolutePath))
        assertTrue(locator.toolEnvironment(listOf(null, null)).isEmpty())
    }
}
