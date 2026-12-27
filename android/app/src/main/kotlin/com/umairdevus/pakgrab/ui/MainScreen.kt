package com.umairdevus.pakgrab.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowCircleDown
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector

/** Bottom-nav destination descriptor. */
private data class NavDestination(
    val label: String,
    val icon: ImageVector,
    val contentDescription: String,
)

private val destinations = listOf(
    NavDestination("Downloads", Icons.Default.ArrowCircleDown, "Downloads tab"),
    NavDestination("History", Icons.Default.WatchLater, "History tab"),
    NavDestination("Settings", Icons.Default.Settings, "Settings tab"),
)

/**
 * Root composable that hosts the bottom navigation bar and the three main
 * tab screens: [DownloadListScreen], [HistoryScreen], and [SettingsScreen].
 *
 * Tab selection is remembered across recompositions (not across process death —
 * the app always opens on Downloads, which is intentional).
 */
@Composable
fun MainScreen() {
    var selectedIndex by rememberSaveable { mutableIntStateOf(0) }

    Scaffold(
        bottomBar = {
            NavigationBar {
                destinations.forEachIndexed { index, dest ->
                    NavigationBarItem(
                        selected = selectedIndex == index,
                        onClick = { selectedIndex = index },
                        icon = {
                            Icon(
                                imageVector = dest.icon,
                                contentDescription = dest.contentDescription,
                            )
                        },
                        label = { Text(dest.label) },
                    )
                }
            }
        },
    ) { _ ->
        // Render only the selected tab; the others are discarded (not kept in back-stack).
        // This is simpler and more memory-efficient than NavHost for 3 flat tabs.
        when (selectedIndex) {
            0 -> DownloadListScreen()
            1 -> HistoryScreen()
            2 -> SettingsScreen()
        }
    }
}
