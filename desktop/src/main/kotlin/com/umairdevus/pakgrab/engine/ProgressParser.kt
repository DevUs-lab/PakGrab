package com.umairdevus.pakgrab.engine

import kotlin.math.roundToLong

data class ProgressUpdate(
    val percent: Double? = null,
    val speedBytesPerSec: Long? = null,
    val etaSeconds: Long? = null,
)

data class ParsedYtDlpLine(
    val progress: ProgressUpdate? = null,
    val destination: String? = null,
    val finalPath: String? = null,
)

/** Parses the human-readable progress lines printed by yt-dlp --newline. */
object ProgressParser {

    private val percentRegex = Regex("""\[download]\s+(\d+(?:\.\d+)?)%""")
    private val speedRegex = Regex("""\bat\s+([\d.]+)\s*([KMGTP]?i?B)/s""", RegexOption.IGNORE_CASE)
    private val etaRegex = Regex("""\bETA\s+(\d+):(\d{2})(?::(\d{2}))?""")
    private val destinationRegex = Regex("""^\[download]\s+Destination:\s*(.+)$""")
    private val mergerRegex = Regex("""^\[Merger]\s+Merging formats into\s+"(.+)"$""")

    fun parse(line: String): ParsedYtDlpLine {
        val trimmed = line.trim()
        if (trimmed.startsWith(YtDlpArguments.FILE_MARKER)) {
            val path = trimmed.removePrefix(YtDlpArguments.FILE_MARKER).trim()
            return ParsedYtDlpLine(finalPath = path.takeIf { it.isNotEmpty() })
        }
        destinationRegex.find(trimmed)?.let { match ->
            return ParsedYtDlpLine(destination = match.groupValues[1].trim())
        }
        mergerRegex.find(trimmed)?.let { match ->
            return ParsedYtDlpLine(destination = match.groupValues[1].trim())
        }
        val percentMatch = percentRegex.find(trimmed) ?: return ParsedYtDlpLine()
        val percent = percentMatch.groupValues[1].toDoubleOrNull()
        val speed = speedRegex.find(trimmed)?.let { m ->
            parseBytesPerSecond(m.groupValues[1].toDoubleOrNull() ?: return@let null, m.groupValues[2])
        }
        val eta = etaRegex.find(trimmed)?.let { m ->
            val a = m.groupValues[1].toLongOrNull() ?: return@let null
            val b = m.groupValues[2].toLongOrNull() ?: return@let null
            val c = m.groupValues[3].toLongOrNull()
            if (c != null) a * 3600 + b * 60 + c else a * 60 + b
        }
        return ParsedYtDlpLine(progress = ProgressUpdate(percent, speed, eta))
    }

    private fun parseBytesPerSecond(value: Double, unit: String): Long {
        val multiplier = when (unit.lowercase()) {
            "kb", "kib" -> 1024.0
            "mb", "mib" -> 1024.0 * 1024.0
            "gb", "gib" -> 1024.0 * 1024.0 * 1024.0
            "tb", "tib" -> 1024.0 * 1024.0 * 1024.0 * 1024.0
            else -> 1.0
        }
        return (value * multiplier).roundToLong()
    }
}
