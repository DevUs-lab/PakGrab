package com.umairdevus.pakgrab.data.engine

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Log
import com.umairdevus.pakgrab.data.settings.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Copies a finished download into a user-visible location:
 * 1. the folder chosen in Settings via SAF, when set and still writable;
 * 2. otherwise the public Downloads/PakGrab folder (MediaStore on API 29+).
 *
 * The app-private copy is kept so History can reopen the file safely.
 */
@Singleton
class DownloadExporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
) {

    suspend fun publish(source: File, mimeType: String): String? {
        if (!source.exists()) return null

        val folderPref = settingsRepository.downloadFolder.first()
        if (folderPref.isNotBlank()) {
            val treeResult = runCatching {
                exportToTree(source, mimeType, Uri.parse(folderPref))
            }.onFailure {
                Log.w(TAG, "Could not save to chosen folder, falling back to Downloads", it)
            }.getOrNull()
            if (!treeResult.isNullOrBlank()) return treeResult
        }

        return runCatching {
            exportToPublicDownloads(source, mimeType)
        }.onFailure {
            Log.w(TAG, "Could not publish download to public Downloads", it)
        }.getOrNull()
    }

    private fun exportToTree(source: File, mimeType: String, treeUri: Uri): String? {
        if (treeUri.scheme != "content") return null
        val resolver = context.contentResolver
        val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
        val newUri = DocumentsContract.createDocument(resolver, parentUri, mimeType, source.name) ?: return null
        try {
            resolver.openOutputStream(newUri)?.use { out ->
                source.inputStream().use { input -> input.copyTo(out) }
            } ?: error("Could not open chosen folder for writing")
            return newUri.toString()
        } catch (t: Throwable) {
            runCatching { DocumentsContract.deleteDocument(resolver, newUri) }
            throw t
        }
    }

    private fun exportToPublicDownloads(source: File, mimeType: String): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, source.name)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/PakGrab")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(collection, values) ?: return null
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    source.inputStream().use { input -> input.copyTo(out) }
                } ?: error("Could not open MediaStore output")
                val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
                return uri.toString()
            } catch (t: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw t
            }
        }

        // Android 7-9: direct write needs WRITE_EXTERNAL_STORAGE (declared with
        // maxSdkVersion=28); the caller falls back to the private copy if denied.
        @Suppress("DEPRECATION")
        val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val dir = File(downloadsDir, "PakGrab")
        if (!dir.exists() && !dir.mkdirs()) return null
        val target = DownloadOutput.uniqueFile(dir, source.nameWithoutExtension, source.extension)
        source.copyTo(target)
        MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), arrayOf(mimeType), null)
        return target.absolutePath
    }

    private companion object {
        const val TAG = "DownloadExporter"
    }
}
