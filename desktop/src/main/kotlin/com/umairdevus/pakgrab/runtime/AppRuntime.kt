package com.umairdevus.pakgrab.runtime

import com.umairdevus.pakgrab.auth.AuthValidationResult
import com.umairdevus.pakgrab.auth.CookieImportResult
import com.umairdevus.pakgrab.auth.YoutubeAuthService
import com.umairdevus.pakgrab.data.AppPaths
import com.umairdevus.pakgrab.data.DownloadStore
import com.umairdevus.pakgrab.data.SettingsStore
import com.umairdevus.pakgrab.engine.CommandRunner
import com.umairdevus.pakgrab.engine.DirectHttpDownloadEngine
import com.umairdevus.pakgrab.engine.DownloadEngine
import com.umairdevus.pakgrab.engine.RealCommandRunner
import com.umairdevus.pakgrab.engine.RoutingDownloadEngine
import com.umairdevus.pakgrab.engine.Tool
import com.umairdevus.pakgrab.engine.ToolLocator
import com.umairdevus.pakgrab.engine.VideoInfoService
import com.umairdevus.pakgrab.engine.YtDlpDownloadEngine
import com.umairdevus.pakgrab.engine.YtDlpUpdater
import com.umairdevus.pakgrab.log.DownloadLogger
import com.umairdevus.pakgrab.model.AppSettings
import com.umairdevus.pakgrab.model.BrowserKind
import com.umairdevus.pakgrab.model.DownloadMode
import com.umairdevus.pakgrab.model.DownloadRecord
import com.umairdevus.pakgrab.model.YoutubeAuth
import com.umairdevus.pakgrab.model.YoutubeAuthMode
import com.umairdevus.pakgrab.util.ErrorMessages
import com.umairdevus.pakgrab.native.AppBridgeServer
import com.umairdevus.pakgrab.native.BridgeResponse
import com.umairdevus.pakgrab.notify.DesktopNotifier
import com.umairdevus.pakgrab.notify.DownloadNotifier
import com.umairdevus.pakgrab.notify.SystemTrayNotifier
import com.umairdevus.pakgrab.queue.DownloadController
import com.umairdevus.pakgrab.queue.InterfaceVpnStateProvider
import com.umairdevus.pakgrab.queue.NetworkWatcher
import com.umairdevus.pakgrab.queue.VpnStateProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Wires all desktop components together; one instance per app window. */
class AppRuntime private constructor(
    val paths: AppPaths,
    val settingsStore: SettingsStore,
    val store: DownloadStore,
    val logger: DownloadLogger,
    val toolLocator: ToolLocator,
    val runner: CommandRunner,
    val engine: DownloadEngine,
    val infoService: VideoInfoService,
    val updater: YtDlpUpdater,
    val controller: DownloadController,
    private val bridge: AppBridgeServer,
    private val watcher: NetworkWatcher,
    private val notifier: DesktopNotifier,
    private val scope: CoroutineScope,
    private val vpnProvider: VpnStateProvider = InterfaceVpnStateProvider(),
) : AutoCloseable {

    val settings: StateFlow<AppSettings> get() = settingsStore.settings
    val records: StateFlow<List<DownloadRecord>> get() = store.records

    fun submitUrl(
        rawUrl: String,
        mode: DownloadMode,
        formatId: String? = null,
        title: String? = null,
        thumbnailUrl: String? = null,
        referrer: String? = null,
        suggestedFilename: String? = null,
    ): Result<DownloadRecord> = runCatching {
        controller.enqueue(
            rawUrl,
            mode,
            formatId = formatId,
            title = title,
            thumbnailUrl = thumbnailUrl,
            referrer = referrer,
            suggestedFilename = suggestedFilename,
        )
    }

    fun autoUpdateYtDlp() {
        if (!settingsStore.current.autoUpdateYtDlp) return
        scope.launch {
            delay(4_000L)
            updater.update()
        }
    }

    fun isVpnActive(): Boolean = vpnProvider.isVpnActive()

    fun hasActiveYoutubeAuth(): Boolean {
        val auth = settingsStore.current.youtubeAuth
        return auth.mode != YoutubeAuthMode.NONE &&
            (auth.mode != YoutubeAuthMode.COOKIES_FILE || paths.cookiesFile.isFile)
    }

    fun setYoutubeBrowserAuth(browser: BrowserKind, profile: String) {
        YoutubeAuthService.removeCookies(paths.cookiesFile)
        settingsStore.update {
            it.copy(
                youtubeAuth = YoutubeAuth(
                    mode = YoutubeAuthMode.BROWSER,
                    browser = browser,
                    browserProfile = profile.trim(),
                ),
            )
        }
    }

    fun importYoutubeCookies(source: File): CookieImportResult {
        val result = YoutubeAuthService.importCookies(source, paths.cookiesFile)
        if (result.ok) {
            settingsStore.update {
                it.copy(youtubeAuth = it.youtubeAuth.copy(mode = YoutubeAuthMode.COOKIES_FILE))
            }
        }
        return result
    }

    fun removeYoutubeAuth(): Boolean {
        val removed = YoutubeAuthService.removeCookies(paths.cookiesFile)
        settingsStore.update {
            it.copy(youtubeAuth = it.youtubeAuth.copy(mode = YoutubeAuthMode.NONE, browserProfile = ""))
        }
        return removed
    }

    suspend fun validateYoutubeBrowserCookies(
        browser: BrowserKind,
        profile: String,
    ): AuthValidationResult = withContext(Dispatchers.IO) {
        val ytDlp = toolLocator.findYtDlp(settingsStore.current.ytDlpPath)
            ?: return@withContext AuthValidationResult(false, ErrorMessages.friendly("yt-dlp not found"))
        val ffmpeg = toolLocator.find(Tool.FFMPEG)
        val deno = toolLocator.find(Tool.DENO)
        val env = toolLocator.toolEnvironment(listOf(ytDlp, ffmpeg, deno))
        val output = StringBuilder()
        val running = runCatching {
            runner.start(
                listOf(ytDlp.absolutePath) + YoutubeAuthService.browserValidationArgs(browser, profile),
                env,
                onLine = { line ->
                    synchronized(output) {
                        if (output.isNotEmpty()) output.append('\n')
                        output.append(line)
                    }
                },
            )
        }.getOrElse { error ->
            return@withContext AuthValidationResult(
                false,
                "Could not start yt-dlp: ${error.message ?: error.javaClass.simpleName}",
            )
        }
        running.awaitExit()
        YoutubeAuthService.evaluateBrowserCheck(output.toString())
    }

    override fun close() {
        watcher.stop()
        bridge.stop()
        controller.shutdown()
        (notifier as? AutoCloseable)?.let { runCatching { it.close() } }
        scope.cancel()
    }

    companion object {
        fun create(paths: AppPaths = AppPaths.default()): AppRuntime {
            val settingsStore = SettingsStore(paths.settingsFile)
            val store = DownloadStore(paths.historyFile)
            val logger = DownloadLogger(paths.logsDir)
            val toolLocator = ToolLocator.default(paths)
            val runner = RealCommandRunner()
            val engine = RoutingDownloadEngine(
                directEngine = DirectHttpDownloadEngine(logger = logger),
                ytDlpEngine = YtDlpDownloadEngine(
                    runner = runner,
                    toolLocator = toolLocator,
                    logger = logger,
                    ytDlpOverride = { settingsStore.current.ytDlpPath },
                    authProvider = { settingsStore.current.youtubeAuth },
                    cookiesFile = { paths.cookiesFile },
                ),
            )
            val infoService = VideoInfoService(
                runner = runner,
                toolLocator = toolLocator,
                ytDlpOverride = { settingsStore.current.ytDlpPath },
                authProvider = { settingsStore.current.youtubeAuth },
                cookiesFile = { paths.cookiesFile },
            )
            val updater = YtDlpUpdater(paths.toolsDir, logger = logger)
            val controller = DownloadController(
                store = store,
                settingsStore = settingsStore,
                engine = engine,
                logger = logger,
                defaultDownloadDir = { paths.defaultDownloadDir },
            )
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            val bridge = AppBridgeServer(File(paths.root, "bridge.json")) { request ->
                runCatching {
                    controller.enqueue(
                        rawUrl = request.url,
                        mode = request.mode,
                        title = if (request.mode == DownloadMode.FILE) request.filename else null,
                        referrer = request.referrer,
                        suggestedFilename = request.filename,
                    )
                }.fold(
                    onSuccess = { BridgeResponse("ok", "Sent to PakGrab.") },
                    onFailure = { BridgeResponse("error", it.message ?: "Could not start that link.") },
                )
            }
            val watcher = NetworkWatcher(
                scope = scope,
                intervalMs = 3_000L,
                onOnline = { controller.onNetworkRegained() },
            )
            val notifier = SystemTrayNotifier()
            val downloadNotifier = DownloadNotifier(
                notifier = notifier::notify,
                enabled = { settingsStore.current.notificationsEnabled },
            )
            scope.launch {
                store.records.collect { downloadNotifier.onRecords(it) }
            }
            runCatching { bridge.start() }
            watcher.start()
            return AppRuntime(
                paths, settingsStore, store, logger, toolLocator, runner, engine,
                infoService, updater, controller, bridge, watcher, notifier, scope,
            )
        }
    }
}
