package com.umairdevus.pakgrab.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowCircleDown
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector

/** Bottom-nav / rail destination descriptor. */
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
 * Root composable hosting the three main tab screens:
 * [DownloadListScreen], [HistoryScreen], and [SettingsScreen].
 *
 * Layout adapts to the window size:
 * - Compact (phones): bottom [NavigationBar] and a single content pane.
 * - Expanded (window width > 600 dp — tablets/laptops): a [NavigationRail]
 *   on the start edge, and the Downloads/History screens render themselves as
 *   two panes (list + detail) via their `twoPane` flag.
 *
 * Tab changes animate with a fade + horizontal slide; tab selection is
 * remembered across recompositions (the app intentionally reopens on
 * Downloads after process death).
 */
@Composable
fun MainScreen() {
    var selectedIndex by rememberSaveable { mutableIntStateOf(0) }

    BoxWithConstraints {
        val twoPane = isExpandedWidth(maxWidth.value)

        val content: @Composable () -> Unit = {
            AnimatedContent(
                targetState = selectedIndex,
                transitionSpec = {
                    val forward = targetState > initialState
                    val direction = if (forward) 1 else -1
                    (fadeIn(tween(220)) + slideInHorizontally(tween(220)) { direction * it / 8 })
                        .togetherWith(
                            fadeOut(tween(180)) +
                                    slideOutHorizontally(tween(180)) { -direction * it / 8 }
                        )
                },
                label = "tab_transition",
            ) { index ->
                when (index) {
                    0 -> DownloadListScreen(twoPane = twoPane)
                    1 -> HistoryScreen(twoPane = twoPane)
                    else -> SettingsScreen(twoPane = twoPane)
                }
            }
        }

        if (twoPane) {
            Row(modifier = Modifier.fillMaxSize()) {
                NavigationRail {
                    destinations.forEachIndexed { index, dest ->
                        NavigationRailItem(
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
                Box(modifier = Modifier.fillMaxSize()) {
                    content()
                }
            }
        } else {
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
            ) { innerPadding ->
                Box(modifier = Modifier.padding(innerPadding)) {
                    content()
                }
            }
        }
    }
}
