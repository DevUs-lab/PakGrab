package com.umairdevus.pakgrab

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.umairdevus.pakgrab.ui.MainScreen
import com.umairdevus.pakgrab.ui.SettingsViewModel
import com.umairdevus.pakgrab.ui.theme.PakGrabTheme
import dagger.hilt.android.AndroidEntryPoint

/**
 * Single-activity entry point.
 *
 * Reads the active [com.umairdevus.pakgrab.data.settings.Theme] from
 * [SettingsViewModel] and applies it to [PakGrabTheme] before showing
 * [MainScreen].
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val settingsViewModel: SettingsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            // Collect the stored choice as nullable so nothing composes until
            // DataStore emits the persisted theme — no first-frame flash of the
            // system scheme for users who picked Light or Dark.
            val appTheme by settingsViewModel.themeSelection.collectAsState()
            appTheme?.let { theme ->
                PakGrabTheme(appTheme = theme) {
                    MainScreen()
                }
            }
        }
    }
}
