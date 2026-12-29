package com.umairdevus.pakgrab.data.engine

import java.net.URI

/**
 * Validates a URL before it is handed to the download engine.
 *
 * Rules (all must pass):
 * 1. Scheme must be http or https.
 * 2. Host must be non-empty.
 * 3. URL must not contain shell expansion/control characters:
 *    | ; ` $ ( ) < > ! \n \r
 *
 * Query separators (`&`) and fragments (`#`) are valid URL syntax and are
 * accepted. URLs are passed as separate process arguments, never through a
 * shell, so these characters are not interpreted.
 */
object UrlValidator {

    // Defence in depth: characters that are dangerous in a shell context or
    // inject line breaks. URLs never reach a shell, but reject them anyway.
    private val SHELL_METACHARACTERS = Regex("""[|;`$()<>!\r\n]""")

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
