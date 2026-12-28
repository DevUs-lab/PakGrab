package com.umairdevus.pakgrab.native

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder

class BridgeTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun frame(json: String): ByteArray {
        val bytes = json.toByteArray(Charsets.UTF_8)
        return ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(bytes.size).array() + bytes
    }

    private fun readFrame(bytes: ByteArray, offset: Int): Pair<String, Int> {
        val len = ByteBuffer.wrap(bytes, offset, 4).order(ByteOrder.LITTLE_ENDIAN).int
        return String(bytes, offset + 4, len, Charsets.UTF_8) to (offset + 4 + len)
    }

    @Test
    fun nativeHostFramesMessagesBothWaysAndCallsBridge() {
        val called = mutableListOf<String>()
        val client = object : BridgeClient {
            override fun sendDownload(url: String): BridgeResponse {
                called += url
                return BridgeResponse("ok", "Sent to PakGrab.")
            }
        }
        val input = ByteArrayInputStream(
            frame("""{"action":"download","url":"https://example.com/v?x=1"}""") +
                frame("""{"action":"ping"}"""),
        )
        val output = ByteArrayOutputStream()
        NativeMessagingHost.runLoop(input, output, client)

        assertEquals(listOf("https://example.com/v?x=1"), called)
        var offset = 0
        val (first, o1) = readFrame(output.toByteArray(), offset)
        offset = o1
        val (second, o2) = readFrame(output.toByteArray(), offset)
        assertEquals(output.toByteArray().size, o2)
        assertEquals("ok", Json.parseToJsonElement(first).jsonObject["status"]!!.jsonPrimitive.content)
        assertEquals("Sent to PakGrab.", Json.parseToJsonElement(first).jsonObject["message"]!!.jsonPrimitive.content)
        assertEquals("ok", Json.parseToJsonElement(second).jsonObject["status"]!!.jsonPrimitive.content)
    }

    @Test
    fun nativeHostRejectsInvalidMessagesAndUrls() {
        var calls = 0
        val client = object : BridgeClient {
            override fun sendDownload(url: String): BridgeResponse {
                calls++
                return BridgeResponse("ok")
            }
        }
        fun status(json: String): String =
            Json.parseToJsonElement(NativeMessagingHost.handleMessage(json, client)).jsonObject["status"]!!.jsonPrimitive.content

        assertEquals("error", status("not json"))
        assertEquals("error", status("""{"action":"unknown"}"""))
        assertEquals("error", status("""{"action":"download"}"""))
        assertEquals("error", status("""{"action":"download","url":"file:///etc/passwd"}"""))
        assertEquals(0, calls)
    }

    @Test
    fun nativeHostReturnsNotRunningMessageFromClient() {
        val client = object : BridgeClient {
            override fun sendDownload(url: String) = BridgeResponse("not_running", "PakGrab is not running.")
        }
        val response = Json.parseToJsonElement(
            NativeMessagingHost.handleMessage("""{"action":"download","url":"https://example.com/v"}""", client)
        ).jsonObject
        assertEquals("not_running", response["status"]!!.jsonPrimitive.content)
        assertEquals("PakGrab is not running.", response["message"]!!.jsonPrimitive.content)
    }

    @Test
    fun bridgeServerAcceptsAuthorizedLoopbackRequestOnly() {
        val bridgeFile = File(temp.root, "bridge.json")
        val received = mutableListOf<String>()
        val server = AppBridgeServer(bridgeFile) { url ->
            received += url
            BridgeResponse("ok", "Sent to PakGrab.")
        }
        server.start()
        try {
            assertTrue(bridgeFile.exists())
            val obj = Json.parseToJsonElement(bridgeFile.readText()).jsonObject
            val port = obj["port"]!!.jsonPrimitive.content.toInt()
            val token = obj["token"]!!.jsonPrimitive.content

            val ok = sendLine(port, """{"token":"$token","action":"download","url":"https://example.com/v"}""")
            assertEquals("ok", Json.parseToJsonElement(ok).jsonObject["status"]!!.jsonPrimitive.content)
            assertEquals(listOf("https://example.com/v"), received)

            val badToken = sendLine(port, """{"token":"wrong","action":"download","url":"https://example.com/evil"}""")
            assertEquals("error", Json.parseToJsonElement(badToken).jsonObject["status"]!!.jsonPrimitive.content)

            val badUrl = sendLine(port, """{"token":"$token","action":"download","url":"javascript:alert(1)"}""")
            assertEquals("error", Json.parseToJsonElement(badUrl).jsonObject["status"]!!.jsonPrimitive.content)
            assertEquals(1, received.size)

            val client = LoopbackBridgeClient(bridgeFile)
            val clientResponse = client.sendDownload("https://example.com/from-native-host")
            assertEquals("ok", clientResponse.status)
            assertEquals(2, received.size)
        } finally {
            server.stop()
        }
        assertFalse(bridgeFile.exists())
        val notRunning = LoopbackBridgeClient(bridgeFile).sendDownload("https://example.com/v")
        assertEquals("not_running", notRunning.status)
    }

    private fun sendLine(port: Int, line: String): String =
        Socket("127.0.0.1", port).use { socket ->
            socket.soTimeout = 5_000
            val writer = socket.getOutputStream().bufferedWriter(Charsets.UTF_8)
            writer.write(line)
            writer.newLine()
            writer.flush()
            socket.getInputStream().bufferedReader(Charsets.UTF_8).readLine()
                ?: error("no response")
        }
}
