package com.umairdevus.pakgrab.auth

import com.umairdevus.pakgrab.model.BrowserKind
import com.umairdevus.pakgrab.model.YoutubeAuth
import com.umairdevus.pakgrab.model.YoutubeAuthMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class YoutubeAuthServiceTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val validCookies = listOf(
        "# Netscape HTTP Cookie File",
        ".youtube.com\tTRUE\t/\tTRUE\t0\tSID\tSECRET_VALUE",
        "#HttpOnly_.youtube.com\tTRUE\t/\tTRUE\t0\tLOGIN_INFO\tSECOND_SECRET",
        "",
    ).joinToString("\n")

    @Test
    fun recognisesYoutubeHostsOnly() {
        assertTrue(YoutubeAuthService.isYoutubeUrl("https://www.youtube.com/watch?v=abc"))
        assertTrue(YoutubeAuthService.isYoutubeUrl("https://youtu.be/abc"))
        assertTrue(YoutubeAuthService.isYoutubeUrl("https://music.youtube.com/watch?v=abc"))
        assertTrue(YoutubeAuthService.isYoutubeUrl("https://www.youtube-nocookie.com/embed/abc"))
        assertFalse(YoutubeAuthService.isYoutubeUrl("https://notyoutube.com/watch?v=abc"))
        assertFalse(YoutubeAuthService.isYoutubeUrl("https://example.com/watch?v=abc"))
    }

    @Test
    fun buildsCookieArgumentsOnlyForYoutubeUrls() {
        val cookies = temp.newFile("cookies.txt").apply { writeText(validCookies) }
        val browser = YoutubeAuth(YoutubeAuthMode.BROWSER, BrowserKind.EDGE, "Profile 2")
        assertEquals(
            listOf("--cookies-from-browser", "edge:Profile 2"),
            YoutubeAuthService.buildArgs(browser, "https://youtu.be/abc", cookies),
        )
        assertTrue(YoutubeAuthService.buildArgs(browser, "https://example.com/video", cookies).isEmpty())

        val fileAuth = YoutubeAuth(YoutubeAuthMode.COOKIES_FILE, BrowserKind.CHROME, "")
        assertEquals(
            listOf("--cookies", cookies.absolutePath),
            YoutubeAuthService.buildArgs(fileAuth, "https://www.youtube.com/watch?v=abc", cookies),
        )
        val missing = File(temp.root, "missing-cookies.txt")
        assertTrue(YoutubeAuthService.buildArgs(fileAuth, "https://www.youtube.com/watch?v=abc", missing).isEmpty())
        assertTrue(YoutubeAuthService.buildArgs(YoutubeAuth(), "https://youtu.be/abc", cookies).isEmpty())
    }

    @Test
    fun validatesProfileNamesAndDefaultsUnsafeValues() {
        assertEquals("chrome", YoutubeAuthService.browserArg(BrowserKind.CHROME, ""))
        assertEquals("chrome:Default", YoutubeAuthService.browserArg(BrowserKind.CHROME, "Default"))
        assertEquals("brave:Profile 3", YoutubeAuthService.browserArg(BrowserKind.BRAVE, "  Profile 3  "))
        assertEquals("chrome", YoutubeAuthService.browserArg(BrowserKind.CHROME, "Default:evil"))
        assertEquals("chrome", YoutubeAuthService.browserArg(BrowserKind.CHROME, "bad;profile"))
    }

    @Test
    fun importsValidNetscapeCookiesFileAndNeverStoresValuesInStatus() {
        val source = temp.newFile("exported.txt").apply { writeText(validCookies) }
        val target = File(temp.root, "auth/cookies.txt")
        val result = YoutubeAuthService.importCookies(source, target)
        assertTrue(result.message, result.ok)
        assertTrue(target.isFile)
        assertTrue(target.readText().contains("SECRET_VALUE"))
        assertFalse(result.message.contains("SECRET_VALUE"))
        assertTrue(result.message.contains("2"))
        assertFalse(YoutubeAuthService.statusLabel(YoutubeAuth(YoutubeAuthMode.COOKIES_FILE), target).contains("SECRET"))
    }

    @Test
    fun rejectsInvalidCookiesFileAndKeepsExistingFile() {
        val source = temp.newFile("bad.txt").apply { writeText("{\"cookies\":[]}") }
        val target = File(temp.root, "auth/cookies.txt").apply {
            parentFile.mkdirs()
            writeText("existing")
        }
        val result = YoutubeAuthService.importCookies(source, target)
        assertFalse(result.ok)
        assertEquals("existing", target.readText())
        assertEquals(0, YoutubeAuthService.countNetscapeCookies("not a cookies file"))
    }

    @Test
    fun removesSavedCookiesFileAndReportsStatus() {
        val target = File(temp.root, "auth/cookies.txt").apply {
            parentFile.mkdirs()
            writeText(validCookies)
        }
        val auth = YoutubeAuth(YoutubeAuthMode.COOKIES_FILE)
        assertTrue(YoutubeAuthService.statusLabel(auth, target).contains("Using imported"))
        assertTrue(YoutubeAuthService.removeCookies(target))
        assertFalse(target.exists())
        assertTrue(YoutubeAuthService.statusLabel(auth, target).contains("missing"))
    }

    @Test
    fun discoversProfilesThatContainCookieDatabases() {
        val root = temp.newFolder("User Data")
        File(root, "Default/Network").mkdirs()
        File(root, "Default/Network/Cookies").writeText("db")
        File(root, "Profile 3/Network").mkdirs()
        File(root, "Profile 3/Network/Cookies").writeText("db")
        File(root, "Profile 4").mkdirs()
        File(root, "System Profile").mkdirs()
        assertEquals(listOf("Default", "Profile 3"), YoutubeAuthService.profileNamesInRoot(root))
        assertTrue(YoutubeAuthService.profileNamesInRoot(File(root, "missing")).isEmpty())
    }

    @Test
    fun evaluatesBrowserCookieExtractionOutput() {
        val locked = YoutubeAuthService.evaluateBrowserCheck(
            "Extracting cookies from chrome\nERROR: Could not copy Chrome cookie database. See https://github.com/yt-dlp/yt-dlp/issues/7271",
        )
        assertFalse(locked.ok)
        assertTrue(locked.message.contains("Close Chrome"))

        val decrypt = YoutubeAuthService.evaluateBrowserCheck(
            "Extracting cookies from edge\nERROR: Failed to decrypt with DPAPI. See https://github.com/yt-dlp/yt-dlp/issues/10927",
        )
        assertFalse(decrypt.ok)
        assertTrue(decrypt.message.contains("cookies.txt"))

        val missingProfile = YoutubeAuthService.evaluateBrowserCheck(
            "Extracting cookies from chrome\nERROR: could not find chrome cookies database in '/tmp/profile'",
        )
        assertFalse(missingProfile.ok)
        assertTrue(missingProfile.message.contains("profile"))

        val ok = YoutubeAuthService.evaluateBrowserCheck(
            "Extracting cookies from chrome\nERROR: Unsupported URL: file:///pakgrab-cookie-check",
        )
        assertTrue(ok.message, ok.ok)
    }

    @Test
    fun validationArgumentsUseLocalDummyUrlAndAuthFlags() {
        val args = YoutubeAuthService.browserValidationArgs(BrowserKind.BRAVE, "")
        val index = args.indexOf("--cookies-from-browser")
        assertTrue(index >= 0)
        assertEquals("brave", args[index + 1])
        assertEquals(YoutubeAuthService.COOKIE_CHECK_URL, args.last())
    }
}
