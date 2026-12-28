package com.umairdevus.pakgrab.runtime

import com.umairdevus.pakgrab.data.AppPaths
import com.umairdevus.pakgrab.data.DownloadStore
import com.umairdevus.pakgrab.data.SettingsStore
import com.umairdevus.pakgrab.engine.CommandRunner
import com.umairdevus.pakgrab.engine.DownloadEngine
import com.umairdevus.pakgrab.engine.RealCommandRunner
import com.umairdevus.pakgrab.engine.ToolLocator
import com.umairdevus.pakgrab.engine.VideoInfoService
import com.umairdevus.pakgrab.engine.YtDlpDownloadEngine
import com.umairdevus.pakgrab.engine.YtDlpUpdater
import com.umairdevus.pakgrab.log.DownloadLogger
import com.umairdevus.pakgrab.model.AppSettings
import com.umairdevus.pakgrab.model.DownloadMode
import com.umairdevus.pakgrab.model.DownloadRecord
import com.umairdevus.pakgrab.native.AppBridgeServer
import com.umairdevus.pakgrab.native.BridgeResponse
import com.umairdevus.pakgrab.notify.DesktopNotifier
import com.umairdevus.pakgrab.notify.DownloadNotifier
import com.umairdevus.pakgrab.notify.SystemTrayNotifier
import com.umairdevus.pakgrab.queue.DownloadController
import com.umairdevus.pakgrab.queue.NetworkWatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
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
) : AutoCloseable {

    val settings: StateFlow<AppSettings> get() = settingsStore.settings
    val records: StateFlow<List<DownloadRecord>> get() = store.records

    fun submitUrl(rawUrl: String, mode: DownloadMode): Result<DownloadRecord> =
        runCatching { controller.enqueue(rawUrl, mode) }

    fun autoUpdateYtDlp() {
        if (!settingsStore.current.autoUpdateYtDlp) return
        scope.launch {
            delay(4_000L)
            updater.update()
        }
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
            val engine = YtDlpDownloadEngine(
                runner = runner,
                toolLocator = toolLocator,
                logger = logger,
                ytDlpOverride = { settingsStore.current.ytDlpPath },
            )
            val infoService = VideoInfoService(
                runner = runner,
                toolLocator = toolLocator,
                ytDlpOverride = { settingsStore.current.ytDlpPath },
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
            val bridge = AppBridgeServer(File(paths.root, "bridge.json")) { url ->
                runCatching { controller.enqueue(url, DownloadMode.MP4) }.fold(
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
