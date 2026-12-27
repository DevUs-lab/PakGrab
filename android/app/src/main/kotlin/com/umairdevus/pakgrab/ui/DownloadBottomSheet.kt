package com.umairdevus.pakgrab.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Bottom sheet shown when the user shares a URL to PakGrab.
 *
 * Phase 2 stub: displays the validated URL and dismisses when the sheet is
 * hidden.  Quality selection, thumbnail, MP4/MP3 choice and the actual
 * download trigger will be added in the next job once the info-fetch layer
 * is wired to the ViewModel.
 *
 * @param url       The validated URL to download.
 * @param onDismiss Called when the sheet is dismissed (swipe down or after
 *                  starting a download).  The caller (ShareActivity) finishes
 *                  itself inside this callback.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadBottomSheet(
    url: String,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 16.dp),
        ) {
            Text(
                text = "Download video",
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = url,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            // TODO(Phase 2 — next job): thumbnail, title skeleton, format picker,
            //  MP4/MP3 toggle, and "Start download" button.
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
