package com.umairdevus.pakgrab.util

import java.net.URI

/**
 * Validates user/extension supplied links and removes private tokens from
 * URLs before they are written to logs.
 */
object UrlValidator {

    private val URL_REGEX = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)

    private val SENSITIVE_QUERY_KEYS = setOf(
        "token", "access_token", "auth", "authorization", "sig", "signature",
        "key", "api_key", "apikey", "expires", "expire", "password", "session",
        "sessionid", "hdnts", "hdnea", "hash", "secret",
    )

    /** Returns the trimmed URL or throws [IllegalArgumentException]. */
    fun validate(raw: String): String {
        val trimmed = raw.trim()
        require(trimmed.isNotEmpty()) { "Please enter a video link." }
        require(trimmed.length <= 2048) { "This link is too long." }
        require(trimmed.none { it.isWhitespace() || it.isISOControl() }) {
            "This doesn't look like a valid link."
        }
        val uri = runCatching { URI(trimmed) }.getOrNull()
            ?: throw IllegalArgumentException("This doesn't look like a valid link.")
        val scheme = uri.scheme?.lowercase()
        require(scheme == "http" || scheme == "https") {
            "Only http and https links are supported."
        }
        require(!uri.host.isNullOrBlank()) { "This doesn't look like a valid link." }
        return trimmed
    }

    /** Finds the first http(s) URL inside arbitrary text (clipboard, drag-drop). */
    fun firstUrl(text: String): String? =
        URL_REGEX.findAll(text)
            .map { it.value.trimEnd('.', ',', ')', ']', '}', '>', ';', '"', '\'') }
            .firstOrNull { runCatching { validate(it) }.isSuccess }

    fun host(url: String): String =
        runCatching { URI(url).host }.getOrNull()?.removePrefix("www.")?.ifBlank { null } ?: "video"

    /**
     * Hides credentials, drops the fragment and replaces sensitive query
     * parameter values with REDACTED.
     */
    fun redactUrl(raw: String): String {
        val uri = runCatching { URI(raw.trim()) }.getOrNull() ?: return "REDACTED_URL"
        if (uri.scheme == null || uri.host == null) return "REDACTED_URL"
        val query = uri.rawQuery?.let { q ->
            q.split('&').joinToString("&") { part ->
                val eq = part.indexOf('=')
                if (eq <= 0) return@joinToString part
                val key = part.substring(0, eq)
                if (key.lowercase() in SENSITIVE_QUERY_KEYS) "$key=REDACTED" else part
            }
        }
        return buildString {
            append(uri.scheme).append("://").append(uri.host)
            if (uri.port != -1) append(':').append(uri.port)
            if (!uri.rawPath.isNullOrEmpty()) append(uri.rawPath)
            if (!query.isNullOrEmpty()) append('?').append(query)
        }
    }

    fun redactUrlsInText(text: String): String =
        URL_REGEX.replace(text) { match -> redactUrl(match.value) }
}
