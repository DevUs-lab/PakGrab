package com.umairdevus.pakgrab.engine

import com.umairdevus.pakgrab.model.DownloadMode

/**
 * Picks the engine for a download: [DownloadMode.FILE] goes to the segmented
 * direct HTTP engine, video/audio modes go to yt-dlp.
 */
class RoutingDownloadEngine(
    private val directEngine: DownloadEngine,
    private val ytDlpEngine: DownloadEngine,
) : DownloadEngine {

    override fun start(request: EngineRequest, listener: EngineListener): EngineHandle =
        engineFor(request.mode).start(request, listener)

    fun engineFor(mode: DownloadMode): DownloadEngine = when (mode) {
        DownloadMode.FILE -> directEngine
        DownloadMode.MP4, DownloadMode.MP3 -> ytDlpEngine
    }
}
