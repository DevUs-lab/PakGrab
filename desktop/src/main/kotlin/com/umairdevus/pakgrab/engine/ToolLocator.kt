package com.umairdevus.pakgrab.engine

import com.umairdevus.pakgrab.data.AppPaths
import java.io.File

enum class Tool(val baseName: String) {
    YT_DLP("yt-dlp"),
    FFMPEG("ffmpeg"),
    DENO("deno"),
}

/**
 * Finds bundled tools (resources/tools, app dir) first, then the system PATH.
 * The user-updated copy in the app data folder takes priority over bundled
 * files, so yt-dlp updates take effect without reinstalling PakGrab.
 */
class ToolLocator(
    private val searchDirs: List<File>,
    private val pathEnv: String = System.getenv("PATH") ?: "",
    private val windows: Boolean = System.getProperty("os.name").lowercase().contains("win"),
) {

    fun executableName(baseName: String): String =
        if (windows && !baseName.endsWith(".exe", ignoreCase = true)) "$baseName.exe" else baseName

    fun find(tool: Tool): File? {
        val name = executableName(tool.baseName)
        for (dir in searchDirs) {
            val candidate = File(dir, name)
            if (candidate.isFile && isExecutable(candidate)) return candidate
        }
        for (entry in pathEnv.split(File.pathSeparatorChar)) {
            if (entry.isBlank()) continue
            val candidate = File(entry, name)
            if (candidate.isFile && isExecutable(candidate)) return candidate
        }
        return null
    }

    fun findYtDlp(overridePath: String): File? {
        val trimmed = overridePath.trim()
        if (trimmed.isNotEmpty()) {
            val direct = File(trimmed)
            if (direct.isFile) return direct
            val inDir = File(direct, executableName(Tool.YT_DLP.baseName))
            if (inDir.isFile) return inDir
        }
        return find(Tool.YT_DLP)
    }

    /** Builds environment additions so yt-dlp can find bundled ffmpeg/deno. */
    fun toolEnvironment(toolFiles: List<File?>): Map<String, String> {
        val dirs = toolFiles.mapNotNull { it?.absoluteFile?.parentFile }.distinct()
        if (dirs.isEmpty()) return emptyMap()
        val pathKey = System.getenv().keys.firstOrNull { it.equals("PATH", ignoreCase = true) } ?: "PATH"
        val existing = System.getenv()[pathKey].orEmpty()
        val prefix = dirs.joinToString(File.pathSeparator) { it.absolutePath }
        val value = if (existing.isBlank()) prefix else prefix + File.pathSeparator + existing
        return mapOf(pathKey to value)
    }

    private fun isExecutable(file: File): Boolean =
        if (windows) true else file.canExecute()

    companion object {
        fun default(paths: AppPaths, overrideDirs: List<File> = emptyList()): ToolLocator {
            val dirs = mutableListOf<File>()
            dirs += File(paths.toolsDir.path)
            System.getenv("PAKGRAB_TOOLS_DIR")?.takeIf { it.isNotBlank() }?.let { dirs += File(it) }
            overrideDirs.forEach { dirs += it }
            System.getProperty("compose.application.resources.dir")?.let {
                dirs += File(it, "tools")
            }
            System.getProperty("pakgrab.tools.dir")?.let { dirs += File(it) }
            val cwd = File(System.getProperty("user.dir") ?: ".")
            dirs += File(cwd, "resources/common/tools")
            dirs += File(cwd, "resources/tools")
            dirs += File(cwd, "tools")
            runCatching {
                ProcessHandle.current().info().command().orElse(null)?.let { exe ->
                    val exeDir = File(exe).parentFile
                    if (exeDir != null) dirs += File(exeDir, "tools")
                }
            }
            return ToolLocator(dirs.distinct())
        }
    }
}
