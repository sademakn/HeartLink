package com.example.network.share

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.io.FileInputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.net.URLEncoder
import java.util.Locale
import java.util.UUID

sealed class ByteRangeResult {
    data class FullContent(
        val start: Long,
        val end: Long,
        val totalSize: Long
    ) : ByteRangeResult() {
        val length: Long get() = if (totalSize <= 0L || end < start) 0L else (end - start + 1L)
    }

    data class PartialContent(
        val start: Long,
        val end: Long,
        val totalSize: Long
    ) : ByteRangeResult() {
        val length: Long get() = (end - start + 1L).coerceAtLeast(0L)
    }

    data class Unsatisfiable(val totalSize: Long) : ByteRangeResult()
}

object HttpRangeParser {

    fun parseRangeHeader(rangeHeader: String?, totalSize: Long): ByteRangeResult {
        if (totalSize <= 0L) {
            return if (rangeHeader.isNullOrBlank()) {
                ByteRangeResult.FullContent(0L, -1L, 0L)
            } else {
                ByteRangeResult.Unsatisfiable(0L)
            }
        }
        val raw = rangeHeader?.trim()
        if (raw.isNullOrEmpty()) {
            return ByteRangeResult.FullContent(0L, totalSize - 1L, totalSize)
        }
        if (!raw.startsWith("bytes=", ignoreCase = true)) {
            return ByteRangeResult.FullContent(0L, totalSize - 1L, totalSize)
        }
        val spec = raw.substring(6).substringBefore(',').trim()
        val dashIdx = spec.indexOf('-')
        if (dashIdx < 0) {
            return ByteRangeResult.Unsatisfiable(totalSize)
        }
        val startPart = spec.substring(0, dashIdx).trim()
        val endPart = spec.substring(dashIdx + 1).trim()

        return if (startPart.isEmpty()) {
            // Suffix range: bytes=-<suffixLength>
            val suffix = endPart.toLongOrNull()
            if (suffix == null || suffix <= 0L) {
                ByteRangeResult.Unsatisfiable(totalSize)
            } else {
                val start = (totalSize - suffix).coerceAtLeast(0L)
                ByteRangeResult.PartialContent(start, totalSize - 1L, totalSize)
            }
        } else {
            val start = startPart.toLongOrNull()
            val parsedEnd = if (endPart.isEmpty()) totalSize - 1L else endPart.toLongOrNull()
            if (start == null || parsedEnd == null || start < 0L || start >= totalSize) {
                ByteRangeResult.Unsatisfiable(totalSize)
            } else {
                val clampedEnd = parsedEnd.coerceAtMost(totalSize - 1L)
                if (clampedEnd < start) {
                    ByteRangeResult.Unsatisfiable(totalSize)
                } else {
                    ByteRangeResult.PartialContent(start, clampedEnd, totalSize)
                }
            }
        }
    }
}

data class HostedLanFile(
    val id: String,
    val sourceUriString: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val addedAt: Long,
    val downloadCount: Int = 0,
    val localFilePath: String? = null
) {
    fun buildPath(): String {
        val safeEncoded = URLEncoder.encode(displayName.ifBlank { "file" }, "UTF-8")
            .replace("+", "%20")
        return "/share/$id/$safeEncoded"
    }
}

class LanFileShareManager(
    private val context: Context? = null
) {
    companion object {
        private const val MAX_FOLDER_FILES = 200
        private const val MAX_FOLDER_DEPTH = 3

        fun guessMimeType(name: String, rawMime: String?): String {
            val cleanRaw = rawMime?.trim()?.lowercase(Locale.US)
            if (!cleanRaw.isNullOrBlank() && cleanRaw != "application/octet-stream" && cleanRaw.contains('/')) {
                return cleanRaw
            }
            return when (name.substringAfterLast('.', "").lowercase(Locale.US)) {
                "mp4", "m4v" -> "video/mp4"
                "mkv" -> "video/x-matroska"
                "webm" -> "video/webm"
                "mov" -> "video/quicktime"
                "avi" -> "video/x-msvideo"
                "mp3" -> "audio/mpeg"
                "m4a", "aac" -> "audio/mp4"
                "wav" -> "audio/wav"
                "ogg" -> "audio/ogg"
                "flac" -> "audio/flac"
                "jpg", "jpeg" -> "image/jpeg"
                "png" -> "image/png"
                "webp" -> "image/webp"
                "gif" -> "image/gif"
                "pdf" -> "application/pdf"
                "apk" -> "application/vnd.android.package-archive"
                "zip" -> "application/zip"
                "txt", "log", "md", "csv" -> "text/plain"
                "json" -> "application/json"
                else -> "application/octet-stream"
            }
        }

        fun formatByteSize(bytes: Long): String {
            if (bytes < 0L) return "Unknown"
            if (bytes < 1024L) return "$bytes B"
            val kb = bytes / 1024.0
            if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
            val mb = kb / 1024.0
            if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
            val gb = mb / 1024.0
            return String.format(Locale.US, "%.2f GB", gb)
        }
    }

    private val _hostedFiles = MutableStateFlow<List<HostedLanFile>>(emptyList())
    val hostedFiles: StateFlow<List<HostedLanFile>> = _hostedFiles.asStateFlow()

    fun getFile(id: String): HostedLanFile? {
        return _hostedFiles.value.firstOrNull { it.id == id }
    }

    fun addLocalFile(file: File, mimeType: String? = null): HostedLanFile? {
        if (!file.exists() || !file.isFile) return null
        val uriStr = file.toURI().toString()
        val existing = _hostedFiles.value.firstOrNull { it.localFilePath == file.absolutePath }
        if (existing != null) return existing
        val hosted = HostedLanFile(
            id = UUID.randomUUID().toString().replace("-", "").take(12),
            sourceUriString = uriStr,
            displayName = file.name,
            mimeType = guessMimeType(file.name, mimeType),
            sizeBytes = file.length(),
            addedAt = System.currentTimeMillis(),
            localFilePath = file.absolutePath
        )
        _hostedFiles.update { it + hosted }
        return hosted
    }

    fun addFilesFromUris(uris: List<Uri>): Int {
        val ctx = context ?: return 0
        if (uris.isEmpty()) return 0
        var addedCount = 0
        val newEntries = mutableListOf<HostedLanFile>()
        val existingSources = _hostedFiles.value.map { it.sourceUriString }.toHashSet()

        uris.forEach { uri ->
            runCatching {
                ctx.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val uriStr = uri.toString()
            if (existingSources.contains(uriStr)) return@forEach

            val meta = queryUriMetadata(ctx, uri)
            val entry = HostedLanFile(
                id = UUID.randomUUID().toString().replace("-", "").take(12),
                sourceUriString = uriStr,
                displayName = meta.first,
                mimeType = guessMimeType(meta.first, meta.third),
                sizeBytes = meta.second,
                addedAt = System.currentTimeMillis()
            )
            existingSources.add(uriStr)
            newEntries.add(entry)
            addedCount++
        }

        if (newEntries.isNotEmpty()) {
            _hostedFiles.update { it + newEntries }
        }
        return addedCount
    }

    fun addFolderTreeUri(treeUri: Uri): Int {
        val ctx = context ?: return 0
        runCatching {
            ctx.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return 0

        val collected = mutableListOf<HostedLanFile>()
        val existingSources = _hostedFiles.value.map { it.sourceUriString }.toHashSet()
        collectTreeChildren(
            ctx = ctx,
            treeUri = treeUri,
            parentDocId = rootDocId,
            depth = 0,
            out = collected,
            existingSources = existingSources
        )
        if (collected.isNotEmpty()) {
            _hostedFiles.update { it + collected }
        }
        return collected.size
    }

    private fun collectTreeChildren(
        ctx: Context,
        treeUri: Uri,
        parentDocId: String,
        depth: Int,
        out: MutableList<HostedLanFile>,
        existingSources: MutableSet<String>
    ) {
        if (depth > MAX_FOLDER_DEPTH || out.size >= MAX_FOLDER_FILES) return
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE
        )
        runCatching {
            ctx.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                while (cursor.moveToNext() && out.size < MAX_FOLDER_FILES) {
                    val docId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx) else "shared_file"
                    val rawMime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
                    if (rawMime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        collectTreeChildren(ctx, treeUri, docId, depth + 1, out, existingSources)
                    } else {
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        val docUriStr = docUri.toString()
                        if (existingSources.add(docUriStr)) {
                            val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                                cursor.getLong(sizeIdx)
                            } else {
                                querySizeFallback(ctx, docUri)
                            }
                            out.add(
                                HostedLanFile(
                                    id = UUID.randomUUID().toString().replace("-", "").take(12),
                                    sourceUriString = docUriStr,
                                    displayName = name ?: "shared_file",
                                    mimeType = guessMimeType(name ?: "", rawMime),
                                    sizeBytes = size,
                                    addedAt = System.currentTimeMillis()
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    private fun queryUriMetadata(ctx: Context, uri: Uri): Triple<String, Long, String?> {
        var displayName: String? = null
        var size = -1L
        runCatching {
            ctx.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) displayName = cursor.getString(nameIdx)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                }
            }
        }
        if (size < 0L) {
            size = querySizeFallback(ctx, uri)
        }
        val resolvedName = displayName?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "shared_${System.currentTimeMillis()}"
        val mime = runCatching { ctx.contentResolver.getType(uri) }.getOrNull()
        return Triple(resolvedName, size, mime)
    }

    private fun querySizeFallback(ctx: Context, uri: Uri): Long {
        return runCatching {
            ctx.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                afd.length
            } ?: -1L
        }.getOrDefault(-1L)
    }

    fun resolveActualSize(hosted: HostedLanFile): Long {
        hosted.localFilePath?.let { path ->
            val f = File(path)
            if (f.exists() && f.isFile) return f.length()
        }
        return hosted.sizeBytes
    }

    fun openStreamForRange(hosted: HostedLanFile, offset: Long): InputStream? {
        hosted.localFilePath?.let { path ->
            val file = File(path)
            if (!file.exists() || !file.isFile) return null
            val fis = FileInputStream(file)
            if (offset > 0L) {
                runCatching { fis.channel.position(offset) }
            }
            return fis
        }

        val ctx = context ?: return null
        val uri = runCatching { Uri.parse(hosted.sourceUriString) }.getOrNull() ?: return null

        // Prefer seekable ParcelFileDescriptor so huge video range requests jump instantaneously
        val pfd = runCatching { ctx.contentResolver.openFileDescriptor(uri, "r") }.getOrNull()
        if (pfd != null) {
            return runCatching {
                val fis = FileInputStream(pfd.fileDescriptor)
                if (offset > 0L) {
                    fis.channel.position(offset)
                }
                object : FilterInputStream(fis) {
                    override fun close() {
                        runCatching { super.close() }
                        runCatching { pfd.close() }
                    }
                }
            }.getOrElse {
                runCatching { pfd.close() }
                null
            }
        }

        // Fallback to sequential InputStream skip
        val stream = runCatching { ctx.contentResolver.openInputStream(uri) }.getOrNull() ?: return null
        if (offset > 0L) {
            var remaining = offset
            val discard = ByteArray(16 * 1024)
            while (remaining > 0L) {
                val skipped = runCatching { stream.skip(remaining) }.getOrDefault(0L)
                if (skipped > 0L) {
                    remaining -= skipped
                } else {
                    val toRead = minOf(discard.size.toLong(), remaining).toInt()
                    val r = stream.read(discard, 0, toRead)
                    if (r <= 0) break
                    remaining -= r
                }
            }
        }
        return stream
    }

    fun incrementDownloads(id: String) {
        _hostedFiles.update { list ->
            list.map { if (it.id == id) it.copy(downloadCount = it.downloadCount + 1) else it }
        }
    }

    fun removeFile(id: String) {
        _hostedFiles.update { list -> list.filterNot { it.id == id } }
    }

    fun clearAll() {
        _hostedFiles.value = emptyList()
    }
}
