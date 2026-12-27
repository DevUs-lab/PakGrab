package com.umairdevus.pakgrab.data.engine

import java.net.URI

/**
 * Validates a URL before it is handed to the download engine.
 *
 * Rules (all must pass):
 * 1. Scheme must be http or https.
 * 2. Host must be non-empty.
 * 3. URL must not contain shell metacharacters: | & ; ` $ ( ) < > ! # \n \r
 *
 * None of these rules are bypassed; this class is the single gating point.
 */
object UrlValidator {

    // Characters that are dangerous in a shell context.
    // We reject them even though we never shell-expand URLs — defence in depth.
    private val SHELL_METACHARACTERS = Regex("""[|&;`$()<>!\r\n]""")

    /**
     * Returns `true` if [url] is a safe, well-formed http/https URL.
     */
    fun isValid(url: String): Boolean {
        if (SHELL_METACHARACTERS.containsMatchIn(url)) return false
        return try {
            val uri = URI(url)
            val scheme = uri.scheme?.lowercase() ?: return false
            if (scheme != "http" && scheme != "https") return false
            val host = uri.host ?: return false
            host.isNotEmpty()
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Throws [IllegalArgumentException] with a plain-language message if
     * [url] does not pass validation.  Returns the original [url] unchanged
     * when it is valid, so callers can write `val safe = validate(raw)`.
     */
    fun validate(url: String): String {
        require(isValid(url)) {
            when {
                SHELL_METACHARACTERS.containsMatchIn(url) ->
                    "URL contains characters that are not allowed."
                !url.startsWith("http://", ignoreCase = true) &&
                        !url.startsWith("https://", ignoreCase = true) ->
                    "Only http and https URLs are supported."
                else -> "The URL is not valid. Check it and try again."
            }
        }
        return url
    }
}
