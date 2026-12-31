package com.umairdevus.pakgrab.engine

import com.umairdevus.pakgrab.auth.YoutubeAuthService
import com.umairdevus.pakgrab.log.DownloadLogger
import com.umairdevus.pakgrab.model.DownloadMode
import com.umairdevus.pakgrab.model.YoutubeAuth
import com.umairdevus.pakgrab.util.SecretRedactor
import com.umairdevus.pakgrab.util.UrlValidator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

data class EngineRequest(
    val downloadId: String,
    val url: String,
    val mode: DownloadMode,
    val formatId: String? = null,
    val outputDir: File,
    val concurrentFragments: Int = 16,
    val referrer: String? = null,
    val suggestedFilename: String? = null,
    val speedLimitBytesPerSec: Long = 0L,
)

interface EngineListener {
    fun onProgress(update: ProgressUpdate)
    fun onFilePath(path: String)
    fun onLogLine(line: String)
    fun onExit(exitCode: Int, errorMessage: String?)
}

interface EngineHandle {
    fun stop()
}

interface DownloadEngine {
    fun start(request: EngineRequest, listener: EngineListener): EngineHandle
}

class YtDlpDownloadEngine(
    private val runner: CommandRunner,
    private val toolLocator: ToolLocator,
    private val logger: DownloadLogger,
    private val ytDlpOverride: () -> String = { "" },
    private val authProvider: () -> YoutubeAuth = { YoutubeAuth() },
    private val cookiesFile: () -> File? = { null },
) : DownloadEngine {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun start(request: EngineRequest, listener: EngineListener): EngineHandle {
        val validatedUrl = runCatching { UrlValidator.validate(request.url) }.getOrNull()
        if (validatedUrl == null) {
            failAsync(request.downloadId, listener, "This doesn't look like a valid link.")
            return NoopHandle
        }
        val ytDlp = toolLocator.findYtDlp(ytDlpOverride())
        if (ytDlp == null) {
            failAsync(
                request.downloadId,
                listener,
                "yt-dlp not found. Open Settings to install or locate yt-dlp.",
            )
            return NoopHandle
        }
        val ffmpeg = toolLocator.find(Tool.FFMPEG)
        val deno = toolLocator.find(Tool.DENO)
        val env = toolLocator.toolEnvironment(listOf(ytDlp, ffmpeg, deno))
        runCatching { if (!request.outputDir.exists()) request.outputDir.mkdirs() }

        val auth = authProvider()
        val authFile = cookiesFile()
        val authArgs = YoutubeAuthService.buildArgs(auth, validatedUrl, authFile)
        val speedLimitKbps = if (request.speedLimitBytesPerSec > 0) {
            ((request.speedLimitBytesPerSec + 1023L) / 1024L)
                .coerceAtMost(Int.MAX_VALUE.toLong())
                .toInt()
        } else {
            0
        }
        val args = YtDlpArguments.buildDownloadArgs(
            url = validatedUrl,
            mode = request.mode,
            outputDir = request.outputDir.absolutePath,
            formatId = request.formatId,
            ffmpegPath = ffmpeg?.absolutePath,
            concurrentFragments = request.concurrentFragments,
            speedLimitKbps = speedLimitKbps,
            authArgs = authArgs,
        )
        val command = listOf(ytDlp.absolutePath) + args
        val tail = ArrayDeque<String>()
        logger.log(request.downloadId, "INFO", "Starting download: ${UrlValidator.redactUrl(validatedUrl)}")
        logger.log(
            request.downloadId,
            "INFO",
            "Tools: yt-dlp=${ytDlp.absolutePath}, ffmpeg=${ffmpeg?.absolutePath ?: "missing"}, deno=${deno?.absolutePath ?: "missing"}",
        )
        if (YoutubeAuthService.isYoutubeUrl(validatedUrl)) {
            logger.log(
                request.downloadId,
                "INFO",
                "YouTube authentication: ${YoutubeAuthService.describeForLog(auth, authFile ?: File(""))}",
            )
        }

        val running = try {
            runner.start(command, env, onLine = { line ->
                synchronized(tail) {
                    tail.addLast(line)
                    while (tail.size > 25) tail.removeFirst()
                }
                logger.log(request.downloadId, "INFO", line)
                listener.onLogLine(line)
                val parsed = ProgressParser.parse(line)
                parsed.finalPath?.let { listener.onFilePath(it) }
                if (parsed.finalPath == null) {
                    parsed.destination?.let { listener.onFilePath(it) }
                }
                parsed.progress?.let { listener.onProgress(it) }
            })
        } catch (e: Exception) {
            failAsync(
                request.downloadId,
                listener,
                "Could not start yt-dlp: ${e.message ?: e.javaClass.simpleName}",
            )
            return NoopHandle
        }

        scope.launch {
            val exitCode = running.awaitExit()
            val errorText = if (exitCode == 0) null else {
                val lines = synchronized(tail) { tail.toList() }
                SecretRedactor.redact(
                    lines.lastOrNull { it.isNotBlank() } ?: "yt-dlp exited with code $exitCode",
                )
            }
            if (exitCode != 0) {
                logger.log(request.downloadId, "ERROR", "Download failed: $errorText")
            } else {
                logger.log(request.downloadId, "INFO", "Download finished")
            }
            listener.onExit(exitCode, errorText)
        }
        return ProcessHandle(running)
    }

    private fun failAsync(downloadId: String, listener: EngineListener, message: String) {
        val safeMessage = SecretRedactor.redact(message)
        logger.log(downloadId, "ERROR", safeMessage)
        scope.launch { listener.onExit(-1, safeMessage) }
    }
}

private object NoopHandle : EngineHandle {
    override fun stop() = Unit
}

private class ProcessHandle(private val running: RunningCommand) : EngineHandle {
    override fun stop() {
        running.stop()
    }
}
