package com.umairdevus.pakgrab.data.engine

/**
 * Sanitizes a filename so it is safe to write on Android (ext4/FAT).
 *
 * Stripped characters:
 * - Windows-forbidden: `< > : " / \ | ? *`
 * - ASCII control characters (0x00–0x1F, 0x7F)
 *
 * After stripping, leading/trailing whitespace and dots are trimmed to avoid
 * hidden files and Windows reserved-name edge cases.  An empty result is
 * replaced with "download".
 */
object FilenameSanitizer {

    private val FORBIDDEN = Regex("""[<>:"/\\|?*\x00-\x1F\x7F]""")

    fun sanitize(name: String): String {
        val stripped = FORBIDDEN.replace(name, "").trim().trimEnd('.')
        return stripped.ifEmpty { "download" }
    }
}
