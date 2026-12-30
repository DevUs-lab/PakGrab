package com.umairdevus.pakgrab.util

enum class ErrorKind {
    YOUTUBE_AUTH_REQUIRED,
    RATE_LIMITED,
    BAD_REQUEST,
    QUALITY_UNAVAILABLE,
    COOKIES_INVALID,
    BROWSER_PROFILE_UNAVAILABLE,
    BROWSER_DB_LOCKED,
    BROWSER_COOKIE_ERROR,
    VPN_OR_BLOCKED,
    DRM_PROTECTED,
    NETWORK,
    TOOL_MISSING,
    INVALID_URL,
    UNKNOWN,
}

/** Turns raw engine output into plain-language messages for the UI. */
object ErrorMessages {

    fun classify(raw: String): ErrorKind {
        val lower = raw.lowercase().replace('’', '\'')
        return when {
            lower.contains("drm") || lower.contains("encrypted") -> ErrorKind.DRM_PROTECTED
            lower.contains("yt-dlp not found") || lower.contains("ffmpeg not found") ->
                ErrorKind.TOOL_MISSING
            lower.contains("doesn't look like a valid link") || lower.contains("only http and https") ->
                ErrorKind.INVALID_URL
            lower.contains("could not copy") && lower.contains("cookie") ||
                lower.contains("database is locked") ||
                lower.contains("cookie database") && lower.contains("locked") ||
                lower.contains("cookies database") && lower.contains("locked") ->
                ErrorKind.BROWSER_DB_LOCKED
            lower.contains("could not find") && lower.contains("cookies database") ||
                lower.contains("could not find") && lower.contains("cookie database") ||
                lower.contains("profile") && (lower.contains("not found") || lower.contains("does not exist") || lower.contains("unavailable")) ->
                ErrorKind.BROWSER_PROFILE_UNAVAILABLE
            lower.contains("failed to decrypt") || lower.contains("dpapi") ||
                lower.contains("app-bound") || lower.contains("permission denied") && lower.contains("cookie") ||
                lower.contains("failed to extract cookies") || lower.contains("could not extract cookies") ||
                lower.contains("failed to load cookies") ->
                ErrorKind.BROWSER_COOKIE_ERROR
            lower.contains("cookies are no longer valid") ||
                lower.contains("does not look like a netscape format cookies file") ||
                lower.contains("invalid cookies") || lower.contains("expired cookies") ||
                lower.contains("cookie has expired") ||
                lower.contains("cookie") && (lower.contains("expired") || lower.contains("invalid")) ->
                ErrorKind.COOKIES_INVALID
            lower.contains("sign in to confirm") ||
                lower.contains("use --cookies-from-browser or --cookies") ->
                ErrorKind.YOUTUBE_AUTH_REQUIRED
            lower.contains("requested format is not available") ||
                lower.contains("requested format not available") ||
                lower.contains("format is not available") ->
                ErrorKind.QUALITY_UNAVAILABLE
            lower.contains("http error 429") || lower.contains("too many requests") ||
                lower.contains("rate limit") || lower.contains("rate-limit") ->
                ErrorKind.RATE_LIMITED
            lower.contains("http error 400") || lower.contains("400: bad request") ||
                lower.contains("bad request") -> ErrorKind.BAD_REQUEST
            lower.contains("403") || lower.contains("forbidden") || lower.contains("blocked") ||
                lower.contains("geo restrict") || lower.contains("not available in your country") ||
                lower.contains("vpn") -> ErrorKind.VPN_OR_BLOCKED
            lower.contains("timed out") || lower.contains("timeout") ||
                lower.contains("unable to connect") || lower.contains("connection") ||
                lower.contains("network") || lower.contains("name resolution") ||
                lower.contains("temporary failure") || lower.contains("no route to host") ->
                ErrorKind.NETWORK
            else -> ErrorKind.UNKNOWN
        }
    }

    fun friendly(
        raw: String,
        youtubeAuthConfigured: Boolean = false,
        vpnActive: Boolean? = null,
    ): String = when (classify(raw)) {
        ErrorKind.YOUTUBE_AUTH_REQUIRED -> when {
            youtubeAuthConfigured ->
                "YouTube rejected the saved authentication. Your cookies may be expired or incomplete. Open Settings > YouTube Authentication to update them, or remove them and sign in again in your browser."
            vpnActive == true ->
                "YouTube is asking for a signed-in session (bot check). Your VPN appears to be active, which often triggers this. Try another VPN server or split tunneling to exclude PakGrab, or add fresh YouTube cookies in Settings > YouTube Authentication, then press Retry."
            else ->
                "YouTube requires a signed-in session for this video. Open Settings > YouTube Authentication to use cookies from Chrome, Edge or Brave, or import a cookies.txt file, then press Retry."
        }
        ErrorKind.RATE_LIMITED ->
            "YouTube is rate-limiting requests (HTTP 429 Too Many Requests). Wait a few minutes before trying again and do not retry repeatedly. If you have not configured YouTube Authentication in Settings, add your own cookies first."
        ErrorKind.BAD_REQUEST ->
            "The site rejected the request (HTTP 400 Bad Request). Try updating yt-dlp or your YouTube cookies in Settings, then retry once."
        ErrorKind.QUALITY_UNAVAILABLE ->
            "The selected quality is not available for this video. Paste the link again and choose another quality or Best available."
        ErrorKind.COOKIES_INVALID ->
            "The saved YouTube cookies are invalid or expired. Import fresh cookies in Settings > YouTube Authentication or remove them, then sign in again in your browser."
        ErrorKind.BROWSER_PROFILE_UNAVAILABLE ->
            "The selected browser profile was not found or has no cookies. Choose another profile in Settings > YouTube Authentication or import a cookies.txt file."
        ErrorKind.BROWSER_DB_LOCKED ->
            "The browser cookie database is locked or could not be copied. Close Chrome/Edge/Brave completely, then retry or re-import your cookies, or import a cookies.txt file instead."
        ErrorKind.BROWSER_COOKIE_ERROR ->
            "The browser cookies could not be read (encryption or permissions). Export cookies.txt from your browser and import it in Settings > YouTube Authentication instead."
        ErrorKind.VPN_OR_BLOCKED -> when (vpnActive) {
            true -> "Your VPN appears to be active and this site blocked the connection. Try another VPN server or exclude PakGrab from the VPN (split tunneling)."
            false -> "This site blocked the connection. Check your network and try again; if you use a VPN, try another VPN server or split tunneling to exclude PakGrab."
            null -> "This site may be blocking your connection or VPN. Try another VPN server or use split tunneling to exclude PakGrab."
        }
        ErrorKind.DRM_PROTECTED ->
            "This video is DRM-protected. PakGrab cannot download protected videos."
        ErrorKind.NETWORK ->
            "Network problem. Check your internet connection and press Retry. Partial files are kept so the download can resume."
        ErrorKind.TOOL_MISSING ->
            "A required tool is missing. Open Settings to check yt-dlp, FFmpeg and Deno."
        ErrorKind.INVALID_URL ->
            "This doesn't look like a valid video link. Please check the link and try again."
        ErrorKind.UNKNOWN ->
            "The download failed. Copy the log for details or press Retry."
    }
}
