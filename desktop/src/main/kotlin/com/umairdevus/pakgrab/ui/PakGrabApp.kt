package com.umairdevus.pakgrab.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.FrameWindowScope
import com.umairdevus.pakgrab.auth.YoutubeAuthService
import com.umairdevus.pakgrab.engine.VideoQuality
import com.umairdevus.pakgrab.engine.VideoQualityOption
import com.umairdevus.pakgrab.model.BrowserKind
import com.umairdevus.pakgrab.model.DownloadMode
import com.umairdevus.pakgrab.model.DownloadRecord
import com.umairdevus.pakgrab.model.DownloadStatus
import com.umairdevus.pakgrab.model.ThemeMode
import com.umairdevus.pakgrab.model.YoutubeAuthMode
import com.umairdevus.pakgrab.runtime.AppRuntime
import com.umairdevus.pakgrab.util.ErrorKind
import com.umairdevus.pakgrab.util.ErrorMessages
import com.umairdevus.pakgrab.util.SecretRedactor
import com.umairdevus.pakgrab.util.UrlValidator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.dnd.DropTarget
import java.awt.dnd.DropTargetAdapter
import java.awt.dnd.DropTargetDropEvent
import java.awt.dnd.DnDConstants
import java.awt.datatransfer.DataFlavor
import java.io.File
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

enum class Section(val title: String) {
    DOWNLOADS("Downloads"),
    HISTORY("History"),
    SETTINGS("Settings"),
    ABOUT("About"),
}

@Composable
fun FrameWindowScope.PakGrabApp(runtime: AppRuntime) {
    val settings by runtime.settings.collectAsState()
    val allRecords by runtime.records.collectAsState()
    var section by remember { mutableStateOf(Section.DOWNLOADS) }
    var urlInput by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf(DownloadMode.MP4) }
    var autoSelectedFile by remember { mutableStateOf(false) }
    var inputError by remember { mutableStateOf<String?>(null) }
    var clipboardSuggestion by remember { mutableStateOf<String?>(null) }
    var infoLoading by remember { mutableStateOf(false) }
    var infoError by remember { mutableStateOf<String?>(null) }
    var qualityOptions by remember { mutableStateOf<List<VideoQualityOption>>(emptyList()) }
    var selectedQuality by remember { mutableStateOf<VideoQualityOption?>(null) }
    var fetchedTitle by remember { mutableStateOf<String?>(null) }
    var fetchedThumbnail by remember { mutableStateOf<String?>(null) }
    val currentUrl by rememberUpdatedState(urlInput)

    // Drag and drop links from a browser onto the window.
    val onDroppedUrl by rememberUpdatedState<(String) -> Unit> { dropped ->
        urlInput = dropped
        inputError = null
        clipboardSuggestion = null
        section = Section.DOWNLOADS
    }
    DisposableEffect(window) {
        val target = DropTarget(
            window,
            DnDConstants.ACTION_COPY,
            object : DropTargetAdapter() {
                override fun drop(event: DropTargetDropEvent) {
                    event.acceptDrop(DnDConstants.ACTION_COPY)
                    val text = runCatching {
                        event.transferable.getTransferData(DataFlavor.stringFlavor) as? String
                    }.getOrNull()
                    val found = text?.let { UrlValidator.firstUrl(it) }
                    if (found != null) {
                        onDroppedUrl(found)
                        event.dropComplete(true)
                    } else {
                        event.dropComplete(false)
                    }
                }
            },
        )
        onDispose { runCatching { window.dropTarget = null }.also { target.isActive } }
    }

    // Clipboard detection (polling avoids platform-specific clipboard hooks).
    LaunchedEffect(settings.clipboardDetection) {
        if (!settings.clipboardDetection) {
            clipboardSuggestion = null
            return@LaunchedEffect
        }
        var lastSeen = ""
        while (isActive) {
            val text = withContext(Dispatchers.IO) { Format.clipboardText() }
            if (text != null && text != lastSeen) {
                lastSeen = text
                val candidate = UrlValidator.firstUrl(text)
                clipboardSuggestion = candidate?.takeIf { it != currentUrl }
            }
            delay(1_000L)
        }
    }

    // Direct file links (.zip, .exe, .pdf, media files, ...) switch to File
    // mode automatically; a manual File choice is kept across link changes.
    LaunchedEffect(urlInput) {
        val decision = DownloadInputLogic.modeAfterUrlChange(urlInput, mode, autoSelectedFile)
        autoSelectedFile = decision.autoSelectedFile
        if (decision.mode != mode) mode = decision.mode
    }

    // Fetch formats before downloading so only actually available qualities
    // are shown. If metadata cannot be loaded, the download still works with
    // yt-dlp's sensible Best available default. Direct file downloads skip
    // metadata entirely and use the segmented direct engine.
    LaunchedEffect(urlInput, mode) {
        val raw = urlInput.trim()
        infoLoading = false
        infoError = null
        qualityOptions = emptyList()
        selectedQuality = null
        fetchedTitle = null
        fetchedThumbnail = null
        if (!DownloadInputLogic.shouldFetchInfo(raw, mode)) {
            return@LaunchedEffect
        }
        infoLoading = true
        delay(500L)
        val result = try {
            Result.success(runtime.infoService.fetch(raw))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        }
        result.fold(
            onSuccess = { info ->
                val options = VideoQuality.options(info.formats)
                qualityOptions = options
                selectedQuality = options.first()
                fetchedTitle = info.title.takeIf { it.isNotBlank() && it != "Untitled" }
                fetchedThumbnail = info.thumbnailUrl
                infoError = null
                infoLoading = false
            },
            onFailure = { error ->
                val safe = SecretRedactor.redact(error.message ?: "Could not load video info.")
                val kind = ErrorMessages.classify(safe)
                infoError = if (kind == ErrorKind.UNKNOWN) {
                    "Quality list unavailable — Best available will be used."
                } else {
                    ErrorMessages.friendly(safe, runtime.hasActiveYoutubeAuth())
                }
                val fallback = VideoQuality.fallbackOption()
                qualityOptions = listOf(fallback)
                selectedQuality = fallback
                infoLoading = false
            },
        )
    }

    PakGrabTheme(shouldUseDarkTheme(settings.theme)) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Row(modifier = Modifier.fillMaxSize()) {
                Sidebar(section = section, onSelect = { section = it })
                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    TopBar(section = section)
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        when (section) {
                            Section.DOWNLOADS -> DownloadsScreen(
                                runtime = runtime,
                                allRecords = allRecords,
                                urlInput = urlInput,
                                onUrlChange = { urlInput = it; inputError = null },
                                inputError = inputError,
                                mode = mode,
                                onModeChange = {
                                    mode = it
                                    autoSelectedFile = false
                                },
                                clipboardSuggestion = clipboardSuggestion,
                                onUseClipboard = {
                                    urlInput = clipboardSuggestion.orEmpty()
                                    clipboardSuggestion = null
                                    inputError = null
                                },
                                onDismissClipboard = { clipboardSuggestion = null },
                                onPaste = {
                                    val text = Format.clipboardText()
                                    val found = text?.let { UrlValidator.firstUrl(it) } ?: text?.trim()
                                    if (found.isNullOrBlank()) {
                                        inputError = "Clipboard is empty or has no link."
                                    } else {
                                        urlInput = found
                                        inputError = null
                                        clipboardSuggestion = null
                                    }
                                },
                                infoLoading = infoLoading,
                                infoError = infoError,
                                qualityOptions = qualityOptions,
                                selectedQuality = selectedQuality,
                                onSelectQuality = { selectedQuality = it },
                                onDownload = {
                                    val isFile = mode == DownloadMode.FILE
                                    val formatId = DownloadInputLogic.formatIdFor(mode, selectedQuality?.formatId)
                                    val fileTitle = if (isFile) DownloadInputLogic.filePreviewName(urlInput) else null
                                    val submitted = runtime.submitUrl(
                                        rawUrl = urlInput,
                                        mode = mode,
                                        formatId = formatId,
                                        title = if (isFile) fileTitle else fetchedTitle,
                                        thumbnailUrl = if (isFile) null else fetchedThumbnail,
                                    )
                                    submitted.fold(
                                        onSuccess = {
                                            urlInput = ""
                                            inputError = null
                                            clipboardSuggestion = null
                                        },
                                        onFailure = { error ->
                                            inputError = error.message ?: "Could not start that link."
                                        },
                                    )
                                },
                            )
                            Section.HISTORY -> HistoryScreen(runtime, allRecords)
                            Section.SETTINGS -> SettingsScreen(runtime, settings, allRecords)
                            Section.ABOUT -> AboutScreen()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Sidebar(section: Section, onSelect: (Section) -> Unit) {
    Surface(
        modifier = Modifier.width(190.dp).fillMaxHeight(),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
    ) {
        Column(modifier = Modifier.padding(vertical = 20.dp, horizontal = 12.dp)) {
            Text(
                text = "PakGrab",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
            Text(
                text = "by Umair Saeed",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 10.dp),
            )
            Spacer(Modifier.height(24.dp))
            Section.entries.forEach { item ->
                val selected = item == section
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (selected) MaterialTheme.colorScheme.primaryContainer
                            else Color.Transparent,
                        )
                        .clickable { onSelect(item) }
                        .padding(horizontal = 12.dp, vertical = 11.dp),
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun TopBar(section: Section) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = section.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "Fast, private video downloader",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DownloadsScreen(
    runtime: AppRuntime,
    allRecords: List<DownloadRecord>,
    urlInput: String,
    onUrlChange: (String) -> Unit,
    inputError: String?,
    mode: DownloadMode,
    onModeChange: (DownloadMode) -> Unit,
    clipboardSuggestion: String?,
    onUseClipboard: () -> Unit,
    onDismissClipboard: () -> Unit,
    onPaste: () -> Unit,
    infoLoading: Boolean,
    infoError: String?,
    qualityOptions: List<VideoQualityOption>,
    selectedQuality: VideoQualityOption?,
    onSelectQuality: (VideoQualityOption) -> Unit,
    onDownload: () -> Unit,
) {
    val queue = remember(allRecords) {
        allRecords.filter {
            it.status == DownloadStatus.QUEUED ||
                it.status == DownloadStatus.DOWNLOADING ||
                it.status == DownloadStatus.PAUSED ||
                it.status == DownloadStatus.FAILED
        }.sortedBy { it.createdAt }
    }
    val filePreviewName = if (mode == DownloadMode.FILE) {
        DownloadInputLogic.filePreviewName(urlInput)
    } else {
        null
    }
    Column(modifier = Modifier.fillMaxSize().padding(24.dp)) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = onUrlChange,
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        label = { Text("Video or file link") },
                        placeholder = { Text("Paste a video or file link, or drag and drop it here") },
                        isError = inputError != null,
                    )
                    OutlinedButton(onClick = onPaste) { Text("Paste") }
                    ModeButton("MP4", mode == DownloadMode.MP4) { onModeChange(DownloadMode.MP4) }
                    ModeButton("MP3", mode == DownloadMode.MP3) { onModeChange(DownloadMode.MP3) }
                    ModeButton("File", mode == DownloadMode.FILE) { onModeChange(DownloadMode.FILE) }
                    Button(onClick = onDownload, enabled = urlInput.isNotBlank()) {
                        Text("Download")
                    }
                }
                if (mode == DownloadMode.FILE) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "File",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "${filePreviewName ?: "download"} · multiple connections, pause/resume and automatic retry",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (mode == DownloadMode.MP4) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Quality",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        when {
                            infoLoading -> Text(
                                text = "Checking available qualities…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            qualityOptions.isNotEmpty() -> DesktopQualityPicker(
                                options = qualityOptions,
                                selected = selectedQuality,
                                onSelect = onSelectQuality,
                            )
                            else -> Text(
                                text = "Best available will be selected automatically",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (infoError != null) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = infoError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (inputError != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = inputError,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (clipboardSuggestion != null) {
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "Link found in clipboard: ${clipboardSuggestion}",
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            TextButton(onClick = onUseClipboard) { Text("Use") }
                            TextButton(onClick = onDismissClipboard) { Text("Dismiss") }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        if (queue.isEmpty()) {
            EmptyState(
                title = "No downloads in the queue",
                message = "Paste a link above and press Download. MP4 saves video, MP3 saves audio only, File saves any direct file.",
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(queue, key = { it.id }) { record ->
                    DownloadCard(record = record, runtime = runtime)
                }
            }
        }
    }
}

@Composable
private fun DesktopQualityPicker(
    options: List<VideoQualityOption>,
    selected: VideoQualityOption?,
    onSelect: (VideoQualityOption) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }) {
            Text(selected?.label ?: VideoQuality.BEST_LABEL)
            Text("  ▾")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(option.label, style = MaterialTheme.typography.bodyMedium)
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
    if (selected != null && selected.detail.isNotBlank()) {
        Text(
            text = selected.detail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun speedLimitLabel(kbps: Int): String = when {
    kbps <= 0 -> "Unlimited"
    kbps % 1024 == 0 -> "${kbps / 1024} MB/s"
    else -> "$kbps KB/s"
}

@Composable
private fun ModeButton(label: String, selected: Boolean, onClick: () -> Unit) {
    if (selected) {
        Button(onClick = onClick) { Text(label) }
    } else {
        OutlinedButton(onClick = onClick) { Text(label) }
    }
}

@Composable
private fun DownloadCard(record: DownloadRecord, runtime: AppRuntime) {
    var copied by remember(record.id) { mutableStateOf(false) }
    val authConfigured = runtime.hasActiveYoutubeAuth()
    val safeError = SecretRedactor.redact(record.errorMessage.orEmpty())
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = record.title.ifBlank {
                        if (record.mode == DownloadMode.FILE) {
                            DownloadInputLogic.filePreviewName(record.url) ?: UrlValidator.host(record.url)
                        } else {
                            UrlValidator.host(record.url)
                        }
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (record.mode == DownloadMode.FILE) {
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            text = "FILE",
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                StatusBadge(record.status)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = UrlValidator.redactUrl(record.url),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (record.status == DownloadStatus.DOWNLOADING || record.status == DownloadStatus.QUEUED) {
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(
                    progress = { (record.progressPercent / 100.0).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                )
                Spacer(Modifier.height(8.dp))
                val details = buildList {
                    if (record.status == DownloadStatus.QUEUED) add("Waiting for a free slot")
                    else {
                        add("${String.format("%.1f", record.progressPercent)}%")
                        Format.bytesPerSecond(record.speedBytesPerSec).takeIf { it.isNotEmpty() }?.let { add(it) }
                        Format.eta(record.etaSeconds).takeIf { it.isNotEmpty() }?.let { add("ETA $it") }
                    }
                }.joinToString("  ·  ")
                Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (record.status == DownloadStatus.PAUSED) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Paused at ${String.format("%.1f", record.progressPercent)}% — partial file kept.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (record.status == DownloadStatus.FAILED) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = ErrorMessages.friendly(record.errorMessage.orEmpty(), authConfigured, runtime.isVpnActive()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                if (safeError.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = safeError,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                when (record.status) {
                    DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> {
                        OutlinedButton(onClick = { runtime.controller.pause(record.id) }) { Text("Pause") }
                        TextButton(onClick = { runtime.controller.cancel(record.id) }) { Text("Cancel") }
                    }
                    DownloadStatus.PAUSED -> {
                        Button(onClick = { runtime.controller.resume(record.id) }) { Text("Resume") }
                        OutlinedButton(onClick = { runtime.controller.cancel(record.id) }) { Text("Cancel") }
                        TextButton(onClick = { runtime.controller.remove(record.id) }) { Text("Remove") }
                    }
                    DownloadStatus.FAILED -> {
                        Button(onClick = { runtime.controller.retry(record.id) }) { Text("Retry") }
                        OutlinedButton(onClick = {
                            val log = buildString {
                                appendLine(ErrorMessages.friendly(record.errorMessage.orEmpty(), authConfigured, runtime.isVpnActive()))
                                appendLine("Link: ${UrlValidator.redactUrl(record.url)}")
                                appendLine("Error: $safeError")
                                append(runtime.logger.readFor(record.id).joinToString("\n"))
                            }
                            Format.copyToClipboard(log)
                            copied = true
                        }) { Text(if (copied) "Copied" else "Copy log") }
                        TextButton(onClick = { runtime.controller.remove(record.id) }) { Text("Remove") }
                    }
                    else -> Unit
                }
            }
        }
    }
}

@Composable
private fun HistoryScreen(runtime: AppRuntime, allRecords: List<DownloadRecord>) {
    var query by remember { mutableStateOf("") }
    var debouncedQuery by remember { mutableStateOf("") }
    LaunchedEffect(query) {
        delay(300L)
        debouncedQuery = query
    }
    val history = remember(allRecords, debouncedQuery) {
        val base = allRecords.filter {
            it.status == DownloadStatus.COMPLETED ||
                it.status == DownloadStatus.FAILED ||
                it.status == DownloadStatus.CANCELLED
        }
        val needle = debouncedQuery.trim().lowercase()
        val filtered = if (needle.isEmpty()) base else base.filter {
            it.title.lowercase().contains(needle) || it.url.lowercase().contains(needle)
        }
        filtered.sortedByDescending { it.createdAt }
    }
    Column(modifier = Modifier.fillMaxSize().padding(24.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Search history") },
            placeholder = { Text("Search by title or link") },
        )
        Spacer(Modifier.height(16.dp))
        if (allRecords.none {
                it.status == DownloadStatus.COMPLETED ||
                    it.status == DownloadStatus.FAILED ||
                    it.status == DownloadStatus.CANCELLED
            }
        ) {
            EmptyState("No history yet", "Finished, cancelled and failed downloads will appear here.")
        } else if (history.isEmpty()) {
            EmptyState("No matching downloads", "Try a different title or link.")
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(history, key = { it.id }) { record ->
                    HistoryRow(record, runtime)
                }
            }
        }
    }
}

@Composable
private fun HistoryRow(record: DownloadRecord, runtime: AppRuntime) {
    val authConfigured = runtime.hasActiveYoutubeAuth()
    val safeError = SecretRedactor.redact(record.errorMessage.orEmpty())
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = record.title.ifBlank {
                        if (record.mode == DownloadMode.FILE) {
                            DownloadInputLogic.filePreviewName(record.url) ?: UrlValidator.host(record.url)
                        } else {
                            UrlValidator.host(record.url)
                        }
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(10.dp))
                StatusBadge(record.status)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = UrlValidator.redactUrl(record.url),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = buildString {
                    append(Format.date(record.completedAt ?: record.createdAt))
                    append("  ·  ")
                    append(
                        when (record.mode) {
                            DownloadMode.MP4 -> "MP4"
                            DownloadMode.MP3 -> "MP3"
                            DownloadMode.FILE -> "File"
                        },
                    )
                    if (record.filePath.isNotBlank()) {
                        append("  ·  ")
                        append(record.filePath)
                    }
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (record.status == DownloadStatus.FAILED) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = ErrorMessages.friendly(record.errorMessage.orEmpty(), authConfigured, runtime.isVpnActive()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (record.status == DownloadStatus.COMPLETED && record.filePath.isNotBlank()) {
                    OutlinedButton(onClick = {
                        val file = File(record.filePath)
                        val folder = file.parentFile ?: file
                        runCatching {
                            if (folder.exists()) {
                                java.awt.Desktop.getDesktop().open(folder)
                            }
                        }
                    }) { Text("Open folder") }
                }
                if (record.status == DownloadStatus.FAILED) {
                    Button(onClick = { runtime.controller.retry(record.id) }) { Text("Retry") }
                }
                TextButton(onClick = {
                    val log = buildString {
                        appendLine(ErrorMessages.friendly(record.errorMessage.orEmpty(), authConfigured, runtime.isVpnActive()))
                        appendLine("Link: ${UrlValidator.redactUrl(record.url)}")
                        appendLine("Error: $safeError")
                        append(runtime.logger.readFor(record.id).joinToString("\n"))
                    }
                    Format.copyToClipboard(log)
                }) { Text("Copy log") }
                TextButton(onClick = { runtime.controller.remove(record.id) }) { Text("Remove") }
            }
        }
    }
}

@Composable
private fun SettingsScreen(runtime: AppRuntime, settings: com.umairdevus.pakgrab.model.AppSettings, allRecords: List<DownloadRecord>) {
    val scope = rememberCoroutineScope()
    var updateBusy by remember { mutableStateOf(false) }
    var updateMessage by remember { mutableStateOf<String?>(null) }
    var authBusy by remember { mutableStateOf(false) }
    var authMessage by remember { mutableStateOf<String?>(null) }
    var authIsError by remember { mutableStateOf(false) }
    var selectedBrowser by remember { mutableStateOf(settings.youtubeAuth.browser) }
    var selectedProfile by remember { mutableStateOf(settings.youtubeAuth.browserProfile) }
    var profileMenuOpen by remember { mutableStateOf(false) }
    val profiles = remember(selectedBrowser) { YoutubeAuthService.discoverProfiles(selectedBrowser) }
    val ytDlp = runtime.toolLocator.findYtDlp(settings.ytDlpPath)
    val ffmpeg = runtime.toolLocator.find(com.umairdevus.pakgrab.engine.Tool.FFMPEG)
    val deno = runtime.toolLocator.find(com.umairdevus.pakgrab.engine.Tool.DENO)
    val folderLabel = settings.downloadFolder.ifBlank { runtime.paths.defaultDownloadDir.absolutePath }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        SettingsCard("Download folder") {
            Text(folderLabel, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    val chooser = JFileChooser(File(folderLabel).let { if (it.exists()) it else File(System.getProperty("user.home")) })
                    chooser.fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                    chooser.dialogTitle = "Choose download folder"
                    if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                        chooser.selectedFile?.let { dir ->
                            runtime.settingsStore.update { it.copy(downloadFolder = dir.absolutePath) }
                        }
                    }
                }) { Text("Choose folder") }
                TextButton(onClick = {
                    runtime.settingsStore.update { it.copy(downloadFolder = "") }
                }) { Text("Use default") }
            }
        }

        SettingsCard("Appearance") {
            Text("Theme", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { mode ->
                    ModeButton(mode.name.lowercase().replaceFirstChar { it.uppercase() }, settings.theme == mode) {
                        runtime.settingsStore.update { it.copy(theme = mode) }
                    }
                }
            }
        }

        SettingsCard("Downloads") {
            Text("Several downloads at once", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = {
                    runtime.settingsStore.update { it.copy(concurrentDownloads = (it.concurrentDownloads - 1).coerceAtLeast(1)) }
                }) { Text("−") }
                Text("${settings.concurrentDownloads}", fontWeight = FontWeight.SemiBold)
                OutlinedButton(onClick = {
                    runtime.settingsStore.update { it.copy(concurrentDownloads = (it.concurrentDownloads + 1).coerceAtMost(5)) }
                }) { Text("+") }
                Text("at the same time", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(12.dp))
            Text("Parallel connections per download", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = {
                    runtime.settingsStore.update {
                        it.copy(fragmentConnections = (it.fragmentConnections - 1).coerceAtLeast(1))
                    }
                }) { Text("−") }
                Text("${settings.fragmentConnections}", fontWeight = FontWeight.SemiBold)
                OutlinedButton(onClick = {
                    runtime.settingsStore.update {
                        it.copy(fragmentConnections = (it.fragmentConnections + 1).coerceAtMost(32))
                    }
                }) { Text("+") }
                Text(
                    "1–32 · more can be faster",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(12.dp))
            ToggleRow(
                title = "Clipboard detection",
                description = "Show a suggestion when a video link is copied.",
                checked = settings.clipboardDetection,
                onCheckedChange = { value -> runtime.settingsStore.update { it.copy(clipboardDetection = value) } },
            )
            ToggleRow(
                title = "Auto-update yt-dlp",
                description = "Download the latest verified engine in the background.",
                checked = settings.autoUpdateYtDlp,
                onCheckedChange = { value -> runtime.settingsStore.update { it.copy(autoUpdateYtDlp = value) } },
            )
            ToggleRow(
                title = "Notifications",
                description = "Show a desktop notification when a download finishes or fails.",
                checked = settings.notificationsEnabled,
                onCheckedChange = { value -> runtime.settingsStore.update { it.copy(notificationsEnabled = value) } },
            )
        }

        SettingsCard("Speed limit") {
            Text("Maximum download speed", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0, 256, 512, 1024).forEach { kbps ->
                    ModeButton(speedLimitLabel(kbps), settings.speedLimitKbps == kbps) {
                        runtime.settingsStore.update { it.copy(speedLimitKbps = kbps) }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(2048, 5120, 10240).forEach { kbps ->
                    ModeButton(speedLimitLabel(kbps), settings.speedLimitKbps == kbps) {
                        runtime.settingsStore.update { it.copy(speedLimitKbps = kbps) }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (settings.speedLimitKbps <= 0) {
                    "No speed limit. Applies to video and file downloads."
                } else {
                    "About ${speedLimitLabel(settings.speedLimitKbps)} per second. Applies to video and file downloads."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SettingsCard("YouTube Authentication") {
            Text(
                text = "Status: ${YoutubeAuthService.statusLabel(settings.youtubeAuth, runtime.paths.cookiesFile)}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Cookies give access to your YouTube account and must be kept private. PakGrab reads them only on this PC, never uploads them, and never displays or logs cookie values. Only use cookies from an account you own, and download only content you have permission to save.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(14.dp))
            Text("Import from browser", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BrowserKind.entries.forEach { browser ->
                    ModeButton(browser.label, selectedBrowser == browser) {
                        selectedBrowser = browser
                        selectedProfile = ""
                        authMessage = null
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box {
                    OutlinedButton(onClick = { profileMenuOpen = true }, enabled = !authBusy) {
                        Text("Profile: ${selectedProfile.ifBlank { "Default (auto)" }}")
                    }
                    DropdownMenu(
                        expanded = profileMenuOpen,
                        onDismissRequest = { profileMenuOpen = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("Default (auto)") },
                            onClick = {
                                selectedProfile = ""
                                profileMenuOpen = false
                            },
                        )
                        profiles.forEach { profile ->
                            DropdownMenuItem(
                                text = { Text(profile) },
                                onClick = {
                                    selectedProfile = profile
                                    profileMenuOpen = false
                                },
                            )
                        }
                    }
                }
                Button(
                    enabled = !authBusy,
                    onClick = {
                        authBusy = true
                        authMessage = null
                        scope.launch {
                            val result = runtime.validateYoutubeBrowserCookies(selectedBrowser, selectedProfile)
                            if (result.ok) {
                                runtime.setYoutubeBrowserAuth(selectedBrowser, selectedProfile)
                            }
                            authBusy = false
                            authIsError = !result.ok
                            authMessage = result.message
                        }
                    },
                ) { Text(if (authBusy) "Checking…" else "Use browser cookies") }
            }
            Spacer(Modifier.height(14.dp))
            Text("Import cookies.txt", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Select a Netscape-format cookies.txt file exported from your own browser. It is copied to PakGrab's private app data folder.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = !authBusy,
                    onClick = {
                        val chooser = JFileChooser().apply {
                            dialogTitle = "Choose Netscape cookies.txt"
                            fileSelectionMode = JFileChooser.FILES_ONLY
                            fileFilter = FileNameExtensionFilter("Netscape cookies.txt", "txt")
                        }
                        if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                            val source = chooser.selectedFile ?: return@OutlinedButton
                            authBusy = true
                            authMessage = null
                            scope.launch {
                                val result = withContext(Dispatchers.IO) { runtime.importYoutubeCookies(source) }
                                authBusy = false
                                authIsError = !result.ok
                                authMessage = result.message
                            }
                        }
                    },
                ) { Text("Import cookies.txt") }
                if (settings.youtubeAuth.mode != YoutubeAuthMode.NONE || runtime.paths.cookiesFile.exists()) {
                    TextButton(
                        enabled = !authBusy,
                        onClick = {
                            runtime.removeYoutubeAuth()
                            selectedProfile = ""
                            authIsError = false
                            authMessage = "Saved YouTube authentication was removed."
                        },
                    ) { Text("Remove authentication") }
                }
            }
            if (authMessage != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = authMessage!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (authIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Tips: sign in to YouTube in your browser first. If browser import fails with a locked database, close the browser completely and retry. Recent Chrome/Edge/Brave versions may encrypt cookies in a way yt-dlp cannot read; in that case export youtube.com cookies as cookies.txt with a browser extension, import it here, then delete the exported file. Keep cookies.txt private and never share it.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SettingsCard("Tools") {
            ToolLine("yt-dlp", ytDlp?.absolutePath ?: "Not found")
            ToolLine("FFmpeg", ffmpeg?.absolutePath ?: "Not found (needed for MP3 and merging)")
            ToolLine("Deno", deno?.absolutePath ?: "Not found (needed for YouTube)")
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = settings.ytDlpPath,
                onValueChange = { value -> runtime.settingsStore.update { it.copy(ytDlpPath = value) } },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Custom yt-dlp path (optional)") },
                placeholder = { Text("Leave empty to use bundled tool or PATH") },
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = {
                        updateBusy = true
                        updateMessage = null
                        scope.launch {
                            val result = runtime.updater.update()
                            updateBusy = false
                            updateMessage = result.message
                        }
                    },
                    enabled = !updateBusy,
                ) { Text(if (updateBusy) "Updating…" else "Check for yt-dlp update") }
                OutlinedButton(onClick = {
                    runCatching {
                        runtime.paths.logsDir.mkdirs()
                        java.awt.Desktop.getDesktop().open(runtime.paths.logsDir)
                    }
                }) { Text("Open logs") }
            }
            if (updateMessage != null) {
                Spacer(Modifier.height(8.dp))
                Text(updateMessage!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        SettingsCard("Storage") {
            Text(
                text = "${allRecords.size} saved download(s) in this profile.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(description, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        androidx.compose.material3.Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ToolLine(name: String, status: String) {
    Column(modifier = Modifier.padding(vertical = 3.dp)) {
        Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        Text(status, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AboutScreen() {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("PakGrab", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        Text("PakGrab by Umair Saeed", style = MaterialTheme.typography.titleMedium)
        Text("Version 0.1.0", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        SettingsCard("Developer") {
            Text("Umair Saeed", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text("umairdevus@gmail.com", style = MaterialTheme.typography.bodyMedium)
            Text("Pakistan", style = MaterialTheme.typography.bodyMedium)
        }
        SettingsCard("License and limits") {
            Text(
                "PakGrab is free software licensed under GPL-3.0. It uses yt-dlp, FFmpeg and Deno under their own licenses.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "DRM-protected services such as Netflix or Prime Video are not supported. Download only videos you have permission to save. Some sites block VPN addresses; try another server or exclude PakGrab with split tunneling.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        SettingsCard("Credits") {
            Text("Download engine: yt-dlp", style = MaterialTheme.typography.bodySmall)
            Text("Media conversion: FFmpeg", style = MaterialTheme.typography.bodySmall)
            Text("JavaScript runtime for YouTube: Deno", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun EmptyState(title: String, message: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.widthIn(max = 420.dp).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun StatusBadge(status: DownloadStatus) {
    val (label, bg, fg) = when (status) {
        DownloadStatus.QUEUED -> Triple("Queued", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
        DownloadStatus.DOWNLOADING -> Triple("Downloading", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
        DownloadStatus.PAUSED -> Triple("Paused", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
        DownloadStatus.COMPLETED -> Triple("Completed", Color(0xFFD7F2E3), Color(0xFF0A3D25))
        DownloadStatus.FAILED -> Triple("Failed", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
        DownloadStatus.CANCELLED -> Triple("Cancelled", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Surface(shape = RoundedCornerShape(999.dp), color = bg) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = fg,
        )
    }
}
