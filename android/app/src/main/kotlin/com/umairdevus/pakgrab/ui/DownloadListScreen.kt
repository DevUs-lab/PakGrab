package com.umairdevus.pakgrab.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowCircleDown
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.mimeTypes
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.umairdevus.pakgrab.data.engine.UrlValidator
import com.umairdevus.pakgrab.data.model.DownloadRecord
import com.umairdevus.pakgrab.data.model.DownloadStatus

/**
 * Downloads tab — shows active + queued downloads from [DownloadListViewModel].
 *
 * Features:
 * - LazyColumn of download items (stable `record.id` keys) with thumbnail,
 *   progress, speed and ETA.
 * - Per-item action buttons (Pause / Resume / Cancel / Retry).
 * - Empty state with instructions.
 * - Top bar paste button that reads the clipboard and opens [DownloadBottomSheet].
 * - Drag-and-drop text/plain using the Compose dragAndDropTarget modifier.
 * - Tablet layout: when [twoPane] is set (window width > 600 dp) the list sits
 *   next to a detail pane for the selected download.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
fun DownloadListScreen(
    twoPane: Boolean = false,
    viewModel: DownloadListViewModel = hiltViewModel(),
) {
    val downloads by viewModel.downloads.collectAsState()
    val context = LocalContext.current

    var bottomSheetUrl by remember { mutableStateOf<String?>(null) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }

    fun handleUrl(url: String) {
        if (UrlValidator.isValid(url)) {
            bottomSheetUrl = url
        }
    }

    // Drag-and-drop target using Compose 1.7 draganddrop API
    val dropTarget = remember {
        object : DragAndDropTarget {
            override fun onDrop(event: DragAndDropEvent): Boolean {
                val clipData = event.toAndroidDragEvent().clipData ?: return false
                val text = clipData.getItemAt(0)?.text?.toString() ?: return false
                handleUrl(text.trim())
                return true
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Downloads") },
                actions = {
                    IconButton(onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE)
                                as ClipboardManager
                        val text = cm.primaryClip?.getItemAt(0)?.text?.toString()
                        if (!text.isNullOrBlank()) handleUrl(text.trim())
                    }) {
                        Icon(
                            imageVector = Icons.Default.Assignment,
                            contentDescription = "Paste link",
                        )
                    }
                },
            )
        },
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .dragAndDropTarget(
                    shouldStartDragAndDrop = { event ->
                        event.mimeTypes().any { it == "text/plain" }
                    },
                    target = dropTarget,
                ),
        ) {
            if (downloads.isEmpty()) {
                DownloadsEmptyState(modifier = Modifier.align(Alignment.Center))
            } else {
                Row(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        contentPadding = PaddingValues(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(0.dp),
                        modifier = if (twoPane) {
                            Modifier
                                .fillMaxHeight()
                                .weight(0.45f)
                        } else {
                            Modifier.fillMaxSize()
                        },
                    ) {
                        items(downloads, key = { it.id }) { record ->
                            DownloadItem(
                                record = record,
                                selected = twoPane && record.id == selectedId,
                                onClick = if (twoPane) {
                                    { selectedId = record.id }
                                } else {
                                    null
                                },
                                onPause = { viewModel.pause(record.id) },
                                onResume = { viewModel.resume(record) },
                                onCancel = { viewModel.cancel(record.id) },
                                onRetry = { viewModel.retry(record) },
                            )
                        }
                    }

                    if (twoPane) {
                        val selectedRecord = downloads.firstOrNull { it.id == selectedId }
                        HorizontalDivider(
                            modifier = Modifier
                                .fillMaxHeight()
                                .width(1.dp),
                        )
                        if (selectedRecord != null) {
                            DownloadDetailPane(
                                record = selectedRecord,
                                onPause = { viewModel.pause(selectedRecord.id) },
                                onResume = { viewModel.resume(selectedRecord) },
                                onCancel = { viewModel.cancel(selectedRecord.id) },
                                onRetry = { viewModel.retry(selectedRecord) },
                                modifier = Modifier
                                    .weight(0.55f)
                                    .padding(24.dp),
                            )
                        } else {
                            DetailPlaceholder(
                                text = "Select a download to see its details",
                                modifier = Modifier
                                    .weight(0.55f)
                                    .padding(24.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    bottomSheetUrl?.let { url ->
        DownloadBottomSheet(
            url = url,
            onDismiss = { bottomSheetUrl = null },
        )
    }
}

// ---------------------------------------------------------------------------
// Empty state
// ---------------------------------------------------------------------------

@Composable
private fun DownloadsEmptyState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Default.ArrowCircleDown,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(64.dp),
        )
        Spacer(Modifier.height(24.dp))
        Text(
            text = "Paste a link or share a video to start downloading",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

// ---------------------------------------------------------------------------
// Single download item (list pane)
// ---------------------------------------------------------------------------

@Composable
private fun DownloadItem(
    record: DownloadRecord,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    Color.Transparent
                }
            )
            .then(
                if (onClick != null) {
                    Modifier.clickable(onClick = onClick)
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
        ) {
            // Thumbnail — fixed 120×72 dp container so the row never shifts
            // while the image loads.
            Box(
                modifier = Modifier
                    .width(120.dp)
                    .height(72.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                if (record.thumbnailUrl != null) {
                    SubcomposeAsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(record.thumbnailUrl)
                            .crossfade(true)
                            .build(),
                        contentDescription = "Thumbnail",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                        loading = {
                            ShimmerBox(modifier = Modifier.fillMaxSize())
                        },
                        error = {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "?",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                    )
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "?",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = record.title.ifBlank { "Downloading…" },
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                StatusChip(status = record.status)
            }
        }

        // Progress bar + speed / ETA row (only when downloading)
        if (record.status == DownloadStatus.DOWNLOADING || record.status == DownloadStatus.QUEUED) {
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { record.progressPercent / 100f },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val speedMb = record.speedBytesPerSec / 1_000_000.0
                Text(
                    text = if (record.speedBytesPerSec > 0) "%.1f MB/s".format(speedMb) else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = record.etaSeconds?.let { formatEta(it) } ?: "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Compact phones keep the inline action buttons; tablets show them in
        // the detail pane only.
        if (onClick == null) {
            Spacer(Modifier.height(8.dp))
            DownloadActionsRow(
                status = record.status,
                onPause = onPause,
                onResume = onResume,
                onCancel = onCancel,
                onRetry = onRetry,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Detail pane (tablets)
// ---------------------------------------------------------------------------

@Composable
private fun DownloadDetailPane(
    record: DownloadRecord,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        // Fixed 16:9 thumbnail container — same size in loading and loaded
        // states, so nothing below it shifts.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            if (record.thumbnailUrl != null) {
                SubcomposeAsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(record.thumbnailUrl)
                        .crossfade(true)
                        .build(),
                    contentDescription = "Thumbnail",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    loading = { ShimmerBox(modifier = Modifier.fillMaxSize()) },
                    error = { ThumbnailPlaceholder() },
                )
            } else {
                ThumbnailPlaceholder()
            }
        }

        Spacer(Modifier.height(16.dp))
        Text(
            text = record.title.ifBlank { "Downloading…" },
            style = MaterialTheme.typography.titleLarge,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(8.dp))
        StatusChip(status = record.status)

        if (record.status == DownloadStatus.DOWNLOADING || record.status == DownloadStatus.QUEUED) {
            Spacer(Modifier.height(16.dp))
            LinearProgressIndicator(
                progress = { record.progressPercent / 100f },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = downloadProgressCaption(record),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        record.errorMessage?.takeIf { it.isNotBlank() }?.let { message ->
            Spacer(Modifier.height(12.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        Spacer(Modifier.height(16.dp))
        DownloadActionsRow(
            status = record.status,
            onPause = onPause,
            onResume = onResume,
            onCancel = onCancel,
            onRetry = onRetry,
        )
    }
}

@Composable
private fun ThumbnailPlaceholder() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Default.ArrowCircleDown,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DetailPlaceholder(text: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

// ---------------------------------------------------------------------------
// Shared action row (list item on phones, detail pane on tablets)
// ---------------------------------------------------------------------------

@Composable
private fun DownloadActionsRow(
    status: DownloadStatus,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        when (status) {
            DownloadStatus.DOWNLOADING -> {
                OutlinedButton(onClick = onPause) {
                    Icon(Icons.Default.PauseCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Pause")
                }
                OutlinedButton(onClick = onCancel) {
                    Icon(Icons.Default.Cancel, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Cancel")
                }
            }
            DownloadStatus.PAUSED -> {
                Button(onClick = onResume) {
                    Icon(Icons.Default.PlayCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Resume")
                }
                OutlinedButton(onClick = onCancel) {
                    Icon(Icons.Default.Cancel, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Cancel")
                }
            }
            DownloadStatus.QUEUED -> {
                OutlinedButton(onClick = onCancel) {
                    Icon(Icons.Default.Cancel, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Cancel")
                }
            }
            DownloadStatus.FAILED, DownloadStatus.CANCELLED -> {
                Button(onClick = onRetry) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Retry")
                }
            }
            DownloadStatus.COMPLETED -> {
                // Completed items appear in History tab; no actions here.
            }
        }
    }
}

@Composable
private fun StatusChip(status: DownloadStatus) {
    val (label, containerColor) = when (status) {
        DownloadStatus.QUEUED ->
            "Queued" to MaterialTheme.colorScheme.secondaryContainer
        DownloadStatus.DOWNLOADING ->
            "Downloading" to MaterialTheme.colorScheme.primaryContainer
        DownloadStatus.PAUSED ->
            "Paused" to MaterialTheme.colorScheme.tertiaryContainer
        DownloadStatus.COMPLETED ->
            "Completed" to MaterialTheme.colorScheme.primaryContainer
        DownloadStatus.FAILED ->
            "Failed" to MaterialTheme.colorScheme.errorContainer
        DownloadStatus.CANCELLED ->
            "Cancelled" to MaterialTheme.colorScheme.surfaceVariant
    }
    AssistChip(
        onClick = {},
        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
        colors = AssistChipDefaults.assistChipColors(containerColor = containerColor),
    )
}

private fun downloadProgressCaption(record: DownloadRecord): String {
    val speed = if (record.speedBytesPerSec > 0) {
        "%.1f MB/s".format(record.speedBytesPerSec / 1_000_000.0)
    } else {
        ""
    }
    val eta = record.etaSeconds?.let { formatEta(it) } ?: ""
    return listOf(speed, eta).filter { it.isNotBlank() }.joinToString(" · ")
}

private fun formatEta(seconds: Long): String = when {
    seconds >= 3600 -> "%dh %02dm".format(seconds / 3600, (seconds % 3600) / 60)
    seconds >= 60 -> "%dm %02ds".format(seconds / 60, seconds % 60)
    else -> "${seconds}s"
}
