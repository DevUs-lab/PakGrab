package com.umairdevus.pakgrab.data.engine

import java.net.URI

/**
 * Classifies links by the extension of the URL path. Direct file links
 * (archives, documents, installers, disk images, media files, ...) skip the
 * yt-dlp metadata fetch and are downloaded with the generic extractor.
 */
object DirectFileDetector {

    private val FILE_EXTENSIONS = setOf(
        // Archives and packages
        "zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz", "zst", "iso", "img",
        "dmg", "apk", "xapk", "apks", "ipa", "exe", "msi", "msix", "appx", "deb",
        "rpm", "pkg", "xpi", "crx", "jar", "bin", "ova", "vmdk",
        // Documents and data
        "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp",
        "txt", "csv", "tsv", "rtf", "epub", "mobi", "json", "xml", "sql", "db",
        "sqlite",
        // Audio and video files
        "mp3", "m4a", "aac", "wav", "flac", "ogg", "opus", "wma", "mp4", "m4v",
        "mkv", "webm", "avi", "mov", "wmv", "flv", "3gp", "mpg", "mpeg",
        // Images and fonts
        "jpg", "jpeg", "png", "gif", "webp", "bmp", "svg", "ico", "tif", "tiff",
        "psd", "ttf", "otf", "woff", "woff2",
    )

    /** Lower-case extension of the URL's last path segment, or null. */
    fun fileExtension(url: String): String? {
        val name = fileNameFromUrl(url) ?: return null
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot == name.length - 1) return null
        return name.substring(dot + 1).lowercase()
    }

    /** True when the URL path ends with a known direct-file extension. */
    fun isDirectFileUrl(url: String): Boolean =
        fileExtension(url)?.let { it in FILE_EXTENSIONS } ?: false

    /** Decoded last path segment, or null for empty/traversal segments. */
    fun fileNameFromUrl(url: String): String? {
        val path = runCatching { URI(url.trim()).path }.getOrNull() ?: return null
        val name = path.substringAfterLast('/').trim()
        if (name.isEmpty() || name == "." || name == "..") return null
        return name
    }
}
