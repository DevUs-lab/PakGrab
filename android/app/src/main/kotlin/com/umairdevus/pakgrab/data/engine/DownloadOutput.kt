package com.umairdevus.pakgrab.data.engine

import java.io.File

/** Helpers for finishing and publishing downloaded files. */
object DownloadOutput {

    /** Returns a non-existing file in [dir] for [baseName].[extension]. */
    fun uniqueFile(dir: File, baseName: String, extension: String): File {
        val safeBase = baseName.ifBlank { "download" }
        val safeExt = extension.trimStart('.')
        fun nameFor(index: Int): String = when {
            index == 0 -> if (safeExt.isBlank()) safeBase else "$safeBase.$safeExt"
            safeExt.isBlank() -> "$safeBase ($index)"
            else -> "$safeBase ($index).$safeExt"
        }
        var candidate = File(dir, nameFor(0))
        var index = 1
        while (candidate.exists()) {
            candidate = File(dir, nameFor(index))
            index++
        }
        return candidate
    }

    /**
     * Base name for finalizing a produced file. Titles that already end with
     * the produced extension (for example a direct file named "archive.zip")
     * drop the duplicate suffix so [uniqueFile] does not create "archive.zip.zip".
     */
    fun baseNameFor(title: String, extension: String): String {
        val safe = FilenameSanitizer.sanitize(title)
        val ext = extension.trimStart('.')
        if (ext.isNotEmpty() && safe.endsWith(".$ext", ignoreCase = true)) {
            return safe.dropLast(ext.length + 1).ifBlank { safe }
        }
        return safe
    }

    /**
     * Extension to save a produced file with. yt-dlp's generic extractor can
     * fall back to "unknown_video" for direct links; use the URL path
     * extension in that case so a PDF stays a PDF.
     */
    fun resolveExtension(producedExtension: String, formatId: String, url: String): String {
        val produced = producedExtension.trim().trimStart('.').lowercase()
        if (produced.isNotEmpty() && produced != "unknown_video") return produced
        if (DownloadFormat.isDirectFile(formatId)) {
            return DirectFileDetector.fileExtension(url) ?: "bin"
        }
        return produced.ifEmpty { if (DownloadFormat.isAudioOnly(formatId)) "mp3" else "mp4" }
    }

    fun mimeTypeFor(fileName: String): String = when (fileName.substringAfterLast('.', "").lowercase()) {
        "mp4" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "mov" -> "video/quicktime"
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "opus" -> "audio/ogg"
        "wav" -> "audio/wav"
        else -> "application/octet-stream"
    }
}
