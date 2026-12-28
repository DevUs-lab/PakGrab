package com.umairdevus.pakgrab.native

import com.umairdevus.pakgrab.data.AppPaths
import java.io.File

/** Entry point used when the browser launches PakGrab as a native host. */
object NativeHostCli {
    fun run() {
        val paths = AppPaths.default()
        val bridgeFile = File(paths.root, "bridge.json")
        val client = LoopbackBridgeClient(bridgeFile)
        NativeMessagingHost.runLoop(System.`in`, System.out, client)
    }
}
