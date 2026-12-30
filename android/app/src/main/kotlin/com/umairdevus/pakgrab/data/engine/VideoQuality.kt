package com.umairdevus.pakgrab.data.engine

/**
 * One quality choice shown in the download sheet.
 *
 * [bucketHeight] is null for "Best available"; otherwise it is one of the
 * standard buckets in [VideoQuality.BUCKETS]. [selector] is the yt-dlp `-f`
 * expression (video-only formats are paired with best audio).
 */
data class VideoQualityOption(
    val label: String,
    val bucketHeight: Int?,
    val format: VideoFormat,
    val selector: String,
    val detail: String,
)

/**
 * Builds quality choices from the formats a site actually returned.
 *
 * Standard buckets are 2160p, 1440p, 1080p, 720p, 480p and 360p. A bucket is
 * only offered when at least one matching video format exists; "Best
 * available" is always first. When the site returns no video formats at all
 * (metadata unavailable), a single safe "Best available" fallback is returned
 * so downloading still works with yt-dlp's default best selector.
 */
object VideoQuality {

    val BUCKETS = listOf(2160, 1440, 1080, 720, 480, 360)
    const val BEST_LABEL = "Best available"
    const val BEST_SELECTOR = "bv*+ba/b"
    const val FALLBACK_DETAIL = "Resolution selected automatically"

    fun options(formats: List<VideoFormat>): List<VideoQualityOption> {
        val videos = formats.filter { it.hasVideo && it.formatId.isNotBlank() }
        if (videos.isEmpty()) return listOf(fallback())

        val best = bestFormat(videos) ?: return listOf(fallback())
        val result = mutableListOf(
            VideoQualityOption(
                label = BEST_LABEL,
                bucketHeight = null,
                format = best,
                selector = BEST_SELECTOR,
                detail = detail(best),
            ),
        )
        BUCKETS.forEach { bucket ->
            val chosen = bestFormat(videos.filter { bucketFor(resolveHeight(it.resolution)) == bucket })
                ?: return@forEach
            result += VideoQualityOption(
                label = "${bucket}p",
                bucketHeight = bucket,
                format = chosen,
                selector = DownloadFormat.videoSelector(chosen.formatId, chosen.hasAudio),
                detail = detail(chosen),
            )
        }
        return result
    }

    /** Returns the yt-dlp selector for [bucketHeight], or null if unavailable. */
    fun selectorForBucket(bucketHeight: Int, formats: List<VideoFormat>): String? {
        val chosen = bestFormat(
            formats.filter {
                it.hasVideo && it.formatId.isNotBlank() &&
                    bucketFor(resolveHeight(it.resolution)) == bucketHeight
            },
        ) ?: return null
        return DownloadFormat.videoSelector(chosen.formatId, chosen.hasAudio)
    }

    fun fallback(): VideoQualityOption = VideoQualityOption(
        label = BEST_LABEL,
        bucketHeight = null,
        format = VideoFormat(
            formatId = "best",
            extension = "mp4",
            resolution = "",
            filesize = null,
            hasAudio = true,
            hasVideo = true,
        ),
        selector = BEST_SELECTOR,
        detail = FALLBACK_DETAIL,
    )

    fun bucketFor(height: Int): Int? = when {
        height >= 2160 -> 2160
        height >= 1440 -> 1440
        height >= 1080 -> 1080
        height >= 720 -> 720
        height >= 480 -> 480
        height >= 360 -> 360
        else -> null
    }

    /** Parse height pixels from strings like "1920x1080", "1080p", or "1080". */
    fun resolveHeight(resolution: String): Int {
        if (resolution.isBlank()) return 0
        val x = resolution.indexOf('x', ignoreCase = true)
        if (x >= 0) return resolution.substring(x + 1).trimEnd('p').toIntOrNull() ?: 0
        return resolution.trimEnd('p').toIntOrNull() ?: 0
    }

    fun detail(format: VideoFormat): String {
        val parts = mutableListOf<String>()
        val resolution = format.resolution.takeIf { it.isNotBlank() }
        if (resolution != null) parts += resolution
        val ext = format.extension.takeIf { it.isNotBlank() }
        if (ext != null) parts += ext.uppercase()
        format.filesize?.takeIf { it > 0 }?.let { parts += "~${formatBytes(it)}" }
        return parts.joinToString(" · ").ifBlank { FALLBACK_DETAIL }
    }

    private fun formatBytes(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return "${round1(kb)} KB"
        val mb = kb / 1024.0
        if (mb < 1024) return "${round1(mb)} MB"
        return "${round1(mb / 1024.0)} GB"
    }

    private fun round1(value: Double): String {
        val rounded = kotlin.math.round(value * 10.0) / 10.0
        return if (rounded == rounded.toLong().toDouble()) rounded.toLong().toString()
        else rounded.toString()
    }

    private fun bestFormat(formats: List<VideoFormat>): VideoFormat? =
        formats.maxWithOrNull(
            compareBy<VideoFormat> { resolveHeight(it.resolution) }
                .thenBy { if (it.hasAudio) 1 else 0 }
                .thenBy { it.filesize ?: 0L }
                .thenBy { if (it.extension.equals("mp4", ignoreCase = true)) 1 else 0 },
        )
}
