package com.umairdevus.pakgrab

import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.umairdevus.pakgrab.native.NativeHostCli
import com.umairdevus.pakgrab.runtime.AppRuntime
import com.umairdevus.pakgrab.ui.PakGrabApp

fun main(args: Array<String>) {
    if (args.contains("--native-host")) {
        NativeHostCli.run()
        return
    }
    val runtime = AppRuntime.create()
    runtime.autoUpdateYtDlp()
    application {
        val state = rememberWindowState(width = 1120.dp, height = 780.dp)
        Window(
            onCloseRequest = {
                runtime.close()
                exitApplication()
            },
            title = "PakGrab",
            state = state,
        ) {
            PakGrabApp(runtime)
        }
    }
}
