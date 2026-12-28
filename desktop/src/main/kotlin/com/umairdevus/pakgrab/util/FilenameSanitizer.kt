package com.umairdevus.pakgrab.util

/** Makes a user/title supplied string safe to use as a single file name. */
object FilenameSanitizer {

    private val ILLEGAL = Regex("""[<>:"/\\|?*\u0000-\u001F]""")
    private val WHITESPACE = Regex("""\s+""")

    fun sanitize(name: String): String {
        var clean = name.replace(ILLEGAL, "_").trim().trimEnd('.', ' ')
        clean = clean.replace(WHITESPACE, " ").take(120).trim().trimEnd('.', ' ')
        if (clean.isBlank() || clean == "." || clean == "..") return "download"
        return clean
    }

    fun isSafeFileName(name: String): Boolean =
        name.isNotBlank() &&
            name != "." &&
            name != ".." &&
            !name.contains('/') &&
            !name.contains('\\') &&
            !ILLEGAL.containsMatchIn(name)
}
