package com.umairdevus.pakgrab.data.engine

import com.umairdevus.pakgrab.data.log.SecretRedactor

enum class DownloadErrorKind {
    VPN_OR_BLOCKED,
    DRM_PROTECTED,
    YOUTUBE_AUTH_REQUIRED,
    COOKIES_INVALID,
    PRECONDITION_FAILED,
    RATE_LIMITED,
    BAD_REQUEST,
    QUALITY_UNAVAILABLE,
    NETWORK,
    UNKNOWN,
}

/**
 * Classifies yt-dlp/YouTube failures separately (sign-in required, invalid
 * cookies, HTTP 429 rate limit, HTTP 400 bad request, YouTube precondition
 * check failure) and returns plain-language messages.
 */
object DownloadErrorMessages {

    const val MESSAGE_VPN_BLOCK = "This site may be blocking your VPN. Try changing VPN server or use split tunneling to exclude PakGrab."
    const val MESSAGE_VPN_ACTIVE =
        "Your VPN appears to be active and this site blocked the connection. Try changing VPN server or use split tunneling to exclude PakGrab."
    const val MESSAGE_BLOCKED =
        "This site blocked the connection. Check your network and try again; if you are on a VPN, try another VPN server or split tunneling to exclude PakGrab."
    const val MESSAGE_NETWORK =
        "Network problem. Check your internet connection and press Retry. Partial files are kept so the download can resume."
    const val MESSAGE_DRM = "This video is DRM-protected. PakGrab cannot download it."
    const val MESSAGE_YOUTUBE_AUTH =
        "YouTube requires a signed-in session for this video. Open Settings → YouTube Authentication, import a Netscape cookies.txt exported from your own signed-in browser, then press Retry."
    const val MESSAGE_YOUTUBE_AUTH_VPN =
        "YouTube is asking for a signed-in session (bot check). Your VPN appears to be active, which often triggers this. Try another VPN server or split tunneling to exclude PakGrab, and/or import a fresh cookies.txt in Settings → YouTube Authentication, then press Retry."
    const val MESSAGE_COOKIES_INVALID =
        "The saved YouTube cookies are invalid or expired. Import a fresh cookies.txt in Settings → YouTube Authentication, then Retry."
    const val MESSAGE_PRECONDITION =
        "YouTube's precondition check failed, often because the downloader is outdated or request cookies are missing/invalid. Update yt-dlp in Settings, import fresh YouTube cookies if needed, wait a few minutes after any HTTP 429/400 warning, then Retry once."
    const val MESSAGE_RATE_LIMITED =
        "YouTube is rate-limiting requests (HTTP 429 Too Many Requests). Wait a few minutes before trying again and do not retry repeatedly. Adding your own YouTube cookies in Settings may reduce rate limits."
    const val MESSAGE_BAD_REQUEST =
        "YouTube rejected the request (HTTP 400 Bad Request). Update yt-dlp in Settings, import fresh YouTube cookies, and try again once."
    const val MESSAGE_QUALITY_UNAVAILABLE =
        "The selected quality is not available for this video. Open the link again and choose another quality or Best available."

    fun classify(raw: String): DownloadErrorKind {
        val lower = raw.lowercase().replace('’', '\'')
        return when {
            lower.contains("403") || lower.contains("blocked") || lower.contains("geo") ->
                DownloadErrorKind.VPN_OR_BLOCKED
            lower.contains("drm") || lower.contains("encrypted") ->
                DownloadErrorKind.DRM_PROTECTED
            lower.contains("requested format is not available") ||
                lower.contains("requested format not available") ||
                lower.contains("format is not available") ->
                DownloadErrorKind.QUALITY_UNAVAILABLE
            // Rotated/expired cookies also produce the generic "Sign in to
            // confirm you're not a bot" line, so detect the cookie cause first.
            lower.contains("cookies are no longer valid") ||
                lower.contains("cookies have likely been rotated") ||
                lower.contains("does not look like a netscape format cookies file") ||
                lower.contains("invalid cookies") ||
                lower.contains("expired cookies") ||
                lower.contains("cookie has expired") ||
                (lower.contains("cookie") && (lower.contains("expired") || lower.contains("invalid"))) ->
                DownloadErrorKind.COOKIES_INVALID
            lower.contains("sign in to confirm") ||
                lower.contains("use --cookies") ||
                lower.contains("--cookies-from-browser") ->
                DownloadErrorKind.YOUTUBE_AUTH_REQUIRED
            lower.contains("precondition check failed") ->
                DownloadErrorKind.PRECONDITION_FAILED
            lower.contains("http error 429") ||
                lower.contains("too many requests") ||
                lower.contains("rate limit") ||
                lower.contains("rate-limit") ->
                DownloadErrorKind.RATE_LIMITED
            lower.contains("http error 400") ||
                lower.contains("400: bad request") ||
                lower.contains("bad request") ->
                DownloadErrorKind.BAD_REQUEST
            lower.contains("timed out") || lower.contains("timeout") ||
                lower.contains("unable to connect") || lower.contains("connection") ||
                lower.contains("network") || lower.contains("name resolution") ||
                lower.contains("temporary failure") || lower.contains("no route to host") ||
                lower.contains("remote end closed connection") ||
                lower.contains("failed to establish a new connection") ||
                lower.contains("name or service not known") ||
                lower.contains("nodename nor servname") ||
                lower.contains("no address associated with hostname") ||
                lower.contains("eof occurred") ||
                lower.contains("remote disconnected") ||
                Regex("""http error 5\d\d""").containsMatchIn(lower) ->
                DownloadErrorKind.NETWORK
            else -> DownloadErrorKind.UNKNOWN
        }
    }

    /**
     * Backwards-compatible helper: keeps the "vpn_block"/"drm_protected"
     * sentinels used by existing UI/test code, returns a plain-language message
     * for the newer YouTube categories, and the original text otherwise.
     */
    fun code(raw: String): String = when (classify(raw)) {
        DownloadErrorKind.VPN_OR_BLOCKED -> "vpn_block"
        DownloadErrorKind.DRM_PROTECTED -> "drm_protected"
        DownloadErrorKind.YOUTUBE_AUTH_REQUIRED -> MESSAGE_YOUTUBE_AUTH
        DownloadErrorKind.COOKIES_INVALID -> MESSAGE_COOKIES_INVALID
        DownloadErrorKind.PRECONDITION_FAILED -> MESSAGE_PRECONDITION
        DownloadErrorKind.RATE_LIMITED -> MESSAGE_RATE_LIMITED
        DownloadErrorKind.BAD_REQUEST -> MESSAGE_BAD_REQUEST
        DownloadErrorKind.QUALITY_UNAVAILABLE -> MESSAGE_QUALITY_UNAVAILABLE
        DownloadErrorKind.NETWORK -> raw
        DownloadErrorKind.UNKNOWN -> raw
    }

    /**
     * Fully user-facing message, resolving the legacy sentinels and redacting
     * secrets. When [vpnActive] is true, blocked-connection messages say a VPN
     * appears active and suggest another server or split tunneling.
     */
    fun userMessage(raw: String, vpnActive: Boolean? = null): String {
        val safe = SecretRedactor.redact(raw)
        return when (classify(safe)) {
            DownloadErrorKind.VPN_OR_BLOCKED -> when (vpnActive) {
                true -> MESSAGE_VPN_ACTIVE
                false -> MESSAGE_BLOCKED
                null -> MESSAGE_VPN_BLOCK
            }
            DownloadErrorKind.DRM_PROTECTED -> MESSAGE_DRM
            DownloadErrorKind.NETWORK -> MESSAGE_NETWORK
            DownloadErrorKind.YOUTUBE_AUTH_REQUIRED ->
                if (vpnActive == true) MESSAGE_YOUTUBE_AUTH_VPN else MESSAGE_YOUTUBE_AUTH
            else -> code(safe)
        }
    }
}
