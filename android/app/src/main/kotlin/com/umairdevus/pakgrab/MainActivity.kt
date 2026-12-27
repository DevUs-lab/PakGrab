package com.umairdevus.pakgrab

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.umairdevus.pakgrab.ui.theme.PakGrabTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            PakGrabTheme {
                // TODO(Phase 2): Main screen composable
            }
        }
    }
}
