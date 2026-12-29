package com.umairdevus.pakgrab.data.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class YoutubeCookieRulesTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val validCookies = listOf(
        "# Netscape HTTP Cookie File",
        ".youtube.com\tTRUE\t/\tTRUE\t0\tSID\tSECRET_COOKIE_VALUE",
        "#HttpOnly_.youtube.com\tTRUE\t/\tTRUE\t0\tLOGIN_INFO\tSECOND_SECRET",
        "not a cookie line",
        "",
    ).joinToString("\n")

    @Test
    fun recognisesOnlyYoutubeHosts() {
        assertTrue(YoutubeCookieRules.isYoutubeUrl("https://www.youtube.com/watch?v=abc"))
        assertTrue(YoutubeCookieRules.isYoutubeUrl("https://youtu.be/abc"))
        assertTrue(YoutubeCookieRules.isYoutubeUrl("https://music.youtube.com/watch?v=abc"))
        assertTrue(YoutubeCookieRules.isYoutubeUrl("https://www.youtube-nocookie.com/embed/abc"))
        assertFalse(YoutubeCookieRules.isYoutubeUrl("https://notyoutube.com/watch?v=abc"))
        assertFalse(YoutubeCookieRules.isYoutubeUrl("https://youtube.com.example.com/watch?v=abc"))
        assertFalse(YoutubeCookieRules.isYoutubeUrl("https://example.com/watch?v=abc"))
        assertFalse(YoutubeCookieRules.isYoutubeUrl("not a url"))
    }

    @Test
    fun passesCookiesOnlyForYoutubeUrlsAndOnlyWhenFileExists() {
        val cookies = temp.newFile("cookies.txt").apply { writeText(validCookies) }
        assertEquals(
            listOf("--cookies", cookies.absolutePath),
            YoutubeCookieRules.cookieArgsFor("https://www.youtube.com/watch?v=abc", cookies),
        )
        assertEquals(
            listOf("--cookies", cookies.absolutePath),
            YoutubeCookieRules.cookieArgsFor("https://youtu.be/abc", cookies),
        )
        assertTrue(YoutubeCookieRules.cookieArgsFor("https://example.com/video", cookies).isEmpty())
        assertTrue(YoutubeCookieRules.cookieArgsFor("https://notyoutube.com/video", cookies).isEmpty())
        val missing = File(temp.root, "missing.txt")
        assertTrue(YoutubeCookieRules.cookieArgsFor("https://youtu.be/abc", missing).isEmpty())
        assertTrue(YoutubeCookieRules.cookieArgsFor("https://youtu.be/abc", null).isEmpty())
    }

    @Test
    fun countsValidNetscapeCookiesAndIgnoresCommentsAndMalformedRows() {
        assertEquals(2, YoutubeCookieRules.countValidCookies(validCookies))
        assertEquals(1, YoutubeCookieRules.countValidCookies("\uFEFF.youtube.com\tTRUE\t/\tTRUE\t0\tSID\tx"))
        assertEquals(0, YoutubeCookieRules.countValidCookies("{\"cookies\": []}"))
        assertEquals(0, YoutubeCookieRules.countValidCookies(""))
        assertEquals(0, YoutubeCookieRules.countValidCookies("# comment only"))
    }

    @Test
    fun storesValidCookiesPrivatelyWithoutLeakingValuesInMessages() {
        val target = File(temp.root, "no_backup/auth/cookies.txt")
        val result = YoutubeCookieRules.storeCookiesText("\uFEFF$validCookies", target)
        assertTrue(result.message, result.ok)
        assertTrue(target.isFile)
        val stored = target.readText()
        assertTrue(stored.contains("SECRET_COOKIE_VALUE"))
        assertFalse(stored.startsWith("\uFEFF"))
        assertFalse(result.message.contains("SECRET_COOKIE_VALUE"))
        assertFalse(result.message.contains("SECOND_SECRET"))
        assertTrue(result.message.contains("2"))
        assertFalse(File(target.parentFile, "cookies.txt.tmp").exists())
        assertFalse(YoutubeCookieRules.statusLabel(true).contains("SECRET"))
    }

    @Test
    fun rejectsInvalidImportAndKeepsExistingSavedCookies() {
        val target = File(temp.root, "auth/cookies.txt").apply {
            parentFile.mkdirs()
            writeText("existing saved cookies")
        }
        val result = YoutubeCookieRules.storeCookiesText("{\"cookies\": []}", target)
        assertFalse(result.ok)
        assertEquals("existing saved cookies", target.readText())
        assertFalse(File(target.parentFile, "cookies.txt.tmp").exists())
        assertTrue(result.message.contains("Netscape"))
    }

    @Test
    fun removesSavedCookiesAndTemporaryFile() {
        val target = File(temp.root, "auth/cookies.txt").apply {
            parentFile.mkdirs()
            writeText(validCookies)
        }
        val tempFile = File(target.parentFile, "cookies.txt.tmp").apply { writeText("partial") }
        assertTrue(YoutubeCookieRules.removeCookies(target))
        assertFalse(target.exists())
        assertFalse(tempFile.exists())
        assertTrue(YoutubeCookieRules.statusLabel(true).contains("Imported"))
        assertTrue(YoutubeCookieRules.statusLabel(false).contains("Not configured"))
    }
}
