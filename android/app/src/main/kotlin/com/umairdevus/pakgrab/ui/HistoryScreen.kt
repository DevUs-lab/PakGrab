package com.umairdevus.pakgrab.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.umairdevus.pakgrab.data.model.DownloadRecord
import java.io.File
import java.text.DateFormat
import java.util.Date

/**
 * History tab — shows completed/failed/cancelled downloads with debounced search.
 *
 * Search is debounced 300 ms inside [HistoryViewModel] via `debounce(300)` on the
 * search searchFlow, using `DownloadRepository.search(query)` (parameterized Room query).
 *
 * When [twoPane] is set (window width > 600 dp) the list sits next to a detail
 * pane for the selected record.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    twoPane: Boolean = false,
    viewModel: HistoryViewModel = hiltViewModel(),
) {
    val history by viewModel.history.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("History") })
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
        ) {
            // Search bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { viewModel.setSearchQuery(it) },
                placeholder = { Text("Search downloads…") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Search",
                    )
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )

            if (history.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    HistoryEmptyState()
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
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
                        items(history, key = { it.id }) { record ->
                            HistoryItem(
                                record = record,
                                selected = twoPane && record.id == selectedId,
                                onClick = if (twoPane) {
                                    { selectedId = record.id }
                                } else {
                                    null
                                },
                                onDelete = { viewModel.delete(record) },
                                onReDownload = { viewModel.reDownload(record) },
                            )
                        }
                    }

                    if (twoPane) {
                        val selectedRecord = history.firstOrNull { it.id == selectedId }
                        HorizontalDivider(
                            modifier = Modifier
                                .fillMaxHeight()
                                .width(1.dp),
                        )
                        if (selectedRecord != null) {
                            HistoryDetailPane(
                                record = selectedRecord,
                                onDelete = { viewModel.delete(selectedRecord) },
                                onReDownload = { viewModel.reDownload(selectedRecord) },
                                modifier = Modifier
                                    .weight(0.55f)
                                    .padding(24.dp),
                            )
                        } else {
                            Column(
                                modifier = Modifier
                                    .weight(0.55f)
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Text(
                                    text = "Select a download to see its details",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Empty state
// ---------------------------------------------------------------------------

@Composable
private fun HistoryEmptyState() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.padding(32.dp),
    ) {
        Icon(
            imageVector = Icons.Default.WatchLater,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(64.dp),
        )
        Spacer(Modifier.height(24.dp))
        Text(
            text = "No downloads yet",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

// ---------------------------------------------------------------------------
// Single history item (list pane)
// ---------------------------------------------------------------------------

@Composable
private fun HistoryItem(
    record: DownloadRecord,
    onDelete: () -> Unit,
    onReDownload: () -> Unit,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val context = LocalContext.current

    Row(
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
        verticalAlignment = Alignment.Top,
    ) {
        // Thumbnail — fixed 80×60 dp container, lazy-loaded with Coil.
        Box(
            modifier = Modifier
                .width(80.dp)
                .height(60.dp)
                .clip(MaterialTheme.shapes.small)
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            if (record.thumbnailUrl != null) {
                SubcomposeAsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(record.thumbnailUrl)
                        .crossfade(true)
                        .build(),
                    contentDescription = "Thumbnail",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    loading = { ShimmerBox(modifier = Modifier.fillMaxSize()) },
                    error = { HistoryThumbnailPlaceholder() },
                )
            } else {
                HistoryThumbnailPlaceholder()
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = record.title.ifBlank { "Unknown title" },
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = historyMetadata(record),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                // Compact phones keep inline actions; tablets show them in the
                // detail pane only.
                if (onClick == null) {
                    HistoryActions(
                        record = record,
                        context = context,
                        onDelete = onDelete,
                        onReDownload = onReDownload,
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Detail pane (tablets)
// ---------------------------------------------------------------------------

@Composable
private fun HistoryDetailPane(
    record: DownloadRecord,
    onDelete: () -> Unit,
    onReDownload: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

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
                    model = ImageRequest.Builder(context)
                        .data(record.thumbnailUrl)
                        .crossfade(true)
                        .build(),
                    contentDescription = "Thumbnail",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    loading = { ShimmerBox(modifier = Modifier.fillMaxSize()) },
                    error = { HistoryThumbnailPlaceholder() },
                )
            } else {
                HistoryThumbnailPlaceholder()
            }
        }

        Spacer(Modifier.height(16.dp))
        Text(
            text = record.title.ifBlank { "Unknown title" },
            style = MaterialTheme.typography.titleLarge,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = historyMetadata(record),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        record.errorMessage?.takeIf { it.isNotBlank() }?.let { message ->
            Spacer(Modifier.height(8.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            fileOf(record)?.let {
                Button(onClick = { openDownloadedFile(context, record) }) {
                    Icon(
                        imageVector = Icons.Default.Folder,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Open file")
                }
            }
            OutlinedButton(onClick = onReDownload) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text("Re-download")
            }
            OutlinedButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.width(6.dp))
                Text("Delete")
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Shared helpers
// ---------------------------------------------------------------------------

@Composable
private fun HistoryActions(
    record: DownloadRecord,
    context: android.content.Context,
    onDelete: () -> Unit,
    onReDownload: () -> Unit,
) {
    // Open button — only if the file actually exists
    if (fileOf(record) != null) {
        IconButton(
            onClick = { openDownloadedFile(context, record) },
            modifier = Modifier.size(36.dp),
        ) {
            Icon(
                imageVector = Icons.Default.Folder,
                contentDescription = "Open file",
                modifier = Modifier.size(18.dp),
            )
        }
    }
    IconButton(
        onClick = onDelete,
        modifier = Modifier.size(36.dp),
    ) {
        Icon(
            imageVector = Icons.Default.Delete,
            contentDescription = "Delete",
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.error,
        )
    }
    IconButton(
        onClick = onReDownload,
        modifier = Modifier.size(36.dp),
    ) {
        Icon(
            imageVector = Icons.Default.Refresh,
            contentDescription = "Re-download",
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun HistoryThumbnailPlaceholder() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Default.PlayCircle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
    }
}

/** Returns the downloaded [File] when its path is set and the file exists. */
private fun fileOf(record: DownloadRecord): File? =
    if (record.filePath.isNotBlank()) File(record.filePath).takeIf { it.exists() } else null

/** Launches an ACTION_VIEW chooser for the downloaded file via FileProvider. */
private fun openDownloadedFile(context: android.content.Context, record: DownloadRecord) {
    val file = fileOf(record) ?: return
    val uri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.provider",
        file,
    )
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "video/*")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "Open with"))
}

private fun historyMetadata(record: DownloadRecord): String = buildString {
    append(record.format.uppercase())
    if (record.completedAt != null) {
        append(" · ")
        append(
            DateFormat.getDateInstance(DateFormat.SHORT)
                .format(Date(record.completedAt))
        )
    }
    val file = if (record.filePath.isNotBlank()) File(record.filePath) else null
    if (file != null && file.exists()) {
        append(" · ")
        append(historyFormatFileSize(file.length()))
    }
}

private fun historyFormatFileSize(bytes: Long): String = when {
    bytes >= 1_000_000_000L -> "%.1f GB".format(bytes / 1_000_000_000.0)
    bytes >= 1_000_000L -> "%.1f MB".format(bytes / 1_000_000.0)
    bytes >= 1_000L -> "%.0f KB".format(bytes / 1_000.0)
    else -> "$bytes B"
}
