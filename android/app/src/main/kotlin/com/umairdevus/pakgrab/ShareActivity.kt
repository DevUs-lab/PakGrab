package com.umairdevus.pakgrab

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.umairdevus.pakgrab.ShareIntentHandler.ShareResult
import com.umairdevus.pakgrab.data.model.DownloadStatus
import com.umairdevus.pakgrab.data.repository.DownloadRepository
import com.umairdevus.pakgrab.data.settings.SettingsRepository
import com.umairdevus.pakgrab.data.settings.Theme
import com.umairdevus.pakgrab.ui.DownloadBottomSheet
import com.umairdevus.pakgrab.ui.theme.PakGrabTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import javax.inject.Inject

/**
 * Receives ACTION_SEND / text-plain intents (the Android Share menu).
 *
 * Flow:
 * 1. Extract the shared text from the intent.
 * 2. Null / blank text → toast "No link was received" and finish.
 * 3. Not a valid URL   → toast "This doesn't look like a video link" and finish.
 * 4. URL already active in the queue → toast current status and finish.
 * 5. Valid, new URL    → show [DownloadBottomSheet], then finish on dismiss.
 *
 * The activity always finishes itself; it never stays in the back stack.
 */
@AndroidEntryPoint
class ShareActivity : ComponentActivity() {

    @Inject
    lateinit var downloadRepository: DownloadRepository

    @Inject
    lateinit var settingsRepository: SettingsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val sharedText = intent
            ?.takeIf { it.action == Intent.ACTION_SEND }
            ?.getStringExtra(Intent.EXTRA_TEXT)

        when (val result = ShareIntentHandler.handle(sharedText, ::findActiveStatus)) {
            is ShareResult.NullUrl -> {
                showToast(getString(R.string.share_error_no_url))
                finish()
            }
            is ShareResult.NotAUrl -> {
                showToast(getString(R.string.share_error_not_a_url))
                finish()
            }
            is ShareResult.AlreadyDownloading -> {
                showToast(statusMessage(result.status))
                finish()
            }
            is ShareResult.Valid -> {
                setContent {
                    // Same stored DataStore theme as MainActivity, so the shared
                    // bottom sheet matches the theme chosen in Settings. The
                    // nullable emission gates content on the persisted choice,
                    // avoiding a first frame in the system scheme.
                    val themeFlow = remember {
                        settingsRepository.theme.map { it as Theme? }
                    }
                    val appTheme by themeFlow.collectAsState(initial = null)
                    appTheme?.let { theme ->
                        PakGrabTheme(appTheme = theme) {
                            DownloadBottomSheet(
                                url = result.url,
                                onDismiss = { finish() },
                            )
                        }
                    }
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Internal helpers
    // -------------------------------------------------------------------------

    /**
     * Returns the [DownloadStatus] of the first record whose URL matches [url]
     * and whose status is QUEUED, DOWNLOADING or PAUSED; null otherwise.
     *
     * Uses [runBlocking] because onCreate is not a coroutine scope and this
     * check must complete before we choose the UI.  The Room query is a fast
     * indexed lookup, so the blocking call is acceptable here.
     */
    private fun findActiveStatus(url: String): DownloadStatus? = runBlocking {
        downloadRepository.getAll().first()
            .firstOrNull { record ->
                record.url == url &&
                        record.status in setOf(
                            DownloadStatus.QUEUED,
                            DownloadStatus.DOWNLOADING,
                            DownloadStatus.PAUSED,
                        )
            }
            ?.status
    }

    private fun statusMessage(status: DownloadStatus): String = when (status) {
        DownloadStatus.QUEUED      -> getString(R.string.share_already_queued)
        DownloadStatus.DOWNLOADING ->
            getString(R.string.share_already_downloading, "").trimEnd()
        DownloadStatus.PAUSED      -> getString(R.string.share_already_paused)
        else                       -> getString(R.string.share_already_queued)
    }

    private fun showToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }
}
