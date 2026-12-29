package com.umairdevus.pakgrab.data.log

/**
 * Removes cookie/authentication values before text is written to logs,
 * stored as an error message, or shown in the UI.
 */
object SecretRedactor {

    private val COOKIE_HEADER = Regex("""(?i)\b(set-cookie|cookie)\s*:\s*[^\r\n]+""")
    private val NAMED_COOKIE_VALUE = Regex(
        """(?i)\b(SAPISID|APISID|SSID|SID|HSID|LOGIN_INFO|SIDCC|VISITOR_INFO1_LIVE|__Secure-[A-Za-z0-9_-]+|__Host-[A-Za-z0-9_-]+)\s*=\s*([^;\s&"']+)""",
    )

    fun redact(text: String): String {
        if (text.isEmpty()) return text
        val withoutHeaders = COOKIE_HEADER.replace(text) { "${it.groupValues[1]}: REDACTED" }
        val withoutNamed = NAMED_COOKIE_VALUE.replace(withoutHeaders) { "${it.groupValues[1]}=REDACTED" }
        return withoutNamed.lineSequence().joinToString("\n") { line ->
            if (looksLikeNetscapeCookieLine(line)) "REDACTED_COOKIE_LINE" else line
        }
    }

    private fun looksLikeNetscapeCookieLine(line: String): Boolean {
        val trimmed = line.trimStart()
        if (trimmed.isEmpty()) return false
        val candidate = trimmed.removePrefix("#HttpOnly_")
        if (candidate.startsWith("#")) return false
        val parts = candidate.split('\t')
        return parts.size >= 7 && parts[0].isNotBlank() && parts[5].isNotBlank()
    }
}
