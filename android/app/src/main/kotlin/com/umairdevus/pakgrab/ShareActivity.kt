package com.umairdevus.pakgrab

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity

class ShareActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val sharedUrl = intent?.getStringExtra(Intent.EXTRA_TEXT)
        // TODO(Phase 2): Show bottom sheet with thumbnail, title, quality and MP4/MP3 choice
        finish()
    }
}
