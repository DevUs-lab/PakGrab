package com.umairdevus.pakgrab.native

import com.umairdevus.pakgrab.engine.DirectFileDetector
import com.umairdevus.pakgrab.model.DownloadMode
import com.umairdevus.pakgrab.util.FilenameSanitizer
import com.umairdevus.pakgrab.util.UrlValidator
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** A validated download request coming from the browser extension. */
data class BridgeDownloadRequest(
    val url: String,
    val mode: DownloadMode,
    val referrer: String? = null,
    val filename: String? = null,
)

/**
 * Shared validation for download messages on both the native-messaging side
 * and the loopback bridge. Extension input is untrusted until validated here.
 */
object BridgeProtocol {

    class InvalidRequest(message: String) : Exception(message)

    /**
     * Parses `{url, mode?, referrer?, filename?}`. Missing mode means video
     * (old extension versions keep working); `auto` picks file for direct
     * file links and video otherwise.
     */
    fun parseDownload(obj: JsonObject): Result<BridgeDownloadRequest> = runCatching {
        val rawUrl = obj.str("url")?.takeIf { it.isNotBlank() }
            ?: throw InvalidRequest("No link was received.")
        val url = try {
            UrlValidator.validate(rawUrl)
        } catch (_: IllegalArgumentException) {
            throw InvalidRequest("Please share a valid video or file link.")
        }
        val mode = parseMode(obj.str("mode"), url)
        val referrer = parseReferrer(obj.str("referrer"))
        val filename = parseFilename(obj.str("filename"))
        BridgeDownloadRequest(url = url, mode = mode, referrer = referrer, filename = filename)
    }

    fun parseMode(raw: String?, url: String): DownloadMode =
        when (raw?.trim()?.lowercase().orEmpty()) {
            "", "video" -> DownloadMode.MP4
            "file" -> DownloadMode.FILE
            "auto" -> if (DirectFileDetector.isDirectFileUrl(url)) DownloadMode.FILE else DownloadMode.MP4
            else -> throw InvalidRequest("Unsupported download mode.")
        }

    fun modeToken(mode: DownloadMode): String =
        if (mode == DownloadMode.FILE) "file" else "video"

    fun parseReferrer(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        return try {
            UrlValidator.validate(trimmed)
        } catch (_: IllegalArgumentException) {
            throw InvalidRequest("The referrer link is not valid.")
        }
    }

    fun parseFilename(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        if (trimmed == "." || trimmed == ".." ||
            trimmed.any { it == '/' || it == '\\' || it.isISOControl() }
        ) {
            throw InvalidRequest("The filename is not valid.")
        }
        return FilenameSanitizer.sanitize(trimmed)
    }

    fun errorResponse(error: Throwable): BridgeResponse =
        BridgeResponse("error", error.message ?: "Could not read the download request.")

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull
}
