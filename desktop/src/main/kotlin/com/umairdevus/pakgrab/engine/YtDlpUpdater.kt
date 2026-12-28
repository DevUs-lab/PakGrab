package com.umairdevus.pakgrab.engine

import com.umairdevus.pakgrab.log.DownloadLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

data class UpdateResult(val updated: Boolean, val message: String)

/**
 * Downloads the latest yt-dlp release, verifies it against the published
 * SHA-256 checksums, keeps the previous binary as .bak and restores it if
 * installation or final verification fails.
 */
class YtDlpUpdater(
    private val toolsDir: File,
    private val fetchText: (String) -> String = { url -> URI(url).toURL().openStream().bufferedReader().use { it.readText() } },
    private val fetchBytes: (String) -> ByteArray = { url -> URI(url).toURL().openStream().use { it.readBytes() } },
    private val osName: String = System.getProperty("os.name"),
    private val logger: DownloadLogger? = null,
) {
    fun binaryName(): String =
        if (osName.lowercase().contains("win")) "yt-dlp.exe" else "yt-dlp"

    suspend fun update(): UpdateResult = withContext(Dispatchers.IO) {
        val name = binaryName()
        val base = "https://github.com/yt-dlp/yt-dlp/releases/latest/download"
        val target = File(toolsDir, name)
        val backup = File(toolsDir, "$name.bak")
        val temp = File(toolsDir, "$name.tmp")
        var backedUp = false
        try {
            val sums = fetchText("$base/SHA2-256SUMS")
            val expected = parseChecksum(sums, name)
                ?: return@withContext UpdateResult(false, "Could not find the yt-dlp checksum.")
            val bytes = fetchBytes("$base/$name")
            val actual = sha256Hex(bytes)
            if (!actual.equals(expected, ignoreCase = true)) {
                logger?.log("system", "ERROR", "yt-dlp update checksum mismatch")
                return@withContext UpdateResult(false, "Downloaded yt-dlp failed checksum verification.")
            }
            toolsDir.mkdirs()
            temp.writeBytes(bytes)
            if (!osName.lowercase().contains("win")) temp.setExecutable(true)
            if (target.exists()) {
                backup.delete()
                target.copyTo(backup, overwrite = true)
                backedUp = true
            }
            try {
                Files.move(
                    temp.toPath(), target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: Exception) {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            if (!sha256Hex(target.readBytes()).equals(expected, ignoreCase = true)) {
                restore(target, backup, backedUp)
                return@withContext UpdateResult(false, "Updated yt-dlp failed final verification; previous version restored.")
            }
            logger?.log("system", "INFO", "yt-dlp updated and verified")
            UpdateResult(true, "yt-dlp updated and verified.")
        } catch (e: Exception) {
            temp.delete()
            restore(target, backup, backedUp)
            val message = "Could not update yt-dlp: ${e.message ?: e.javaClass.simpleName}"
            logger?.log("system", "ERROR", message)
            UpdateResult(false, message)
        }
    }

    private fun restore(target: File, backup: File, backedUp: Boolean) {
        if (backedUp && backup.exists()) {
            runCatching {
                Files.move(backup.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        }
    }

    companion object {
        fun parseChecksum(sumsText: String, binaryName: String): String? =
            sumsText.lineSequence().firstNotNullOfOrNull { line ->
                val parts = line.trim().split(Regex("""\s+"""), limit = 2)
                if (parts.size != 2) return@firstNotNullOfOrNull null
                val hash = parts[0].lowercase()
                val name = parts[1].trim().removePrefix("*")
                if (name == binaryName && hash.matches(Regex("[0-9a-f]{64}"))) hash else null
            }

        fun sha256Hex(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256")
                .digest(bytes)
                .joinToString("") { "%02x".format(it) }
    }
}
