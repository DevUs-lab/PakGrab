package com.umairdevus.pakgrab.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.umairdevus.pakgrab.BuildConfig
import com.umairdevus.pakgrab.data.auth.YoutubeCookieRules
import com.umairdevus.pakgrab.data.settings.SettingsRepository
import com.umairdevus.pakgrab.data.settings.Theme

/**
 * Settings tab.
 *
 * - Concurrent downloads slider (1–5) wired to [SettingsRepository].
 * - Default download folder picker (SAF ACTION_OPEN_DOCUMENT_TREE).
 * - Theme selector (System / Light / Dark).
 * - "Check for yt-dlp update" button with result snackbar.
 * - About section with developer details and app version.
 * - Tablet layout: when [twoPane] is set (window width > 600 dp) the settings
 *   column is capped at a readable width and centered, so the rail layout's
 *   content width stays consistent with the Downloads/History tabs.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    twoPane: Boolean = false,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val concurrentDownloads by viewModel.concurrentDownloads.collectAsState()
    val downloadFolder by viewModel.downloadFolder.collectAsState()
    val theme by viewModel.theme.collectAsState()
    val updateState by viewModel.updateState.collectAsState()
    val youtubeAuthConfigured by viewModel.youtubeAuthConfigured.collectAsState()
    val youtubeAuthUiState by viewModel.youtubeAuthUiState.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }

    // Show snackbar when update finishes
    LaunchedEffect(updateState) {
        if (updateState is UpdateState.Done) {
            snackbarHostState.showSnackbar(
                message = (updateState as UpdateState.Done).message,
                duration = SnackbarDuration.Short,
            )
            viewModel.clearUpdateState()
        }
    }

    // SAF folder picker
    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        if (uri != null) viewModel.setDownloadFolder(uri)
    }

    // SAF cookies.txt picker (read once into private no-backup storage)
    val cookiesPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) viewModel.importYoutubeCookies(uri)
    }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Settings") })
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (twoPane) {
                            Modifier.widthIn(max = 720.dp)
                        } else {
                            Modifier
                        }
                    )
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
            // ---- Concurrent downloads ----
            SectionHeader("Downloads")
            Text(
                text = "Concurrent downloads: $concurrentDownloads",
                style = MaterialTheme.typography.bodyMedium,
            )
            Slider(
                value = concurrentDownloads.toFloat(),
                onValueChange = { viewModel.setConcurrentDownloads(it.toInt()) },
                valueRange = SettingsRepository.MIN_CONCURRENT_DOWNLOADS.toFloat()..
                        SettingsRepository.MAX_CONCURRENT_DOWNLOADS.toFloat(),
                steps = SettingsRepository.MAX_CONCURRENT_DOWNLOADS -
                        SettingsRepository.MIN_CONCURRENT_DOWNLOADS - 1,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(16.dp))

            // ---- Download folder ----
            Text(
                text = "Download folder",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(4.dp))
            OutlinedButton(
                onClick = { folderPickerLauncher.launch(null) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                val label = downloadFolder
                    .takeIf { it.isNotBlank() }
                    ?.let { Uri.parse(it) }
                    ?.lastPathSegment
                    ?.substringAfterLast(':')
                    ?.substringAfterLast('/')
                    ?.takeIf { it.isNotBlank() }
                    ?: "Default folder"
                Text(label)
            }

            Spacer(Modifier.height(24.dp))
            HorizontalDivider()
            Spacer(Modifier.height(16.dp))

            // ---- YouTube Authentication ----
            SectionHeader("YouTube Authentication")
            Text(
                text = YoutubeCookieRules.statusLabel(youtubeAuthConfigured),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Cookies give access to your YouTube account and must be kept private. Import a Netscape cookies.txt exported from your own signed-in browser. PakGrab stores it only in private app storage excluded from backups, sends it only for YouTube URLs, never uploads it, and never shows or logs cookie values.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = { cookiesPickerLauncher.launch(arrayOf("*/*")) },
                    enabled = youtubeAuthUiState !is YoutubeAuthUiState.Working,
                ) {
                    Text("Import cookies.txt")
                }
                if (youtubeAuthUiState is YoutubeAuthUiState.Working) {
                    Spacer(Modifier.padding(start = 12.dp))
                    CircularProgressIndicator(modifier = Modifier.padding(start = 8.dp))
                }
            }
            if (youtubeAuthConfigured) {
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = { viewModel.removeYoutubeCookies() },
                    enabled = youtubeAuthUiState !is YoutubeAuthUiState.Working,
                ) {
                    Text("Remove authentication")
                }
            }
            (youtubeAuthUiState as? YoutubeAuthUiState.Result)?.let { result ->
                Spacer(Modifier.height(8.dp))
                Text(
                    text = result.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (result.isError) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Android cannot read desktop browser profiles directly. In a browser where you are signed in to YouTube, export youtube.com cookies as a Netscape cookies.txt (for example with a cookies.txt browser extension), transfer the file to your phone, and import it here. Delete the exported file afterwards. If YouTube still asks you to sign in, or returns HTTP 429/400, wait a few minutes before retrying instead of retrying repeatedly.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(24.dp))
            HorizontalDivider()
            Spacer(Modifier.height(16.dp))

            // ---- Theme ----
            SectionHeader("Appearance")
            Text("Theme", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            Row {
                Theme.entries.forEach { option ->
                    val selected = option == theme
                    if (selected) {
                        Button(
                            onClick = { viewModel.setTheme(option) },
                            modifier = Modifier.padding(end = 8.dp),
                        ) {
                            Text(option.name.lowercase().replaceFirstChar { it.uppercase() })
                        }
                    } else {
                        OutlinedButton(
                            onClick = { viewModel.setTheme(option) },
                            modifier = Modifier.padding(end = 8.dp),
                        ) {
                            Text(option.name.lowercase().replaceFirstChar { it.uppercase() })
                        }
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
            HorizontalDivider()
            Spacer(Modifier.height(16.dp))

            // ---- yt-dlp update ----
            SectionHeader("Engine")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = { viewModel.checkForYtDlpUpdate() },
                    enabled = updateState !is UpdateState.Running,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Check for yt-dlp update")
                }
                if (updateState is UpdateState.Running) {
                    Spacer(Modifier.padding(start = 12.dp))
                    CircularProgressIndicator(modifier = Modifier.padding(start = 8.dp))
                }
            }

            Spacer(Modifier.height(24.dp))
            HorizontalDivider()
            Spacer(Modifier.height(16.dp))

            // ---- About ----
            SectionHeader("About")
            AboutRow(label = "App", value = "PakGrab by Umair Saeed")
            AboutRow(label = "Email", value = "umairdevus@gmail.com")
            AboutRow(label = "Country", value = "Pakistan")
            AboutRow(label = "Tagline", value = "Download videos from anywhere")
            AboutRow(label = "Version", value = BuildConfig.VERSION_NAME)

            Spacer(Modifier.height(32.dp))
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

@Composable
private fun AboutRow(label: String, value: String) {
    Column(modifier = Modifier.padding(vertical = 4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}
