package com.umairdevus.pakgrab.data

import java.io.File

/**
 * All user-writable locations used by the desktop app. Tests pass a temp
 * directory instead of the real user profile.
 */
data class AppPaths(val root: File) {
    val settingsFile: File get() = File(root, "settings.json")
    val historyFile: File get() = File(root, "history.json")
    val logsDir: File get() = File(root, "logs")
    val toolsDir: File get() = File(root, "tools")
    val authDir: File get() = File(root, "auth")
    val cookiesFile: File get() = File(authDir, "cookies.txt")
    val defaultDownloadDir: File
        get() {
            val home = File(System.getProperty("user.home"), "Downloads")
            return File(home, "PakGrab")
        }

    companion object {
        fun default(): AppPaths {
            val os = System.getProperty("os.name").lowercase()
            val home = File(System.getProperty("user.home"))
            val root = when {
                os.contains("win") -> {
                    val appData = System.getenv("APPDATA")?.takeIf { it.isNotBlank() }
                    File(appData ?: File(home, "AppData/Roaming").path, "PakGrab")
                }
                os.contains("mac") -> File(home, "Library/Application Support/PakGrab")
                else -> {
                    val xdg = System.getenv("XDG_CONFIG_HOME")?.takeIf { it.isNotBlank() }
                    if (xdg != null) File(xdg, "pakgrab") else File(home, ".config/pakgrab")
                }
            }
            return AppPaths(root)
        }
    }
}
