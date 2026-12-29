package com.umairdevus.pakgrab.auth

import com.umairdevus.pakgrab.model.BrowserKind
import com.umairdevus.pakgrab.model.YoutubeAuth
import com.umairdevus.pakgrab.model.YoutubeAuthMode
import com.umairdevus.pakgrab.util.ErrorKind
import com.umairdevus.pakgrab.util.ErrorMessages
import com.umairdevus.pakgrab.util.FileUtil
import com.umairdevus.pakgrab.util.SecretRedactor
import java.io.File
import java.net.URI

data class AuthValidationResult(val ok: Boolean, val message: String)

data class CookieImportResult(val ok: Boolean, val message: String)

/**
 * Everything related to local YouTube authentication: building yt-dlp cookie
 * arguments, validating/importing cookies.txt, discovering browser profiles
 * and describing status without exposing cookie values.
 */
object YoutubeAuthService {

    const val COOKIE_CHECK_URL = "file:///pakgrab-cookie-check"
    private const val MAX_COOKIES_FILE_BYTES = 5 * 1024 * 1024
    private val PROFILE_REGEX = Regex("""[A-Za-z0-9 _.\-]{1,100}""")
    private val COOKIE_ERROR_KINDS = setOf(
        ErrorKind.BROWSER_PROFILE_UNAVAILABLE,
        ErrorKind.BROWSER_DB_LOCKED,
        ErrorKind.BROWSER_COOKIE_ERROR,
        ErrorKind.COOKIES_INVALID,
    )

    fun isYoutubeUrl(url: String): Boolean {
        val host = runCatching { URI(url).host }.getOrNull()?.lowercase() ?: return false
        return host == "youtu.be" ||
            host == "youtube.com" ||
            host.endsWith(".youtube.com") ||
            host == "youtube-nocookie.com" ||
            host.endsWith(".youtube-nocookie.com")
    }

    fun buildArgs(auth: YoutubeAuth, url: String, cookiesFile: File?): List<String> {
        if (!isYoutubeUrl(url)) return emptyList()
        return when (auth.mode) {
            YoutubeAuthMode.NONE -> emptyList()
            YoutubeAuthMode.BROWSER ->
                listOf("--cookies-from-browser", browserArg(auth.browser, auth.browserProfile))
            YoutubeAuthMode.COOKIES_FILE ->
                if (cookiesFile != null && cookiesFile.isFile) {
                    listOf("--cookies", cookiesFile.absolutePath)
                } else {
                    emptyList()
                }
        }
    }

    fun browserArg(browser: BrowserKind, profile: String): String {
        val clean = profile.trim()
        return if (clean.isEmpty() || !PROFILE_REGEX.matches(clean)) {
            browser.ytDlpName
        } else {
            "${browser.ytDlpName}:$clean"
        }
    }

    fun browserValidationArgs(browser: BrowserKind, profile: String): List<String> = listOf(
        "--cookies-from-browser", browserArg(browser, profile),
        "--simulate",
        "--skip-download",
        "--extractor-retries", "0",
        "--socket-timeout", "5",
        COOKIE_CHECK_URL,
    )

    fun evaluateBrowserCheck(output: String): AuthValidationResult {
        if (ErrorMessages.classify(output) in COOKIE_ERROR_KINDS) {
            return AuthValidationResult(false, ErrorMessages.friendly(output, youtubeAuthConfigured = true))
        }
        if (output.contains("Extracting cookies from", ignoreCase = true)) {
            return AuthValidationResult(true, "Browser cookies were read successfully.")
        }
        val tail = SecretRedactor.redact(output.lines().lastOrNull { it.isNotBlank() } ?: "")
        val detail = if (tail.isBlank()) "" else " (${tail.take(200)})"
        return AuthValidationResult(
            false,
            "Could not read cookies from the selected browser$detail. Close the browser and retry, choose another profile, or import cookies.txt.",
        )
    }

    /** Counts valid Netscape cookie lines. Returns 0 for malformed files. */
    fun countNetscapeCookies(text: String): Int {
        val cleaned = text.removePrefix("\uFEFF")
        var count = 0
        for (rawLine in cleaned.lineSequence()) {
            val line = rawLine.trimEnd('\r')
            if (line.isBlank()) continue
            val candidate = line.removePrefix("#HttpOnly_")
            if (candidate.startsWith("#")) continue
            val parts = candidate.split('\t')
            if (parts.size < 7) continue
            if (parts[0].isNotBlank() && parts[5].isNotBlank()) count++
        }
        return count
    }

    fun importCookies(source: File, target: File): CookieImportResult {
        if (!source.isFile) {
            return CookieImportResult(false, "Choose a cookies.txt file to import.")
        }
        if (source.length() <= 0L) {
            return CookieImportResult(false, "That cookies.txt file is empty.")
        }
        if (source.length() > MAX_COOKIES_FILE_BYTES) {
            return CookieImportResult(false, "That cookies.txt file is too large.")
        }
        val text = runCatching { source.readText(Charsets.UTF_8) }.getOrNull()
            ?: return CookieImportResult(false, "Could not read that cookies.txt file.")
        val count = countNetscapeCookies(text)
        if (count == 0) {
            return CookieImportResult(
                false,
                "That file does not contain any Netscape cookies. Export youtube.com cookies as cookies.txt and try again.",
            )
        }
        val normalized = text.removePrefix("\uFEFF")
        return runCatching {
            target.parentFile?.mkdirs()
            FileUtil.atomicWriteText(target, normalized)
            FileUtil.restrictToOwner(target)
            val label = if (count == 1) "cookie" else "cookies"
            CookieImportResult(true, "Imported $count $label. The file is stored only on this PC.")
        }.getOrElse { error ->
            CookieImportResult(false, "Could not save cookies.txt: ${error.message ?: error.javaClass.simpleName}")
        }
    }

    fun removeCookies(target: File): Boolean {
        val temp = File(target.parentFile, "${target.name}.tmp")
        if (temp.exists()) temp.delete()
        if (target.exists()) target.delete()
        return !target.exists()
    }

    fun statusLabel(auth: YoutubeAuth, cookiesFile: File): String = when (auth.mode) {
        YoutubeAuthMode.NONE -> "Not configured. YouTube may ask you to sign in."
        YoutubeAuthMode.BROWSER -> {
            val profile = auth.browserProfile.trim().ifEmpty { "default profile" }
            "Using cookies from ${auth.browser.label} ($profile). Read locally; no cookie values are shown."
        }
        YoutubeAuthMode.COOKIES_FILE ->
            if (cookiesFile.isFile) {
                "Using imported cookies.txt (stored locally in PakGrab's app data)."
            } else {
                "Imported cookies.txt is missing. Import it again or remove authentication."
            }
    }

    fun describeForLog(auth: YoutubeAuth, cookiesFile: File): String = when (auth.mode) {
        YoutubeAuthMode.NONE -> "none"
        YoutubeAuthMode.BROWSER ->
            "browser=${auth.browser.ytDlpName} profile=${auth.browserProfile.trim().ifEmpty { "default" }}"
        YoutubeAuthMode.COOKIES_FILE ->
            if (cookiesFile.isFile) "cookies.txt=present" else "cookies.txt=missing"
    }

    fun discoverProfiles(browser: BrowserKind): List<String> =
        userDataDirs(browser).flatMap { profileNamesInRoot(it) }.distinct()

    fun profileNamesInRoot(root: File): List<String> {
        if (!root.isDirectory) return emptyList()
        val dirs = root.listFiles()?.filter {
            it.isDirectory && (it.name == "Default" || it.name.startsWith("Profile "))
        } ?: return emptyList()
        return dirs.filter { profile ->
            File(profile, "Network/Cookies").isFile ||
                File(profile, "Cookies").isFile ||
                File(profile, "cookies.sqlite").isFile
        }.map { it.name }.sortedWith(compareBy({ if (it == "Default") 0 else 1 }, { it }))
    }

    private fun userDataDirs(
        browser: BrowserKind,
        env: Map<String, String> = System.getenv(),
        osName: String = System.getProperty("os.name"),
    ): List<File> {
        val home = env["HOME"]?.takeIf { it.isNotBlank() }?.let(::File)
            ?: File(System.getProperty("user.home"))
        return if (osName.lowercase().contains("win")) {
            val local = env["LOCALAPPDATA"]?.takeIf { it.isNotBlank() }?.let(::File)
                ?: File(home, "AppData/Local")
            when (browser) {
                BrowserKind.CHROME -> listOf(File(local, "Google/Chrome/User Data"))
                BrowserKind.EDGE -> listOf(File(local, "Microsoft/Edge/User Data"))
                BrowserKind.BRAVE -> listOf(File(local, "BraveSoftware/Brave-Browser/User Data"))
            }
        } else {
            when (browser) {
                BrowserKind.CHROME -> listOf(
                    File(home, ".config/google-chrome"),
                    File(home, ".config/chromium"),
                )
                BrowserKind.EDGE -> listOf(File(home, ".config/microsoft-edge"))
                BrowserKind.BRAVE -> listOf(File(home, ".config/BraveSoftware/Brave-Browser"))
            }
        }
    }
}
