package com.umairdevus.pakgrab.util

import com.umairdevus.pakgrab.model.AppSettings
import com.umairdevus.pakgrab.model.BrowserKind
import com.umairdevus.pakgrab.model.DownloadMode
import com.umairdevus.pakgrab.model.DownloadRecord
import com.umairdevus.pakgrab.model.DownloadStatus
import com.umairdevus.pakgrab.model.ThemeMode
import com.umairdevus.pakgrab.model.YoutubeAuth
import com.umairdevus.pakgrab.model.YoutubeAuthMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/** JSON encoding/decoding for the app's local data files. */
object JsonCodec {

    fun encodeRecords(records: List<DownloadRecord>): String =
        buildJsonArray { records.forEach { add(recordToJson(it)) } }.toString()

    fun decodeRecords(text: String): List<DownloadRecord> {
        if (text.isBlank()) return emptyList()
        val array = Json.parseToJsonElement(text).jsonArray
        return array.mapNotNull { element ->
            runCatching { recordFromJson(element.jsonObject) }.getOrNull()
        }
    }

    fun encodeSettings(settings: AppSettings): String = buildJsonObject {
        put("theme", settings.theme.name)
        put("downloadFolder", settings.downloadFolder)
        put("concurrentDownloads", settings.concurrentDownloads)
        put("fragmentConnections", settings.fragmentConnections)
        put("speedLimitKbps", settings.speedLimitKbps)
        put("clipboardDetection", settings.clipboardDetection)
        put("autoUpdateYtDlp", settings.autoUpdateYtDlp)
        put("notificationsEnabled", settings.notificationsEnabled)
        put("ytDlpPath", settings.ytDlpPath)
        put("youtubeAuth", buildJsonObject {
            put("mode", settings.youtubeAuth.mode.name)
            put("browser", settings.youtubeAuth.browser.name)
            put("profile", settings.youtubeAuth.browserProfile)
        })
    }.toString()

    fun decodeSettings(text: String, defaults: AppSettings = AppSettings()): AppSettings {
        if (text.isBlank()) return defaults
        return runCatching {
            val obj = Json.parseToJsonElement(text).jsonObject
            AppSettings(
                theme = obj.str("theme")?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                    ?: defaults.theme,
                downloadFolder = obj.str("downloadFolder") ?: defaults.downloadFolder,
                concurrentDownloads = (obj.int("concurrentDownloads") ?: defaults.concurrentDownloads)
                    .coerceIn(1, 5),
                fragmentConnections = (obj.int("fragmentConnections") ?: defaults.fragmentConnections)
                    .coerceIn(1, 32),
                speedLimitKbps = (obj.int("speedLimitKbps") ?: defaults.speedLimitKbps)
                    .coerceIn(0, AppSettings.MAX_SPEED_LIMIT_KBPS),
                clipboardDetection = obj.bool("clipboardDetection")
                    ?: defaults.clipboardDetection,
                autoUpdateYtDlp = obj.bool("autoUpdateYtDlp") ?: defaults.autoUpdateYtDlp,
                notificationsEnabled = obj.bool("notificationsEnabled")
                    ?: defaults.notificationsEnabled,
                ytDlpPath = obj.str("ytDlpPath") ?: defaults.ytDlpPath,
                youtubeAuth = (obj["youtubeAuth"] as? JsonObject)?.let { auth ->
                    YoutubeAuth(
                        mode = auth.str("mode")?.let { runCatching { YoutubeAuthMode.valueOf(it) }.getOrNull() }
                            ?: defaults.youtubeAuth.mode,
                        browser = auth.str("browser")?.let { runCatching { BrowserKind.valueOf(it) }.getOrNull() }
                            ?: defaults.youtubeAuth.browser,
                        browserProfile = auth.str("profile") ?: defaults.youtubeAuth.browserProfile,
                    )
                } ?: defaults.youtubeAuth,
            )
        }.getOrDefault(defaults)
    }

    private fun recordToJson(record: DownloadRecord): JsonObject = buildJsonObject {
        put("id", record.id)
        put("url", record.url)
        put("title", record.title)
        put("thumbnailUrl", record.thumbnailUrl)
        put("mode", record.mode.name)
        put("formatId", record.formatId)
        put("referrer", record.referrer)
        put("suggestedFilename", record.suggestedFilename)
        put("filePath", record.filePath)
        put("status", record.status.name)
        put("progressPercent", record.progressPercent)
        put("speedBytesPerSec", record.speedBytesPerSec)
        put("etaSeconds", record.etaSeconds)
        put("createdAt", record.createdAt)
        put("completedAt", record.completedAt)
        put("errorMessage", record.errorMessage)
    }

    private fun recordFromJson(obj: JsonObject): DownloadRecord = DownloadRecord(
        id = obj.str("id") ?: error("missing id"),
        url = obj.str("url") ?: error("missing url"),
        title = obj.str("title") ?: "",
        thumbnailUrl = obj.str("thumbnailUrl"),
        mode = obj.str("mode")?.let { runCatching { DownloadMode.valueOf(it) }.getOrNull() }
            ?: DownloadMode.MP4,
        formatId = obj.str("formatId"),
        referrer = obj.str("referrer"),
        suggestedFilename = obj.str("suggestedFilename"),
        filePath = obj.str("filePath") ?: "",
        status = obj.str("status")?.let { runCatching { DownloadStatus.valueOf(it) }.getOrNull() }
            ?: DownloadStatus.QUEUED,
        progressPercent = obj.double("progressPercent") ?: 0.0,
        speedBytesPerSec = obj.long("speedBytesPerSec") ?: 0L,
        etaSeconds = obj.long("etaSeconds"),
        createdAt = obj.long("createdAt") ?: System.currentTimeMillis(),
        completedAt = obj.long("completedAt"),
        errorMessage = obj.str("errorMessage"),
    )

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.int(key: String): Int? =
        (this[key] as? JsonPrimitive)?.intOrNull

    private fun JsonObject.long(key: String): Long? =
        (this[key] as? JsonPrimitive)?.longOrNull

    private fun JsonObject.double(key: String): Double? =
        (this[key] as? JsonPrimitive)?.doubleOrNull

    private fun JsonObject.bool(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.booleanOrNull
}
