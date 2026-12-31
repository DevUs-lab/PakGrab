package com.umairdevus.pakgrab.native

import com.umairdevus.pakgrab.model.DownloadMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    private fun statusOf(json: String, client: BridgeClient): String =
        Json.parseToJsonElement(NativeMessagingHost.handleMessage(json, client))
            .jsonObject["status"]!!.jsonPrimitive.content

    @Test
    fun nativeHostFramesMessagesBothWaysAndCallsBridge() {
        val called = mutableListOf<BridgeDownloadRequest>()
        val client = object : BridgeClient {
            override fun sendDownload(request: BridgeDownloadRequest): BridgeResponse {
                called += request
                return BridgeResponse("ok", "Sent to PakGrab.")
            }
        }
        val input = ByteArrayInputStream(
            frame("""{"action":"download","url":"https://example.com/v?x=1"}""") +
                frame("""{"action":"ping"}"""),
        )
        val output = ByteArrayOutputStream()
        NativeMessagingHost.runLoop(input, output, client)

        val request = called.single()
        assertEquals("https://example.com/v?x=1", request.url)
        assertEquals(DownloadMode.MP4, request.mode)
        assertNull(request.referrer)
        assertNull(request.filename)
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
    fun nativeHostParsesModeReferrerAndFilename() {
        val received = mutableListOf<BridgeDownloadRequest>()
        val client = object : BridgeClient {
            override fun sendDownload(request: BridgeDownloadRequest): BridgeResponse {
                received += request
                return BridgeResponse("ok")
            }
        }
        fun send(json: String): String = statusOf(json, client)

        assertEquals(
            "ok",
            send(
                """{"action":"download","url":"https://example.com/file.zip","mode":"file","referrer":"https://example.com/page","filename":"  my:file?.zip  "}""",
            ),
        )
        assertEquals(DownloadMode.FILE, received.last().mode)
        assertEquals("https://example.com/page", received.last().referrer)
        assertEquals("my_file_.zip", received.last().filename)

        assertEquals("ok", send("""{"action":"download","url":"https://example.com/setup.exe","mode":"auto"}"""))
        assertEquals(DownloadMode.FILE, received.last().mode)
        assertNull(received.last().referrer)
        assertNull(received.last().filename)

        assertEquals("ok", send("""{"action":"download","url":"https://www.youtube.com/watch?v=abc","mode":"auto"}"""))
        assertEquals(DownloadMode.MP4, received.last().mode)

        assertEquals("ok", send("""{"action":"download","url":"https://example.com/setup.exe","mode":"video"}"""))
        assertEquals(DownloadMode.MP4, received.last().mode)

        assertEquals("ok", send("""{"action":"download","url":"https://example.com/v","mode":"FILE"}"""))
        assertEquals(DownloadMode.FILE, received.last().mode)

        assertEquals(
            "ok",
            send("""{"action":"download","url":"https://example.com/v","referrer":"  ","filename":""}"""),
        )
        assertNull(received.last().referrer)
        assertNull(received.last().filename)
    }

    @Test
    fun nativeHostRejectsInvalidMessagesModesReferrersAndFilenames() {
        var calls = 0
        val client = object : BridgeClient {
            override fun sendDownload(request: BridgeDownloadRequest): BridgeResponse {
                calls++
                return BridgeResponse("ok")
            }
        }
        assertEquals("error", statusOf("not json", client))
        assertEquals("error", statusOf("""{"action":"unknown"}""", client))
        assertEquals("error", statusOf("""{"action":"download"}""", client))
        assertEquals("error", statusOf("""{"action":"download","url":"file:///etc/passwd"}""", client))
        assertEquals(
            "error",
            statusOf("""{"action":"download","url":"https://example.com/file.zip","mode":"torrent"}""", client),
        )
        assertEquals(
            "error",
            statusOf("""{"action":"download","url":"https://example.com/file.zip","referrer":"javascript:alert(1)"}""", client),
        )
        assertEquals(
            "error",
            statusOf("""{"action":"download","url":"https://example.com/file.zip","filename":"../evil.zip"}""", client),
        )
        assertEquals(
            "error",
            statusOf("""{"action":"download","url":"https://example.com/file.zip","filename":"folder/evil.zip"}""", client),
        )
        assertEquals(
            "error",
            statusOf("""{"action":"download","url":"https://example.com/file.zip","filename":"a\\b.zip"}""", client),
        )
        assertEquals(
            "error",
            statusOf("""{"action":"download","url":"https://example.com/file.zip","filename":"."}""", client),
        )
        assertEquals(0, calls)
    }

    @Test
    fun nativeHostReturnsNotRunningMessageFromClient() {
        val client = object : BridgeClient {
            override fun sendDownload(request: BridgeDownloadRequest) =
                BridgeResponse("not_running", "PakGrab is not running.")
        }
        val response = Json.parseToJsonElement(
            NativeMessagingHost.handleMessage("""{"action":"download","url":"https://example.com/v"}""", client),
        ).jsonObject
        assertEquals("not_running", response["status"]!!.jsonPrimitive.content)
        assertEquals("PakGrab is not running.", response["message"]!!.jsonPrimitive.content)
    }

    @Test
    fun bridgeServerAcceptsAuthorizedLoopbackRequestOnly() {
        val bridgeFile = File(temp.root, "bridge.json")
        val received = mutableListOf<BridgeDownloadRequest>()
        val server = AppBridgeServer(bridgeFile) { request ->
            received += request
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
            assertEquals(listOf("https://example.com/v"), received.map { it.url })
            assertEquals(DownloadMode.MP4, received.single().mode)

            val fileLine = sendLine(
                port,
                """{"token":"$token","action":"download","url":"https://example.com/file.zip","mode":"file","referrer":"https://example.com/page","filename":"report.zip"}""",
            )
            assertEquals("ok", Json.parseToJsonElement(fileLine).jsonObject["status"]!!.jsonPrimitive.content)
            val fileRequest = received.last()
            assertEquals(DownloadMode.FILE, fileRequest.mode)
            assertEquals("https://example.com/page", fileRequest.referrer)
            assertEquals("report.zip", fileRequest.filename)

            val autoLine = sendLine(
                port,
                """{"token":"$token","action":"download","url":"https://example.com/setup.exe","mode":"auto"}""",
            )
            assertEquals("ok", Json.parseToJsonElement(autoLine).jsonObject["status"]!!.jsonPrimitive.content)
            assertEquals(DownloadMode.FILE, received.last().mode)

            val badToken = sendLine(port, """{"token":"wrong","action":"download","url":"https://example.com/evil"}""")
            assertEquals("error", Json.parseToJsonElement(badToken).jsonObject["status"]!!.jsonPrimitive.content)

            val badUrl = sendLine(port, """{"token":"$token","action":"download","url":"javascript:alert(1)"}""")
            assertEquals("error", Json.parseToJsonElement(badUrl).jsonObject["status"]!!.jsonPrimitive.content)

            val badMode = sendLine(
                port,
                """{"token":"$token","action":"download","url":"https://example.com/file.zip","mode":"bad"}""",
            )
            assertEquals("error", Json.parseToJsonElement(badMode).jsonObject["status"]!!.jsonPrimitive.content)

            val badReferrer = sendLine(
                port,
                """{"token":"$token","action":"download","url":"https://example.com/file.zip","referrer":"javascript:alert(1)"}""",
            )
            assertEquals("error", Json.parseToJsonElement(badReferrer).jsonObject["status"]!!.jsonPrimitive.content)

            val badFilename = sendLine(
                port,
                """{"token":"$token","action":"download","url":"https://example.com/file.zip","filename":"../evil.zip"}""",
            )
            assertEquals("error", Json.parseToJsonElement(badFilename).jsonObject["status"]!!.jsonPrimitive.content)
            assertEquals(3, received.size)

            val client = LoopbackBridgeClient(bridgeFile)
            val clientResponse = client.sendDownload(
                BridgeDownloadRequest(
                    url = "https://example.com/from-native-host",
                    mode = DownloadMode.FILE,
                    referrer = "https://example.com/page",
                    filename = "from host.zip",
                ),
            )
            assertEquals("ok", clientResponse.status)
            assertEquals(4, received.size)
            val forwarded = received.last()
            assertEquals("https://example.com/from-native-host", forwarded.url)
            assertEquals(DownloadMode.FILE, forwarded.mode)
            assertEquals("https://example.com/page", forwarded.referrer)
            assertEquals("from host.zip", forwarded.filename)
        } finally {
            server.stop()
        }
        assertFalse(bridgeFile.exists())
        val notRunning = LoopbackBridgeClient(bridgeFile)
            .sendDownload(BridgeDownloadRequest("https://example.com/v", DownloadMode.MP4))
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
