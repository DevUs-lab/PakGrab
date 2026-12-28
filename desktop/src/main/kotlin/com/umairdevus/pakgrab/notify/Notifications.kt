package com.umairdevus.pakgrab.notify

import com.umairdevus.pakgrab.model.DownloadRecord
import com.umairdevus.pakgrab.model.DownloadStatus
import com.umairdevus.pakgrab.util.ErrorMessages
import java.awt.Color
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.image.BufferedImage

fun interface DesktopNotifier {
    fun notify(title: String, message: String)
}

/** Shows native OS notifications through the system tray where supported. */
class SystemTrayNotifier : DesktopNotifier, AutoCloseable {
    private var trayIcon: TrayIcon? = null

    @Synchronized
    private fun ensureIcon(): TrayIcon? {
        if (!SystemTray.isSupported()) return null
        trayIcon?.let { return it }
        val image = BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB)
        val graphics = image.createGraphics()
        graphics.color = Color(0x1A, 0x7A, 0x4A)
        graphics.fillRoundRect(0, 0, 16, 16, 5, 5)
        graphics.color = Color.WHITE
        graphics.fillRect(7, 3, 2, 6)
        graphics.fillPolygon(intArrayOf(4, 8, 12), intArrayOf(8, 12, 8), 3)
        graphics.dispose()
        val icon = TrayIcon(image, "PakGrab").apply { isImageAutoSize = true }
        runCatching { SystemTray.getSystemTray().add(icon) }
        trayIcon = icon
        return icon
    }

    override fun notify(title: String, message: String) {
        runCatching {
            val icon = ensureIcon() ?: return
            icon.displayMessage(title, message, TrayIcon.MessageType.INFO)
        }
    }

    @Synchronized
    override fun close() {
        trayIcon?.let { icon -> runCatching { SystemTray.getSystemTray().remove(icon) } }
        trayIcon = null
    }
}

/**
 * Watches status changes in the download list and calls [notifier] when an
 * existing download finishes or fails. The first snapshot only records state,
 * so old history is never announced on startup.
 */
class DownloadNotifier(
    private val notifier: (title: String, message: String) -> Unit,
    private val enabled: () -> Boolean = { true },
) {
    private var previous: Map<String, DownloadStatus> = emptyMap()

    fun onRecords(records: List<DownloadRecord>) {
        val current = records.associate { it.id to it.status }
        if (enabled()) {
            for (record in records) {
                val before = previous[record.id] ?: continue
                if (before == record.status) continue
                when (record.status) {
                    DownloadStatus.COMPLETED -> notifier(
                        "Download complete",
                        record.title.ifBlank { "Your file is ready." },
                    )
                    DownloadStatus.FAILED -> notifier(
                        "Download failed",
                        ErrorMessages.friendly(record.errorMessage.orEmpty()),
                    )
                    else -> Unit
                }
            }
        }
        previous = current
    }
}
