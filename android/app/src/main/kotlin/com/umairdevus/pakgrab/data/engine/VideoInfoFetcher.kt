package com.umairdevus.pakgrab.data.engine

import android.util.Log
import com.umairdevus.pakgrab.data.auth.YoutubeAuthManager
import com.umairdevus.pakgrab.data.log.SecretRedactor
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Fetches metadata for a URL using yt-dlp's `--dump-json` path.
 *
 * All network I/O is dispatched on [Dispatchers.IO].  The URL is passed
 * through [UrlValidator] before it reaches the library so we never hand
 * a shell-dangerous string to [YoutubeDL].
 */
@Singleton
class VideoInfoFetcher @Inject constructor(
    private val youtubeAuthManager: YoutubeAuthManager,
) {

    /**
     * Returns a [VideoInfo] for [url].
     *
     * @throws IllegalArgumentException if [url] fails validation.
     * @throws com.yausername.youtubedl_android.YoutubeDLException on library errors.
     */
    suspend fun fetch(url: String): VideoInfo = withContext(Dispatchers.IO) {
        UrlValidator.validate(url)
        val request = DownloadRequestBuilder.buildInfo(
            url = url,
            authArgs = youtubeAuthManager.authArgsFor(url),
        )
        val raw = try {
            YoutubeDL.getInstance().getInfo(request)
        } catch (error: Exception) {
            // The library puts yt-dlp stderr in the exception message. Redact
            // any cookie values before writing a diagnostic line to logcat.
            Log.w(
                "VideoInfoFetcher",
                "Metadata fetch failed: ${SecretRedactor.redact(error.message ?: error.javaClass.simpleName)}",
            )
            throw error
        }
        mapToVideoInfo(raw)
    }

    private fun mapToVideoInfo(
        raw: com.yausername.youtubedl_android.mapper.VideoInfo
    ): VideoInfo {
        val formats = raw.formats
            ?.mapNotNull { f ->
                val fId = f.formatId ?: return@mapNotNull null
                val ext = f.ext ?: "mp4"
                val res = when {
                    f.width > 0 && f.height > 0 -> "${f.width}x${f.height}"
                    f.height > 0 -> "${f.height}p"
                    else -> f.format ?: ""
                }
                val filesize = f.fileSize.takeIf { it > 0 }
                    ?: f.fileSizeApproximate.takeIf { it > 0 }
                val hasVideo = f.vcodec?.lowercase() !in setOf("none", "", null)
                val hasAudio = f.acodec?.lowercase() !in setOf("none", "", null)
                VideoFormat(
                    formatId = fId,
                    extension = ext,
                    resolution = res,
                    filesize = filesize,
                    hasAudio = hasAudio,
                    hasVideo = hasVideo,
                )
            }
            ?: emptyList()

        return VideoInfo(
            title = raw.title ?: raw.fulltitle ?: "",
            thumbnailUrl = raw.thumbnail,
            formats = formats,
        )
    }
}

/** Lightweight domain model returned to the UI layer. */
data class VideoInfo(
    val title: String,
    val thumbnailUrl: String?,
    val formats: List<VideoFormat>,
)
