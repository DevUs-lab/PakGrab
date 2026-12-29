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
