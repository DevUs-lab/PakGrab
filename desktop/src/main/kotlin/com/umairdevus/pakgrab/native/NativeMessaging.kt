package com.umairdevus.pakgrab.native

import com.umairdevus.pakgrab.util.UrlValidator
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class BridgeResponse(val status: String, val message: String? = null)

interface BridgeClient {
    fun sendDownload(url: String): BridgeResponse
}

/**
 * Browser Native Messaging protocol: each message is a 4-byte little-endian
 * length followed by that many UTF-8 bytes of JSON. Nothing else may be
 * written to stdout in --native-host mode.
 */
object NativeMessagingHost {

    private const val MAX_MESSAGE_BYTES = 1024 * 1024

    fun handleMessage(messageJson: String, client: BridgeClient): String {
        val response = try {
            val obj = Json.parseToJsonElement(messageJson).jsonObject
            val action = obj.str("action")
            when (action) {
                "download" -> {
                    val url = obj.str("url")
                    if (url.isNullOrBlank()) {
                        BridgeResponse("error", "No link was received.")
                    } else {
                        val valid = runCatching { UrlValidator.validate(url) }
                        valid.fold(
                            onSuccess = { client.sendDownload(it) },
                            onFailure = { BridgeResponse("error", "Please share a valid video link.") },
                        )
                    }
                }
                "ping" -> BridgeResponse("ok", "PakGrab native host is ready.")
                else -> BridgeResponse("error", "Unsupported action.")
            }
        } catch (_: Exception) {
            BridgeResponse("error", "Could not read the request.")
        }
        return buildJsonObject {
            put("status", response.status)
            response.message?.let { put("message", it) }
        }.toString()
    }

    /** Runs the stdin/stdout loop until the browser closes the pipe. */
    fun runLoop(input: InputStream, output: OutputStream, client: BridgeClient) {
        while (true) {
            val header = input.readNBytes(4)
            if (header.size < 4) return
            val length = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN).int
            if (length <= 0 || length > MAX_MESSAGE_BYTES) return
            val body = input.readNBytes(length)
            if (body.size < length) return
            val json = String(body, Charsets.UTF_8)
            val response = handleMessage(json, client)
            writeFrame(output, response)
            output.flush()
        }
    }

    fun writeFrame(output: OutputStream, json: String) {
        val bytes = json.toByteArray(Charsets.UTF_8)
        output.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(bytes.size).array())
        output.write(bytes)
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull
}
