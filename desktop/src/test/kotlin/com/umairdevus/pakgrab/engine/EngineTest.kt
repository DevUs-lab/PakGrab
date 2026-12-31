package com.umairdevus.pakgrab.engine

import com.umairdevus.pakgrab.log.DownloadLogger
import com.umairdevus.pakgrab.model.BrowserKind
import com.umairdevus.pakgrab.model.DownloadMode
import com.umairdevus.pakgrab.model.YoutubeAuth
import com.umairdevus.pakgrab.model.YoutubeAuthMode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class EngineTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun toolsDirWithYtDlp(): File {
        val dir = temp.newFolder("tools")
        File(dir, "yt-dlp.exe").writeText("fake")
        return dir
    }

    private fun locator(dir: File) = ToolLocator(listOf(dir), pathEnv = "", windows = true)

    private fun logger() = DownloadLogger(temp.newFolder())

    private fun listener(
        onProgress: (ProgressUpdate) -> Unit = {},
        onFile: (String) -> Unit = {},
        onExit: (Int, String?) -> Unit = { _, _ -> },
    ) = object : EngineListener {
        override fun onProgress(update: ProgressUpdate) = onProgress(update)
        override fun onFilePath(path: String) = onFile(path)
        override fun onLogLine(line: String) = Unit
        override fun onExit(exitCode: Int, errorMessage: String?) = onExit(exitCode, errorMessage)
    }

    @Test
    fun engineStartsProcessParsesOutputAndReportsExit() {
        val tools = toolsDirWithYtDlp()
        val ffmpeg = File(tools, "ffmpeg.exe").apply { writeText("fake") }
        val runner = FakeRunner(
            lines = listOf(
                "[download]  10.0% of 1.00MiB at 256.00KiB/s ETA 00:05",
                "${YtDlpArguments.FILE_MARKER}/out/video.mp4",
            ),
            exitCode = 0,
        )
        val log = logger()
        val engine = YtDlpDownloadEngine(runner, locator(tools), log)
        val progress = mutableListOf<ProgressUpdate>()
        val paths = mutableListOf<String>()
        val exited = CountDownLatch(1)
        var exitCode = -99
        val handle = engine.start(
            EngineRequest(
                downloadId = "dl-1",
                url = "https://example.com/watch?v=1&token=SECRET",
                mode = DownloadMode.MP4,
                formatId = "best",
                outputDir = temp.newFolder("out"),
            ),
            listener(
                onProgress = { progress += it },
                onFile = { paths += it },
                onExit = { code, _ -> exitCode = code; exited.countDown() },
            ),
        )
        assertNotNull(handle)
        val command = runner.command!!
        assertTrue(command.first().endsWith("yt-dlp.exe"))
        assertEquals(ffmpeg.absolutePath, command[command.indexOf("--ffmpeg-location") + 1])
        assertEquals("https://example.com/watch?v=1&token=SECRET", command.last())
        assertTrue(runner.env.keys.any { it.equals("PATH", ignoreCase = true) })
        assertEquals(10.0, progress.single().percent!!, 0.001)
        assertEquals(262144L, progress.single().speedBytesPerSec)
        assertEquals("/out/video.mp4", paths.last())
        assertTrue(exited.await(5, TimeUnit.SECONDS))
        assertEquals(0, exitCode)
        val logs = log.readFor("dl-1")
        assertTrue(logs.any { it.contains("Starting download") })
        assertFalse(logs.joinToString("\n").contains("SECRET"))
    }

    @Test
    fun enginePassesSpeedLimitToYtDlpAsLimitRate() {
        val tools = toolsDirWithYtDlp()
        val runner = FakeRunner(exitCode = 0)
        val engine = YtDlpDownloadEngine(runner, locator(tools), logger())
        engine.start(
            EngineRequest(
                downloadId = "dl-speed",
                url = "https://example.com/v",
                mode = DownloadMode.MP4,
                outputDir = temp.newFolder("out-speed"),
                speedLimitBytesPerSec = 512L * 1024L,
            ),
            listener(),
        )
        val command = runner.command!!
        assertEquals("512K", command[command.indexOf("--limit-rate") + 1])

        val runnerSmall = FakeRunner(exitCode = 0)
        val engineSmall = YtDlpDownloadEngine(runnerSmall, locator(tools), logger())
        engineSmall.start(
            EngineRequest(
                downloadId = "dl-speed-small",
                url = "https://example.com/v",
                mode = DownloadMode.MP4,
                outputDir = temp.newFolder("out-speed-small"),
                speedLimitBytesPerSec = 1L,
            ),
            listener(),
        )
        val smallCommand = runnerSmall.command!!
        assertEquals("1K", smallCommand[smallCommand.indexOf("--limit-rate") + 1])

        val runnerUnlimited = FakeRunner(exitCode = 0)
        val engineUnlimited = YtDlpDownloadEngine(runnerUnlimited, locator(tools), logger())
        engineUnlimited.start(
            EngineRequest(
                downloadId = "dl-speed-off",
                url = "https://example.com/v",
                mode = DownloadMode.MP4,
                outputDir = temp.newFolder("out-speed-off"),
            ),
            listener(),
        )
        assertFalse(runnerUnlimited.command!!.contains("--limit-rate"))
    }

    @Test
    fun engineReportsNonZeroExitWithLastErrorLine() {
        val tools = toolsDirWithYtDlp()
        val runner = FakeRunner(lines = listOf("ERROR: HTTP Error 403: Forbidden"), exitCode = 1)
        val engine = YtDlpDownloadEngine(runner, locator(tools), logger())
        val exited = CountDownLatch(1)
        var error: String? = null
        engine.start(
            EngineRequest("dl-2", "https://example.com/v", DownloadMode.MP3, null, temp.root),
            listener(onExit = { _, message -> error = message; exited.countDown() }),
        )
        assertTrue(exited.await(5, TimeUnit.SECONDS))
        assertEquals("ERROR: HTTP Error 403: Forbidden", error)
    }

    @Test
    fun engineReportsMissingToolAndStopDelegatesToRunner() {
        val emptyTools = temp.newFolder("empty-tools")
        val runner = FakeRunner(exitCode = 0)
        val missing = YtDlpDownloadEngine(runner, locator(emptyTools), logger())
        val exited = CountDownLatch(1)
        var error: String? = null
        missing.start(
            EngineRequest("dl-3", "https://example.com/v", DownloadMode.MP4, null, temp.root),
            listener(onExit = { _, message -> error = message; exited.countDown() }),
        )
        assertTrue(exited.await(5, TimeUnit.SECONDS))
        assertTrue(error!!.contains("yt-dlp not found"))
        assertNull(runner.command)

        val tools = toolsDirWithYtDlp()
        val runner2 = FakeRunner(exitCode = 0, holdOpen = true)
        val engine = YtDlpDownloadEngine(runner2, locator(tools), logger())
        val handle = engine.start(
            EngineRequest("dl-4", "https://example.com/v", DownloadMode.MP4, null, temp.root),
            listener(),
        )
        handle.stop()
        assertTrue(runner2.handle.stopped.get())
    }

    @Test
    fun videoInfoServiceRunsInfoCommandAndParsesJson() {
        val tools = toolsDirWithYtDlp()
        val runner = FakeRunner(
            lines = listOf("""{"title":"Info Video","formats":[{"format_id":"18","ext":"mp4","height":360,"vcodec":"avc1","acodec":"mp4a"}]}"""),
            exitCode = 0,
        )
        val service = VideoInfoService(runner, locator(tools))
        val info = runBlocking { service.fetch("https://example.com/v") }
        assertEquals("Info Video", info.title)
        assertEquals("360p", info.formats.single().resolution)
        assertTrue(runner.command!!.contains("--dump-single-json"))

        val missing = VideoInfoService(FakeRunner(exitCode = 0), locator(temp.newFolder()))
        val failure = runCatching { runBlocking { missing.fetch("https://example.com/v") } }.exceptionOrNull()
        assertTrue(failure!!.message!!.contains("yt-dlp not found"))
    }

    @Test
    fun videoInfoServiceFailsOnNonZeroExit() {
        val tools = toolsDirWithYtDlp()
        val service = VideoInfoService(FakeRunner(listOf("ERROR: no video"), 1), locator(tools))
        val failure = runCatching { runBlocking { service.fetch("https://example.com/v") } }.exceptionOrNull()
        assertTrue(failure!!.message!!.contains("Could not load video info"))
    }

    @Test
    fun youtubeAuthArgsArePassedOnlyToYoutubeUrls() {
        val tools = toolsDirWithYtDlp()
        val cookies = temp.newFile("cookies.txt").apply { writeText("cookie file") }
        val browserAuth = YoutubeAuth(YoutubeAuthMode.BROWSER, BrowserKind.EDGE, "Profile 1")
        val youtubeRunner = FakeRunner(exitCode = 0)
        val youtubeEngine = YtDlpDownloadEngine(
            youtubeRunner,
            locator(tools),
            logger(),
            authProvider = { browserAuth },
            cookiesFile = { cookies },
        )
        youtubeEngine.start(
            EngineRequest("yt-1", "https://youtu.be/abc", DownloadMode.MP4, null, temp.newFolder()),
            listener(),
        )
        val youtubeCommand = youtubeRunner.command!!
        assertTrue(youtubeCommand.contains("--cookies-from-browser"))
        assertEquals("edge:Profile 1", youtubeCommand[youtubeCommand.indexOf("--cookies-from-browser") + 1])

        val otherRunner = FakeRunner(exitCode = 0)
        val otherEngine = YtDlpDownloadEngine(
            otherRunner,
            locator(tools),
            logger(),
            authProvider = { browserAuth },
            cookiesFile = { cookies },
        )
        otherEngine.start(
            EngineRequest("other-1", "https://example.com/v", DownloadMode.MP4, null, temp.newFolder()),
            listener(),
        )
        assertFalse(otherRunner.command!!.contains("--cookies-from-browser"))

        val fileRunner = FakeRunner(exitCode = 0)
        val fileEngine = YtDlpDownloadEngine(
            fileRunner,
            locator(tools),
            logger(),
            authProvider = { YoutubeAuth(YoutubeAuthMode.COOKIES_FILE) },
            cookiesFile = { cookies },
        )
        fileEngine.start(
            EngineRequest("yt-2", "https://www.youtube.com/watch?v=abc", DownloadMode.MP4, null, temp.newFolder()),
            listener(),
        )
        val fileCommand = fileRunner.command!!
        assertEquals(cookies.absolutePath, fileCommand[fileCommand.indexOf("--cookies") + 1])
    }

    @Test
    fun engineRedactsCookieValuesFromErrorAndLogs() {
        val tools = toolsDirWithYtDlp()
        val log = logger()
        val runner = FakeRunner(lines = listOf("ERROR: Cookie: SID=SECRET_COOKIE_VALUE"), exitCode = 1)
        val engine = YtDlpDownloadEngine(runner, locator(tools), log)
        val exited = CountDownLatch(1)
        var error: String? = null
        engine.start(
            EngineRequest("dl-secret", "https://example.com/v", DownloadMode.MP4, null, temp.newFolder()),
            listener(onExit = { _, message -> error = message; exited.countDown() }),
        )
        assertTrue(exited.await(5, TimeUnit.SECONDS))
        assertFalse(error!!.contains("SECRET_COOKIE_VALUE"))
        assertTrue(error!!.contains("REDACTED"))
        assertFalse(log.readFor("dl-secret").joinToString("\n").contains("SECRET_COOKIE_VALUE"))
    }

    @Test
    fun videoInfoServicePassesAuthArgsOnlyForYoutube() {
        val tools = toolsDirWithYtDlp()
        val auth = YoutubeAuth(YoutubeAuthMode.BROWSER, BrowserKind.CHROME, "Default")
        val youtubeRunner = FakeRunner(
            lines = listOf("""{"title":"YT","formats":[]}"""),
            exitCode = 0,
        )
        val service = VideoInfoService(
            youtubeRunner,
            locator(tools),
            authProvider = { auth },
            cookiesFile = { null },
        )
        runBlocking { service.fetch("https://www.youtube.com/watch?v=abc") }
        assertTrue(youtubeRunner.command!!.contains("--cookies-from-browser"))
        assertEquals("chrome:Default", youtubeRunner.command!![youtubeRunner.command!!.indexOf("--cookies-from-browser") + 1])

        val otherRunner = FakeRunner(lines = listOf("""{"title":"Other","formats":[]}"""), exitCode = 0)
        val otherService = VideoInfoService(
            otherRunner,
            locator(tools),
            authProvider = { auth },
            cookiesFile = { null },
        )
        runBlocking { otherService.fetch("https://example.com/v") }
        assertFalse(otherRunner.command!!.contains("--cookies-from-browser"))
    }
}

private class FakeRunner(
    private val lines: List<String> = emptyList(),
    private val exitCode: Int = 0,
    private val holdOpen: Boolean = false,
) : CommandRunner {
    var command: List<String>? = null
    var env: Map<String, String> = emptyMap()
    val handle = FakeHandle(exitCode, holdOpen)

    override fun start(
        command: List<String>,
        env: Map<String, String>,
        workingDir: File?,
        onLine: (String) -> Unit,
    ): RunningCommand {
        this.command = command
        this.env = env
        lines.forEach(onLine)
        return handle
    }
}

private class FakeHandle(
    private val exitCode: Int,
    holdOpen: Boolean,
) : RunningCommand {
    val stopped = AtomicBoolean(false)
    private val exit = CompletableDeferred<Int>()

    init {
        if (!holdOpen) exit.complete(exitCode)
    }

    override val isRunning: Boolean get() = !exit.isCompleted

    override fun stop() {
        stopped.set(true)
        exit.complete(143)
    }

    override suspend fun awaitExit(): Int = exit.await()
}
