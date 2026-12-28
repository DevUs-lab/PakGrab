package com.umairdevus.pakgrab.util

enum class ErrorKind { VPN_OR_BLOCKED, DRM_PROTECTED, NETWORK, TOOL_MISSING, INVALID_URL, UNKNOWN }

/** Turns raw engine output into plain-language messages for the UI. */
object ErrorMessages {

    fun classify(raw: String): ErrorKind {
        val lower = raw.lowercase()
        return when {
            lower.contains("drm") || lower.contains("encrypted") -> ErrorKind.DRM_PROTECTED
            lower.contains("yt-dlp not found") || lower.contains("ffmpeg not found") ->
                ErrorKind.TOOL_MISSING
            lower.contains("doesn't look like a valid link") || lower.contains("only http and https") ->
                ErrorKind.INVALID_URL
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

    fun friendly(raw: String): String = when (classify(raw)) {
        ErrorKind.VPN_OR_BLOCKED ->
            "This site may be blocking your connection or VPN. Try another VPN server or use split tunneling to exclude PakGrab."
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
