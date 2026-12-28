package com.umairdevus.pakgrab.engine

import kotlinx.coroutines.CompletableDeferred
import java.io.File
import java.util.concurrent.TimeUnit

interface RunningCommand {
    val isRunning: Boolean
    fun stop()
    suspend fun awaitExit(): Int
}

/**
 * Starts an executable directly with an argument list. No shell is ever
 * involved, so URLs cannot be interpreted as commands.
 */
interface CommandRunner {
    fun start(
        command: List<String>,
        env: Map<String, String> = emptyMap(),
        workingDir: File? = null,
        onLine: (String) -> Unit,
    ): RunningCommand
}

class RealCommandRunner : CommandRunner {
    override fun start(
        command: List<String>,
        env: Map<String, String>,
        workingDir: File?,
        onLine: (String) -> Unit,
    ): RunningCommand {
        require(command.isNotEmpty()) { "Empty command" }
        val builder = ProcessBuilder(command)
        if (workingDir != null) builder.directory(workingDir)
        if (env.isNotEmpty()) builder.environment().putAll(env)
        builder.redirectErrorStream(true)
        val process = builder.start()
        val exit = CompletableDeferred<Int>()
        Thread({
            try {
                process.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach { line -> runCatching { onLine(line) } }
                }
            } catch (_: Exception) {
                // Process was stopped or stream closed; exit code still follows.
            } finally {
                val code = runCatching { process.waitFor() }.getOrDefault(-1)
                exit.complete(code)
            }
        }, "pakgrab-process-reader").apply { isDaemon = true }.start()
        return RealRunningCommand(process, exit)
    }
}

private class RealRunningCommand(
    private val process: Process,
    private val exit: CompletableDeferred<Int>,
) : RunningCommand {
    override val isRunning: Boolean get() = process.isAlive

    override fun stop() {
        if (!process.isAlive) return
        process.destroy()
        if (!process.waitFor(2, TimeUnit.SECONDS)) {
            process.destroyForcibly()
        }
    }

    override suspend fun awaitExit(): Int = exit.await()
}
