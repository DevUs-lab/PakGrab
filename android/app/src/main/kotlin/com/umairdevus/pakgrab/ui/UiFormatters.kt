package com.umairdevus.pakgrab.ui

import com.umairdevus.pakgrab.data.model.DownloadRecord
import com.umairdevus.pakgrab.data.settings.Theme
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale

// ---------------------------------------------------------------------------
// Pure presentation helpers shared by the downloads, history and sheet UI.
// Kept free of Compose/Android types so they are unit-testable on the JVM.
// ---------------------------------------------------------------------------

/**
 * True when a window of [widthDp] dp is wide enough for the tablet two-pane
 * layout (list + detail side by side, navigation rail instead of bottom bar).
 */
internal fun isExpandedWidth(widthDp: Float): Boolean = widthDp > 600f

/**
 * Resolves the stored [Theme] choice against the platform dark-mode setting —
 * the same mapping [com.umairdevus.pakgrab.ui.theme.PakGrabTheme] applies.
 */
internal fun resolvedDarkTheme(theme: Theme, systemInDarkTheme: Boolean): Boolean =
    when (theme) {
        Theme.DARK -> true
        Theme.LIGHT -> false
        Theme.SYSTEM -> systemInDarkTheme
    }

/**
 * Returns the record whose id matches [selectedId] (the two-pane selection),
 * or null when nothing is selected / the record is no longer in the list.
 */
internal fun List<DownloadRecord>.selectedRecord(selectedId: String?): DownloadRecord? =
    selectedId?.let { id -> firstOrNull { it.id == id } }

/** Formats remaining seconds as "1h 05m" / "2m 09s" / "45s". */
internal fun formatEta(seconds: Long): String = when {
    seconds >= 3600 -> "%dh %02dm".format(seconds / 3600, (seconds % 3600) / 60)
    seconds >= 60 -> "%dm %02ds".format(seconds / 60, seconds % 60)
    else -> "${seconds}s"
}

/** Formats download speed as "%.1f MB/s", or an empty string when idle. */
internal fun formatSpeed(bytesPerSec: Long): String =
    if (bytesPerSec > 0) {
        "%.1f MB/s".format(Locale.US, bytesPerSec / 1_000_000.0)
    } else {
        ""
    }

/** Joins speed and ETA into the single progress caption shown under the bar. */
internal fun progressCaption(speedBytesPerSec: Long, etaSeconds: Long?): String =
    listOf(
        formatSpeed(speedBytesPerSec),
        etaSeconds?.let { formatEta(it) } ?: "",
    ).filter { it.isNotBlank() }.joinToString(" · ")

/** Formats bytes as a human-readable string (KB / MB / GB). */
internal fun formatFileSize(bytes: Long): String = when {
    bytes >= 1_000_000_000L -> "%.1f GB".format(Locale.US, bytes / 1_000_000_000.0)
    bytes >= 1_000_000L -> "%.1f MB".format(Locale.US, bytes / 1_000_000.0)
    bytes >= 1_000L -> "%.0f KB".format(Locale.US, bytes / 1_000.0)
    else -> "$bytes B"
}

/**
 * Builds the one-line metadata caption for a history record: format label,
 * completion date (when finished) and on-disk size (when the file survives).
 */
internal fun historyMetadata(format: String, completedAt: Long?, filePath: String): String =
    buildString {
        append(format.uppercase())
        if (completedAt != null) {
            append(" · ")
            append(DateFormat.getDateInstance(DateFormat.SHORT).format(Date(completedAt)))
        }
        val file = if (filePath.isNotBlank()) File(filePath) else null
        if (file != null && file.exists()) {
            append(" · ")
            append(formatFileSize(file.length()))
        }
    }
