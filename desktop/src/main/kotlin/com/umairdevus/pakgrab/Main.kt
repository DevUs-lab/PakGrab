package com.umairdevus.pakgrab

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "PakGrab"
    ) {
        // TODO(Phase 3): Desktop UI composable
        MaterialTheme {
            Text("PakGrab — Phase 3 coming soon")
        }
    }
}
