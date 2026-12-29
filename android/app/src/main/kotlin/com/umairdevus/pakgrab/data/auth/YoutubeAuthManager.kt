package com.umairdevus.pakgrab.data.auth

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Owns the imported YouTube cookies.txt file in app-private, no-backup storage.
 * Only the file's existence is exposed as status; cookie values are never
 * returned, displayed or logged.
 */
@Singleton
class YoutubeAuthManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    companion object {
        private const val MAX_COOKIES_BYTES = 5 * 1024 * 1024

        /** Private file under noBackupFilesDir, excluded from Android cloud backup. */
        fun cookiesFileFor(context: Context): File =
            File(File(context.noBackupFilesDir, "auth"), "cookies.txt")
    }

    val cookiesFile: File = cookiesFileFor(context)

    private val _configured = MutableStateFlow(cookiesFile.isFile)
    val configured: StateFlow<Boolean> = _configured.asStateFlow()

    /** yt-dlp arguments for [url]; cookies are included only for YouTube hosts. */
    fun authArgsFor(url: String): List<String> =
        YoutubeCookieRules.cookieArgsFor(url, cookiesFile)

    /** Import a Netscape cookies.txt selected through the Storage Access Framework. */
    suspend fun importFromUri(uri: Uri): CookieImportResult = withContext(Dispatchers.IO) {
        val bytes = try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                readLimited(input, MAX_COOKIES_BYTES)
            }
        } catch (_: Exception) {
            null
        }
        if (bytes == null) {
            return@withContext CookieImportResult(false, "Could not read the selected file.")
        }
        if (bytes.isEmpty()) {
            return@withContext CookieImportResult(false, "That file is empty.")
        }
        if (bytes.size > MAX_COOKIES_BYTES) {
            return@withContext CookieImportResult(
                false,
                "That cookies.txt file is larger than 5 MB. Export only youtube.com cookies.",
            )
        }
        val text = String(bytes, Charsets.UTF_8)
        val result = YoutubeCookieRules.storeCookiesText(text, cookiesFile)
        if (result.ok) _configured.value = true
        result
    }

    /** Remove saved authentication and delete the private cookies file. */
    suspend fun remove(): Boolean = withContext(Dispatchers.IO) {
        val removed = YoutubeCookieRules.removeCookies(cookiesFile)
        _configured.value = cookiesFile.isFile
        removed
    }

    private fun readLimited(input: InputStream, maxBytes: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            output.write(buffer, 0, read)
            if (total > maxBytes) break
        }
        return output.toByteArray()
    }
}
