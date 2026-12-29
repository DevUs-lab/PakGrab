package com.umairdevus.pakgrab

import com.umairdevus.pakgrab.data.engine.UrlValidator
import com.umairdevus.pakgrab.data.model.DownloadStatus

/**
 * Pure-JVM logic extracted from [ShareActivity] so it can be unit-tested
 * without an Android emulator.
 *
 * This object handles the decision tree for a shared text string:
 * - null / blank  → [ShareResult.NullUrl]
 * - not a URL     → [ShareResult.NotAUrl]
 * - URL already active in the queue → [ShareResult.AlreadyDownloading]
 * - URL is new and valid → [ShareResult.Valid]
 */
object ShareIntentHandler {

    sealed class ShareResult {
        /** The shared text was null or blank. */
        object NullUrl : ShareResult()

        /** The shared text is not a valid http/https URL. */
        object NotAUrl : ShareResult()

        /**
         * The URL is already being processed.
         * @param status The current [DownloadStatus] of that download.
         */
        data class AlreadyDownloading(val status: DownloadStatus) : ShareResult()

        /** The URL is valid and not already in an active download. */
        data class Valid(val url: String) : ShareResult()
    }

    /**
     * Decides what [ShareResult] applies to [sharedText].
     *
     * @param sharedText  Raw text from the sharing intent (may be null).
     * @param activeStatus  Returns the [DownloadStatus] for [url] if the URL
     *                      is currently QUEUED / DOWNLOADING / PAUSED, or null
     *                      otherwise.  Defaults to always-null (no active
     *                      downloads), which is the right default for tests
     *                      that only care about URL validation.
     */
    fun handle(
        sharedText: String?,
        activeStatus: (url: String) -> DownloadStatus? = { null },
    ): ShareResult {
        if (sharedText.isNullOrBlank()) return ShareResult.NullUrl

        val url = extractUrl(sharedText) ?: return ShareResult.NotAUrl
        if (!UrlValidator.isValid(url)) return ShareResult.NotAUrl

        val status = activeStatus(url)
        if (status != null) return ShareResult.AlreadyDownloading(status)

        return ShareResult.Valid(url)
    }

    private val URL_PATTERN = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)

    /**
     * Extracts the first http/https URL from shared text. Many apps share a
     * title plus a link (e.g. "Title https://..."), so surrounding text and
     * trailing punctuation are stripped.
     */
    private fun extractUrl(sharedText: String): String? {
        val match = URL_PATTERN.find(sharedText.trim())?.value ?: return null
        return match.trimEnd('.', ',', ')', ']', '}', '"', '\'')
    }
}
