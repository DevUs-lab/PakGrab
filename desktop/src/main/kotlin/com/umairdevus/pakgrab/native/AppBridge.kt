package com.umairdevus.pakgrab.native

import com.umairdevus.pakgrab.util.FileUtil
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Loopback-only bridge between the short-lived native-host process and the
 * running desktop app. The random per-run token is written to a user-private
 * file so another local process cannot inject downloads without it.
 */
class AppBridgeServer(
    private val bridgeFile: File,
    private val onDownload: (BridgeDownloadRequest) -> BridgeResponse = { BridgeResponse("ok", "Sent to PakGrab.") },
) {
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private var token: String = ""
    private var running = false

    val port: Int get() = serverSocket?.localPort ?: -1

    fun start() {
        if (running) return
        val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        token = newToken()
        serverSocket = socket
        running = true
        bridgeFile.parentFile?.mkdirs()
        FileUtil.atomicWriteText(
            bridgeFile,
            buildJsonObject {
                put("port", socket.localPort)
                put("token", token)
            }.toString(),
        )
        acceptThread = Thread({
            while (running) {
                try {
                    val client = socket.accept()
                    handleClient(client)
                } catch (_: Exception) {
                    if (!running) break
                }
            }
        }, "pakgrab-bridge-server").apply {
            isDaemon = true
            start()
        }
    }

    private fun handleClient(client: Socket) {
        Thread({
            client.use { socket ->
                runCatching {
                    socket.soTimeout = 5_000
                    val reader = socket.getInputStream().bufferedReader(Charsets.UTF_8)
                    val line = reader.readLine() ?: return@runCatching
                    val response = processRequest(line)
                    val writer = socket.getOutputStream().bufferedWriter(Charsets.UTF_8)
                    writer.write(response)
                    writer.newLine()
                    writer.flush()
                }
            }
        }, "pakgrab-bridge-client").apply { isDaemon = true }.start()
    }

    internal fun processRequest(line: String): String {
        val response = try {
            val obj = Json.parseToJsonElement(line).jsonObject
            val supplied = (obj["token"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            if (!constantTimeEquals(supplied, token)) {
                BridgeResponse("error", "Unauthorized local request.")
            } else if ((obj["action"] as? JsonPrimitive)?.contentOrNull != "download") {
                BridgeResponse("error", "Unsupported action.")
            } else {
                BridgeProtocol.parseDownload(obj).fold(
                    onSuccess = { onDownload(it) },
                    onFailure = { BridgeProtocol.errorResponse(it) },
                )
            }
        } catch (_: Exception) {
            BridgeResponse("error", "Could not read the request.")
        }
        return buildJsonObject {
            put("status", response.status)
            response.message?.let { put("message", it) }
        }.toString()
    }

    fun stop() {
        running = false
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptThread?.interrupt()
        acceptThread = null
        runCatching { bridgeFile.delete() }
    }

    private fun newToken(): String {
        val bytes = ByteArray(24)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun constantTimeEquals(a: String, b: String): Boolean =
        MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))
}

/** Connects the native-host process to the app's loopback bridge. */
class LoopbackBridgeClient(
    private val bridgeFile: File,
    private val connectTimeoutMs: Int = 1_500,
    private val readTimeoutMs: Int = 5_000,
) : BridgeClient {

    override fun sendDownload(request: BridgeDownloadRequest): BridgeResponse {
        if (!bridgeFile.exists()) {
            return BridgeResponse("not_running", "PakGrab is not running. Open PakGrab and try again.")
        }
        val info = runCatching {
            val obj = Json.parseToJsonElement(bridgeFile.readText(Charsets.UTF_8)).jsonObject
            val port = (obj["port"] as? JsonPrimitive)?.intOrNull ?: error("missing port")
            val token = (obj["token"] as? JsonPrimitive)?.contentOrNull ?: error("missing token")
            port to token
        }.getOrNull() ?: return BridgeResponse("not_running", "PakGrab is not running. Open PakGrab and try again.")

        return runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(InetAddress.getByName("127.0.0.1"), info.first), connectTimeoutMs)
                socket.soTimeout = readTimeoutMs
                val requestLine = buildJsonObject {
                    put("token", info.second)
                    put("action", "download")
                    put("url", request.url)
                    put("mode", BridgeProtocol.modeToken(request.mode))
                    request.referrer?.let { put("referrer", it) }
                    request.filename?.let { put("filename", it) }
                }.toString()
                val writer = socket.getOutputStream().bufferedWriter(Charsets.UTF_8)
                writer.write(requestLine)
                writer.newLine()
                writer.flush()
                val line = socket.getInputStream().bufferedReader(Charsets.UTF_8).readLine()
                    ?: return@runCatching BridgeResponse("error", "PakGrab did not respond.")
                val response = Json.parseToJsonElement(line).jsonObject
                BridgeResponse(
                    status = (response["status"] as? JsonPrimitive)?.contentOrNull ?: "error",
                    message = (response["message"] as? JsonPrimitive)?.contentOrNull,
                )
            }
        }.getOrElse {
            BridgeResponse("not_running", "PakGrab is not running. Open PakGrab and try again.")
        }
    }
}
