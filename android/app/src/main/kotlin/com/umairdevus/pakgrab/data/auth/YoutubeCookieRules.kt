package com.umairdevus.pakgrab.data.auth

import java.io.File
import java.net.URI

data class CookieImportResult(val ok: Boolean, val message: String)

/**
 * Pure helpers for Android's local-only YouTube cookie authentication.
 *
 * Android cannot read desktop browser cookie databases the way yt-dlp's
 * `--cookies-from-browser` does, so the supported workflow is importing a
 * Netscape-format cookies.txt exported from the user's own browser. The file
 * is stored only in the app's private no-backup storage (`noBackupFilesDir`),
 * passed to yt-dlp only for YouTube URLs, and never shown or logged.
 */
object YoutubeCookieRules {

    const val STATUS_NOT_CONFIGURED =
        "Status: Not configured. YouTube may ask you to sign in."
    const val STATUS_CONFIGURED =
        "Status: Imported cookies.txt (stored only in private app storage)."

    private val YOUTUBE_ROOTS = listOf("youtube.com", "youtube-nocookie.com")

    fun statusLabel(configured: Boolean): String =
        if (configured) STATUS_CONFIGURED else STATUS_NOT_CONFIGURED

    /** True only for YouTube hosts (youtube.com, *.youtube.com, youtu.be, etc.). */
    fun isYoutubeUrl(url: String): Boolean {
        val host = runCatching { URI(url).host }.getOrNull()?.lowercase() ?: return false
        if (host == "youtu.be") return true
        return YOUTUBE_ROOTS.any { root -> host == root || host.endsWith(".$root") }
    }

    /**
     * Returns `--cookies <private path>` only for YouTube URLs and only when
     * the private cookies file exists. Other sites never receive the cookies.
     */
    fun cookieArgsFor(url: String, cookiesFile: File?): List<String> {
        if (!isYoutubeUrl(url)) return emptyList()
        if (cookiesFile == null || !cookiesFile.isFile) return emptyList()
        return listOf("--cookies", cookiesFile.absolutePath)
    }

    /** Counts valid Netscape cookie lines, ignoring comments, blank lines and malformed rows. */
    fun countValidCookies(text: String): Int {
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

    /**
     * Validates [rawText] as a Netscape cookies file and stores it at [target].
     * An invalid import leaves any existing saved cookies untouched.
     */
    fun storeCookiesText(rawText: String, target: File): CookieImportResult {
        val text = rawText.removePrefix("\uFEFF")
        val count = countValidCookies(text)
        if (count == 0) {
            return CookieImportResult(
                false,
                "That file does not contain any Netscape cookies. Export youtube.com cookies as cookies.txt and try again.",
            )
        }
        val parent = target.parentFile
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            return CookieImportResult(false, "Could not create PakGrab's private auth folder.")
        }
        val temp = File(parent, "${target.name}.tmp")
        return try {
            temp.writeText(text, Charsets.UTF_8)
            restrictToOwner(temp)
            if (target.exists() && !target.delete()) {
                temp.delete()
                return CookieImportResult(false, "Could not replace the saved cookies file. Try again.")
            }
            if (!temp.renameTo(target)) {
                temp.delete()
                return CookieImportResult(false, "Could not save the cookies file. Try again.")
            }
            restrictToOwner(target)
            val label = if (count == 1) "cookie" else "cookies"
            CookieImportResult(
                true,
                "Imported $count $label. Stored only in PakGrab private app storage; never uploaded or shown.",
            )
        } catch (error: Exception) {
            temp.delete()
            CookieImportResult(
                false,
                "Could not save cookies.txt: ${error.javaClass.simpleName}",
            )
        }
    }

    /** Deletes the saved private cookies file and any temporary file. */
    fun removeCookies(target: File): Boolean {
        val temp = File(target.parentFile, "${target.name}.tmp")
        if (temp.exists()) temp.delete()
        if (target.exists()) target.delete()
        return !target.exists()
    }

    private fun restrictToOwner(file: File) {
        runCatching {
            file.setReadable(false, false)
            file.setReadable(true, true)
            file.setWritable(false, false)
            file.setWritable(true, true)
            file.setExecutable(false, false)
        }
    }
}
