package com.umairdevus.pakgrab.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.umairdevus.pakgrab.data.engine.VideoQualityOption
import com.umairdevus.pakgrab.data.engine.VpnStatus

/**
 * Full-featured bottom sheet for configuring and starting a download.
 *
 * Shows three distinct states:
 * - **Loading**: animated shimmer skeleton — no blank white areas.
 * - **Loaded**: thumbnail, title, format selector, folder chip, download button.
 * - **Error**: plain-language message, "Copy log", "Retry" and "Download anyway" buttons.
 *
 * @param url       Validated URL passed from [ShareActivity] or [MainActivity].
 * @param onDismiss Called when the sheet is dismissed or after a download starts.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadBottomSheet(
    url: String,
    onDismiss: () -> Unit,
    viewModel: DownloadBottomSheetViewModel = hiltViewModel(),
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val uiState by viewModel.uiState.collectAsState()

    LaunchedEffect(url) {
        viewModel.loadVideoInfo(url)
    }

    // SAF folder picker launcher
    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        if (uri != null) viewModel.setDownloadFolder(uri)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        AnimatedContent(
            targetState = uiState,
            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(180)) },
            label = "sheet_state",
            modifier = Modifier.testTag("download_sheet_content"),
        ) { state ->
            when (state) {
                is SheetUiState.Loading -> SheetLoadingSkeleton()

                is SheetUiState.Loaded -> SheetLoadedContent(
                    state = state,
                    onSelectQuality = { viewModel.selectQuality(it) },
                    onToggleMp4 = { viewModel.setMp4(it) },
                    onPickFolder = {
                        folderPickerLauncher.launch(state.downloadFolderUri)
                    },
                    onDownload = {
                        if (viewModel.startDownload()) onDismiss()
                    },
                )

                is SheetUiState.DirectFile -> SheetDirectFileContent(
                    state = state,
                    onPickFolder = {
                        folderPickerLauncher.launch(state.downloadFolderUri)
                    },
                    onDownload = {
                        if (viewModel.startDirectFileDownload()) onDismiss()
                    },
                )

                is SheetUiState.Error -> SheetErrorContent(
                    rawMessage = state.rawMessage,
                    onRetry = { viewModel.retry() },
                    onDownloadAnyway = {
                        if (viewModel.startDownloadWithFallback()) onDismiss()
                    },
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Loading state — shimmer skeleton
// ---------------------------------------------------------------------------

@Composable
private fun SheetLoadingSkeleton() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 20.dp),
    ) {
        // Thumbnail skeleton — same 16:9 box the loaded state uses.
        ShimmerBox(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(MaterialTheme.shapes.medium),
        )
        Spacer(Modifier.height(16.dp))
        // Title line 1
        ShimmerBox(
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .height(18.dp)
                .clip(MaterialTheme.shapes.extraSmall),
        )
        Spacer(Modifier.height(8.dp))
        // Title line 2
        ShimmerBox(
            modifier = Modifier
                .fillMaxWidth(0.6f)
                .height(18.dp)
                .clip(MaterialTheme.shapes.extraSmall),
        )
        Spacer(Modifier.height(20.dp))
        // Format row skeleton
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ShimmerBox(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(MaterialTheme.shapes.small),
            )
            ShimmerBox(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(MaterialTheme.shapes.small),
            )
        }
        Spacer(Modifier.height(16.dp))
        // Folder chip skeleton
        ShimmerBox(
            modifier = Modifier
                .width(180.dp)
                .height(36.dp)
                .clip(MaterialTheme.shapes.extraLarge),
        )
        Spacer(Modifier.height(20.dp))
        // Download button skeleton
        ShimmerBox(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(MaterialTheme.shapes.extraLarge),
        )
        Spacer(Modifier.height(8.dp))
    }
}

// ShimmerBox is defined in UiCommon.kt and shared across the ui package.

// ---------------------------------------------------------------------------
// Loaded state — full content
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SheetLoadedContent(
    state: SheetUiState.Loaded,
    onSelectQuality: (VideoQualityOption) -> Unit,
    onToggleMp4: (Boolean) -> Unit,
    onPickFolder: () -> Unit,
    onDownload: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 20.dp),
    ) {
        // Thumbnail — fixed 16:9 container reserved up front (also filled with a
        // neutral surface while loading) so the sheet's layout never shifts.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (state.info.thumbnailUrl != null) {
                SubcomposeAsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(state.info.thumbnailUrl)
                        .crossfade(true)
                        .build(),
                    contentDescription = "Video thumbnail",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    loading = {
                        ShimmerBox(modifier = Modifier.fillMaxSize())
                    },
                    error = {
                        Text(
                            text = "No preview",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                )
            } else {
                Text(
                    text = "No preview",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        // Title
        Text(
            text = state.info.title.ifBlank { "Untitled" },
            style = MaterialTheme.typography.titleMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(Modifier.height(16.dp))

        // MP4 / MP3 toggle + quality dropdown in one row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // MP4 / MP3 segmented button
            SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1f)) {
                listOf(true to "MP4", false to "MP3").forEachIndexed { index, (isMp4, label) ->
                    SegmentedButton(
                        selected = state.isMp4 == isMp4,
                        onClick = { onToggleMp4(isMp4) },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = 2),
                        label = { Text(label) },
                    )
                }
            }

            // Quality dropdown — only shown for MP4 mode
            if (state.isMp4 && state.qualityOptions.isNotEmpty()) {
                QualityDropdown(
                    options = state.qualityOptions,
                    selected = state.selectedQuality,
                    onSelect = onSelectQuality,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        if (state.isMp4) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = state.selectedQuality.detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(Modifier.height(16.dp))

        // Folder chip
        val folderLabel = state.downloadFolderUri
            ?.lastPathSegment
            ?.substringAfterLast(':')
            ?.substringAfterLast('/')
            ?.takeIf { it.isNotBlank() }
            ?: "Default folder"

        AssistChip(
            onClick = onPickFolder,
            label = {
                Text(
                    text = folderLabel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Change download folder",
                    modifier = Modifier.size(18.dp),
                )
            },
        )

        Spacer(Modifier.height(20.dp))

        // Download button
        Button(
            onClick = onDownload,
            modifier = Modifier.fillMaxWidth(),
            enabled = !state.isMp4 || state.qualityOptions.isNotEmpty(),
        ) {
            Text("Download")
        }

        Spacer(Modifier.height(8.dp))
    }
}

// ---------------------------------------------------------------------------
// Direct file state — no thumbnail, quality or MP4/MP3 choices
// ---------------------------------------------------------------------------

@Composable
private fun SheetDirectFileContent(
    state: SheetUiState.DirectFile,
    onPickFolder: () -> Unit,
    onDownload: () -> Unit,
) {
    val folderLabel = state.downloadFolderUri
        ?.lastPathSegment
        ?.substringAfterLast(':')
        ?.substringAfterLast('/')
        ?.takeIf { it.isNotBlank() }
        ?: "Default folder"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 20.dp),
    ) {
        Text(
            text = "Direct file",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = state.title,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(Modifier.height(16.dp))

        AssistChip(
            onClick = onPickFolder,
            label = {
                Text(
                    text = folderLabel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Change download folder",
                    modifier = Modifier.size(18.dp),
                )
            },
        )

        Spacer(Modifier.height(20.dp))

        Button(
            onClick = onDownload,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Download file")
        }

        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun QualityDropdown(
    options: List<VideoQualityOption>,
    selected: VideoQualityOption,
    onSelect: (VideoQualityOption) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Text(
                text = selected.label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = Icons.Default.ArrowDropDown,
                contentDescription = "Choose quality",
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(
                                text = option.label,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            if (option.detail.isNotBlank()) {
                                Text(
                                    text = option.detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    },
                    onClick = {
                        onSelect(option)
                        expanded = false
                    },
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Shared helpers
// ---------------------------------------------------------------------------

// formatFileSize lives in UiFormatters.kt and is shared across the ui package.

// ---------------------------------------------------------------------------
// Error state
// ---------------------------------------------------------------------------

@Composable
private fun SheetErrorContent(
    rawMessage: String,
    onRetry: () -> Unit,
    onDownloadAnyway: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val context = androidx.compose.ui.platform.LocalContext.current

    val safeRawMessage = com.umairdevus.pakgrab.data.log.SecretRedactor.redact(rawMessage)
    val userMessage: String = friendlyErrorUserMessage(safeRawMessage, VpnStatus.isVpnActive(context))

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 20.dp),
    ) {
        Text(
            text = "Download failed",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.error,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = userMessage,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(24.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            OutlinedButton(
                onClick = { clipboard.setText(AnnotatedString(safeRawMessage)) },
                modifier = Modifier.weight(1f),
            ) {
                Text("Copy log")
            }
            Button(
                onClick = onRetry,
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text("Retry")
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = onDownloadAnyway,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Download anyway (Best available)")
        }
        Spacer(Modifier.height(8.dp))
    }
}
