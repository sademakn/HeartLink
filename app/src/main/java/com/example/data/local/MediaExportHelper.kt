package com.example.data.local

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream

data class PendingMediaStoreTarget(
    val uri: Uri,
    val openOutputStream: () -> OutputStream,
    val finalizeTarget: (success: Boolean) -> Unit
)

object MediaExportHelper {
    private const val IO_BUFFER_BYTES = 256 * 1024

    fun openSourceInputStream(context: Context, sourcePathOrUri: String): InputStream? {
        return runCatching {
            if (sourcePathOrUri.startsWith("content://")) {
                context.contentResolver.openInputStream(Uri.parse(sourcePathOrUri))
            } else {
                File(sourcePathOrUri).takeIf { it.exists() && it.isFile }?.inputStream()
            }
        }.getOrNull()
    }

    fun resolvePlayableUri(context: Context, sourcePathOrUri: String): Uri? {
        return runCatching {
            if (sourcePathOrUri.startsWith("content://")) {
                Uri.parse(sourcePathOrUri)
            } else {
                val file = File(sourcePathOrUri)
                if (!file.exists()) return null
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            }
        }.getOrNull()
    }

    fun isSourceAccessible(context: Context, sourcePathOrUri: String?): Boolean {
        if (sourcePathOrUri.isNullOrBlank()) return false
        return if (sourcePathOrUri.startsWith("content://")) {
            runCatching {
                context.contentResolver.openAssetFileDescriptor(Uri.parse(sourcePathOrUri), "r")?.use { true } ?: false
            }.getOrDefault(false)
        } else {
            val f = File(sourcePathOrUri)
            f.exists() && f.isFile && f.length() > 0L
        }
    }

    suspend fun saveToGallery(
        context: Context,
        sourcePathOrUri: String,
        fileName: String,
        mimeType: String,
        mediaType: String
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val safeName = fileName.ifBlank {
                when (mediaType) {
                    "IMAGE" -> "hearthlink_${System.currentTimeMillis()}.jpg"
                    "VIDEO" -> "hearthlink_${System.currentTimeMillis()}.mp4"
                    "AUDIO" -> "hearthlink_${System.currentTimeMillis()}.m4a"
                    else -> "hearthlink_${System.currentTimeMillis()}.bin"
                }
            }
            val resolvedMime = mimeType.ifBlank {
                when (mediaType) {
                    "IMAGE" -> "image/jpeg"
                    "VIDEO" -> "video/mp4"
                    "AUDIO" -> "audio/mp4"
                    else -> "application/octet-stream"
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val (collection, relPath) = when (mediaType) {
                    "IMAGE" -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI to "${Environment.DIRECTORY_PICTURES}/HearthLink"
                    "VIDEO" -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI to "${Environment.DIRECTORY_MOVIES}/HearthLink"
                    "AUDIO" -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI to "${Environment.DIRECTORY_MUSIC}/HearthLink"
                    else -> MediaStore.Downloads.EXTERNAL_CONTENT_URI to "${Environment.DIRECTORY_DOWNLOADS}/HearthLink"
                }

                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, safeName)
                    put(MediaStore.MediaColumns.MIME_TYPE, resolvedMime)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }

                val itemUri = resolver.insert(collection, values)
                    ?: error("Failed creating MediaStore destination")

                try {
                    openSourceInputStream(context, sourcePathOrUri)?.use { input ->
                        resolver.openOutputStream(itemUri)?.use { out ->
                            input.copyTo(out, IO_BUFFER_BYTES)
                        } ?: error("Failed opening MediaStore output stream")
                    } ?: error("Source media missing")

                    values.clear()
                    values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                    resolver.update(itemUri, values, null, null)
                    itemUri
                } catch (t: Throwable) {
                    runCatching { resolver.delete(itemUri, null, null) }
                    throw t
                }
            } else {
                val baseDir = when (mediaType) {
                    "IMAGE" -> context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)
                    "VIDEO" -> context.getExternalFilesDir(Environment.DIRECTORY_MOVIES)
                    "AUDIO" -> context.getExternalFilesDir(Environment.DIRECTORY_MUSIC)
                    else -> context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                } ?: context.filesDir
                val targetDir = File(baseDir, "HearthLink").apply { mkdirs() }
                val dest = File(targetDir, safeName)
                openSourceInputStream(context, sourcePathOrUri)?.use { input ->
                    dest.outputStream().use { out ->
                        input.copyTo(out, IO_BUFFER_BYTES)
                    }
                } ?: error("Source media missing")
                MediaScannerConnection.scanFile(context, arrayOf(dest.absolutePath), arrayOf(resolvedMime), null)
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", dest)
            }
        }
    }

    suspend fun exportToSafUri(
        context: Context,
        sourcePathOrUri: String,
        destUri: Uri
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            openSourceInputStream(context, sourcePathOrUri)?.use { input ->
                context.contentResolver.openOutputStream(destUri)?.use { out ->
                    input.copyTo(out, IO_BUFFER_BYTES)
                } ?: error("Unable to open chosen file destination")
            } ?: error("Source file unavailable")
            Unit
        }
    }

    fun createMediaStoreStreamTarget(
        context: Context,
        fileName: String,
        mimeType: String,
        mediaType: String
    ): PendingMediaStoreTarget? {
        val safeName = fileName.ifBlank { "hearthlink_${System.currentTimeMillis()}.bin" }
        val resolvedMime = mimeType.ifBlank { "application/octet-stream" }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val (collection, relPath) = when (mediaType) {
                "VIDEO" -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI to "${Environment.DIRECTORY_MOVIES}/HearthLink"
                "IMAGE" -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI to "${Environment.DIRECTORY_PICTURES}/HearthLink"
                else -> MediaStore.Downloads.EXTERNAL_CONTENT_URI to "${Environment.DIRECTORY_DOWNLOADS}/HearthLink"
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, safeName)
                put(MediaStore.MediaColumns.MIME_TYPE, resolvedMime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(collection, values) ?: return null
            return PendingMediaStoreTarget(
                uri = uri,
                openOutputStream = {
                    resolver.openOutputStream(uri) ?: error("Failed opening output stream for $uri")
                },
                finalizeTarget = { success ->
                    if (success) {
                        val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                        runCatching { resolver.update(uri, done, null, null) }
                    } else {
                        runCatching { resolver.delete(uri, null, null) }
                    }
                }
            )
        } else {
            val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
            val dir = File(baseDir, "HearthLink").apply { mkdirs() }
            val dest = File(dir, safeName)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", dest)
            return PendingMediaStoreTarget(
                uri = uri,
                openOutputStream = { dest.outputStream() },
                finalizeTarget = { success ->
                    if (success) {
                        MediaScannerConnection.scanFile(context, arrayOf(dest.absolutePath), arrayOf(resolvedMime), null)
                    } else {
                        runCatching { dest.delete() }
                    }
                }
            )
        }
    }

    fun openWithSystemViewer(
        context: Context,
        sourcePathOrUri: String,
        mimeType: String?
    ): Boolean {
        val uri = resolvePlayableUri(context, sourcePathOrUri) ?: return false
        val resolvedMime = mimeType?.takeIf { it.isNotBlank() } ?: "*/*"
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, resolvedMime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }

    fun shareMessageContent(
        context: Context,
        text: String,
        mediaPathOrUri: String?,
        mimeType: String?
    ): Boolean {
        val cleanText = text.trim()
        val uri = mediaPathOrUri?.let { resolvePlayableUri(context, it) }
        val intent = if (uri != null) {
            val resolvedMime = mimeType?.takeIf { it.isNotBlank() } ?: "*/*"
            Intent(Intent.ACTION_SEND).apply {
                type = resolvedMime
                putExtra(Intent.EXTRA_STREAM, uri)
                if (cleanText.isNotEmpty()) {
                    putExtra(Intent.EXTRA_TEXT, cleanText)
                }
                clipData = ClipData.newRawUri("HearthLink Media", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else if (cleanText.isNotEmpty()) {
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, cleanText)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            return false
        }

        return runCatching {
            context.startActivity(
                Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        }.getOrDefault(false)
    }
}
