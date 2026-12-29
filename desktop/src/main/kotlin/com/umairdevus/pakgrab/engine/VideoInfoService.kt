package com.umairdevus.pakgrab.engine

import com.umairdevus.pakgrab.auth.YoutubeAuthService
import com.umairdevus.pakgrab.model.VideoFormat
import com.umairdevus.pakgrab.model.VideoInfo
import com.umairdevus.pakgrab.model.YoutubeAuth
import com.umairdevus.pakgrab.util.SecretRedactor
import com.umairdevus.pakgrab.util.UrlValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import java.io.File

/** Maps yt-dlp's --dump-single-json output into the app's VideoInfo model. */
object VideoInfoParser {

    fun parse(jsonText: String): VideoInfo {
        val start = jsonText.indexOf('{')
        val end = jsonText.lastIndexOf('}')
        require(start >= 0 && end > start) { "No video information was returned." }
        val root = Json.parseToJsonElement(jsonText.substring(start, end + 1)).jsonObject
        val entries = (root["entries"] as? JsonArray)
        val source = if (root["formats"] == null && entries != null && entries.isNotEmpty()) {
            entries.first().jsonObject
        } else {
            root
        }
        val title = root.str("title") ?: root.str("fulltitle") ?: source.str("title") ?: "Untitled"
        val thumbnail = root.str("thumbnail") ?: source.str("thumbnail")
        val duration = root.long("duration") ?: source.long("duration")
        val formats = (source["formats"] as? JsonArray)?.mapNotNull { element ->
            runCatching { parseFormat(element.jsonObject) }.getOrNull()
        } ?: emptyList()
        return VideoInfo(
            title = title,
            thumbnailUrl = thumbnail,
            durationSeconds = duration,
            formats = formats,
            entriesCount = entries?.size ?: 1,
        )
    }

    private fun parseFormat(obj: JsonObject): VideoFormat? {
        val id = obj.str("format_id") ?: return null
        val width = obj.long("width") ?: 0L
        val height = obj.long("height") ?: 0L
        val resolution = when {
            width > 0 && height > 0 -> "${width}x$height"
            height > 0 -> "${height}p"
            else -> obj.str("format_note") ?: obj.str("format") ?: ""
        }
        val vcodec = obj.str("vcodec")?.lowercase()
        val acodec = obj.str("acodec")?.lowercase()
        val hasVideo = vcodec != null && vcodec != "none"
        val hasAudio = acodec != null && acodec != "none"
        val filesize = obj.long("filesize")?.takeIf { it > 0 }
            ?: obj.long("filesize_approx")?.takeIf { it > 0 }
        return VideoFormat(
            formatId = id,
            extension = obj.str("ext") ?: "mp4",
            resolution = resolution,
            fps = obj.double("fps"),
            filesize = filesize,
            hasVideo = hasVideo,
            hasAudio = hasAudio,
        )
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.long(key: String): Long? =
        (this[key] as? JsonPrimitive)?.longOrNull

    private fun JsonObject.double(key: String): Double? =
        (this[key] as? JsonPrimitive)?.doubleOrNull
}

class VideoInfoService(
    private val runner: CommandRunner,
    private val toolLocator: ToolLocator,
    private val ytDlpOverride: () -> String = { "" },
    private val authProvider: () -> YoutubeAuth = { YoutubeAuth() },
    private val cookiesFile: () -> File? = { null },
) {
    suspend fun fetch(url: String): VideoInfo = withContext(Dispatchers.IO) {
        val validUrl = UrlValidator.validate(url)
        val ytDlp = toolLocator.findYtDlp(ytDlpOverride())
            ?: throw IllegalStateException("yt-dlp not found. Open Settings to install or locate yt-dlp.")
        val ffmpeg = toolLocator.find(Tool.FFMPEG)
        val deno = toolLocator.find(Tool.DENO)
        val env = toolLocator.toolEnvironment(listOf(ytDlp, ffmpeg, deno))
        val authArgs = YoutubeAuthService.buildArgs(authProvider(), validUrl, cookiesFile())
        val output = StringBuilder()
        val command = listOf(ytDlp.absolutePath) + YtDlpArguments.buildInfoArgs(validUrl, authArgs = authArgs)
        val running = runner.start(command, env, onLine = { line ->
            if (output.isNotEmpty()) output.append('\n')
            output.append(line)
        })
        val exit = running.awaitExit()
        val text = output.toString()
        if (exit != 0) {
            val safe = SecretRedactor.redact(text)
            throw IllegalStateException("Could not load video info: ${safe.lines().takeLast(5).joinToString("\n")}")
        }
        VideoInfoParser.parse(text)
    }
}
