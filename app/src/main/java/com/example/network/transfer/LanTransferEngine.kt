package com.example.network.transfer

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.network.discovery.LanPortAllocator
import com.example.network.security.LanSecurityManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.nio.ByteBuffer
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

sealed class LocalTransferSource {
    abstract val totalBytes: Long

    data class FileSource(
        val file: File,
        override val totalBytes: Long
    ) : LocalTransferSource()

    data class ContentUriSource(
        val uri: Uri,
        override val totalBytes: Long
    ) : LocalTransferSource()
}

data class TransferProgress(
    val messageId: String,
    val bytesTransferred: Long,
    val totalBytes: Long,
    val speedBytesPerSec: Long
) {
    val fraction: Float
        get() = if (totalBytes <= 0L) 0f else (bytesTransferred.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
}

/**
 * Dedicated multi-stream LAN TCP transfer server & parallel range client.
 * Streams files of unlimited size (e.g. 10 GB+ movies) across up to 4 concurrent sockets
 * using O(1) seekable FileChannel reads and bounded in-memory chunk reordering (~24 MB max RAM).
 */
class LanTransferEngine(
    private val context: Context?,
    val securityManager: LanSecurityManager = LanSecurityManager()
) {
    companion object {
        private const val TAG = "LanTransferEngine"
        const val DEFAULT_TRANSFER_PORT = 8992
        private const val MAX_PORT_ATTEMPTS = 64
        private const val CHUNK_SIZE_BYTES = 4L * 1024L * 1024L // 4 MB parallel segments
        private const val SOCKET_BUFFER_BYTES = 1024 * 1024 // 1 MB TCP socket buffers
        private const val STREAM_IO_BUFFER_BYTES = 256 * 1024 // 256 KB read/write chunks
        private const val MAX_PARALLEL_STREAMS = 4
        private const val MAX_IN_FLIGHT_CHUNKS = 6 // <= 24 MB reorder buffer ceiling
        private const val MAX_CHUNK_RETRIES = 3
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sources = ConcurrentHashMap<String, LocalTransferSource>()
    private val activeTransfers = ConcurrentHashMap<String, ActiveTransferHandle>()

    private class ActiveTransferHandle(
        val cancelled: AtomicBoolean = AtomicBoolean(false),
        val sockets: MutableSet<Socket> = Collections.synchronizedSet(HashSet())
    ) {
        fun cancel() {
            cancelled.set(true)
            synchronized(sockets) {
                sockets.forEach { s -> runCatching { s.close() } }
                sockets.clear()
            }
        }
    }

    @Volatile
    var fallbackFileProvider: ((String) -> File?)? = null

    @Volatile
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    private val _activePort = MutableStateFlow(DEFAULT_TRANSFER_PORT)
    val activePort: StateFlow<Int> = _activePort.asStateFlow()

    private val _progressMap = MutableStateFlow<Map<String, TransferProgress>>(emptyMap())
    val progressMap: StateFlow<Map<String, TransferProgress>> = _progressMap.asStateFlow()

    fun registerFileSource(mediaId: String, file: File) {
        if (!file.exists() || !file.isFile) return
        sources[mediaId] = LocalTransferSource.FileSource(file, file.length())
    }

    fun registerUriSource(mediaId: String, uri: Uri, totalBytes: Long) {
        sources[mediaId] = LocalTransferSource.ContentUriSource(uri, totalBytes)
    }

    fun unregisterSource(mediaId: String) {
        sources.remove(mediaId)
    }

    @Synchronized
    fun startServer(
        preferredPort: Int = DEFAULT_TRANSFER_PORT,
        excludedPorts: Set<Int> = emptySet(),
        onPortBound: ((Int) -> Unit)? = null
    ) {
        if (serverSocket != null && acceptJob?.isActive == true) {
            onPortBound?.invoke(_activePort.value)
            return
        }
        val tried = excludedPorts.toMutableSet()
        var boundSocket: ServerSocket? = null
        var boundPort: Int? = null

        for (attempt in 0 until MAX_PORT_ATTEMPTS) {
            val candidate = LanPortAllocator.findAvailablePort(
                preferredPort = preferredPort + attempt,
                maxAttempts = MAX_PORT_ATTEMPTS,
                excludedPorts = tried
            )
            tried.add(candidate)
            val attemptSock = runCatching {
                ServerSocket().apply {
                    reuseAddress = true
                    receiveBufferSize = SOCKET_BUFFER_BYTES
                    bind(InetSocketAddress("0.0.0.0", candidate), 64)
                }
            }.getOrNull()
            if (attemptSock != null) {
                boundSocket = attemptSock
                boundPort = attemptSock.localPort
                break
            }
        }

        if (boundSocket == null || boundPort == null) {
            runCatching { Log.e(TAG, "Failed to bind LanTransferEngine ServerSocket") }
            return
        }

        serverSocket = boundSocket
        _activePort.value = boundPort
        onPortBound?.invoke(boundPort)
        runCatching { Log.i(TAG, "LanTransferEngine TCP server listening on :$boundPort") }

        acceptJob = scope.launch {
            while (isActive && !boundSocket.isClosed) {
                val client = runCatching { boundSocket.accept() }.getOrNull() ?: break
                launch { handleIncomingClient(client) }
            }
        }
    }

    @Synchronized
    fun stopServer() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        activeTransfers.values.forEach { it.cancel() }
        activeTransfers.clear()
        _progressMap.value = emptyMap()
    }

    fun cancelTransfer(messageId: String) {
        activeTransfers.remove(messageId)?.cancel()
        _progressMap.update { it - messageId }
    }

    private fun handleIncomingClient(socket: Socket) {
        socket.use { client ->
            runCatching {
                client.soTimeout = 30_000
                client.tcpNoDelay = true
                client.sendBufferSize = SOCKET_BUFFER_BYTES
                client.receiveBufferSize = SOCKET_BUFFER_BYTES

                val remoteIp = client.inetAddress?.hostAddress ?: "0.0.0.0"
                val out = BufferedOutputStream(client.getOutputStream(), STREAM_IO_BUFFER_BYTES)
                if (!securityManager.allowRequestFrom(remoteIp, maxRequestsPer10Sec = 1000)) {
                    writeHttpError(out, 429, "Too Many Requests")
                    return
                }

                val requestLine = readHttpHeaderBlock(client.getInputStream())
                    ?.lineSequence()
                    ?.firstOrNull()
                    ?.trim()
                if (requestLine.isNullOrBlank()) {
                    writeHttpError(out, 400, "Bad Request")
                    return
                }

                val parts = requestLine.split(" ")
                if (parts.size < 2 || parts[0].uppercase() != "GET") {
                    writeHttpError(out, 405, "Method Not Allowed")
                    return
                }

                val target = parts[1]
                val qIdx = target.indexOf('?')
                val path = if (qIdx >= 0) target.substring(0, qIdx) else target
                val query = if (qIdx >= 0) target.substring(qIdx + 1) else ""
                if (!path.startsWith("/transfer/")) {
                    writeHttpError(out, 404, "Not Found")
                    return
                }

                val mediaId = path.removePrefix("/transfer/")
                val params = parseQuery(query)
                val offset = params["offset"]?.toLongOrNull() ?: 0L
                val reqLength = params["length"]?.toLongOrNull() ?: 0L

                val verified = securityManager.verifyTransferRequest(
                    mediaId = mediaId,
                    offset = offset,
                    length = reqLength,
                    tsStr = params["ts"],
                    nonce = params["nonce"],
                    sig = params["sig"]
                )
                if (!verified) {
                    writeHttpError(out, 401, "Unauthorized")
                    return
                }

                val source = resolveSource(mediaId)
                if (source == null) {
                    writeHttpError(out, 404, "Not Found")
                    return
                }

                val total = source.totalBytes
                val safeOffset = offset.coerceIn(0L, total)
                val available = (total - safeOffset).coerceAtLeast(0L)
                val toSend = if (reqLength > 0L) minOf(reqLength, available) else available

                val header = buildString {
                    append("HTTP/1.1 200 OK\r\n")
                    append("Content-Type: application/octet-stream\r\n")
                    append("Content-Length: ").append(toSend).append("\r\n")
                    append("X-Total-Bytes: ").append(total).append("\r\n")
                    append("Connection: close\r\n\r\n")
                }
                out.write(header.toByteArray(Charsets.US_ASCII))
                if (toSend > 0L) {
                    streamSourceRange(source, safeOffset, toSend, out)
                }
                out.flush()
            }.onFailure { err ->
                runCatching { Log.d(TAG, "Transfer client serve error: ${err.message}") }
            }
        }
    }

    private fun resolveSource(mediaId: String): LocalTransferSource? {
        sources[mediaId]?.let { return it }
        val file = fallbackFileProvider?.invoke(mediaId) ?: return null
        if (!file.exists() || !file.isFile) return null
        val src = LocalTransferSource.FileSource(file, file.length())
        sources[mediaId] = src
        return src
    }

    private fun streamSourceRange(
        source: LocalTransferSource,
        offset: Long,
        length: Long,
        out: OutputStream
    ) {
        when (source) {
            is LocalTransferSource.FileSource -> {
                FileInputStream(source.file).use { fis ->
                    val channel = fis.channel
                    channel.position(offset)
                    copyChannelRange(channel, length, out)
                }
            }

            is LocalTransferSource.ContentUriSource -> {
                val resolver = requireNotNull(context) { "Android Context required for content:// URIs" }.contentResolver
                val pfd = resolver.openFileDescriptor(source.uri, "r")
                if (pfd != null) {
                    pfd.use { fd ->
                        FileInputStream(fd.fileDescriptor).use { fis ->
                            val channel = fis.channel
                            val seeked = runCatching {
                                channel.position(offset)
                                true
                            }.getOrDefault(false)
                            if (seeked) {
                                copyChannelRange(channel, length, out)
                            } else {
                                streamInputStreamRange(resolver.openInputStream(source.uri), offset, length, out)
                            }
                        }
                    }
                } else {
                    streamInputStreamRange(resolver.openInputStream(source.uri), offset, length, out)
                }
            }
        }
    }

    private fun copyChannelRange(
        channel: java.nio.channels.FileChannel,
        length: Long,
        out: OutputStream
    ) {
        val buf = ByteArray(STREAM_IO_BUFFER_BYTES)
        val bb = ByteBuffer.wrap(buf)
        var remaining = length
        while (remaining > 0L) {
            bb.clear()
            if (remaining < bb.limit()) {
                bb.limit(remaining.toInt())
            }
            val read = channel.read(bb)
            if (read <= 0) break
            out.write(buf, 0, read)
            remaining -= read
        }
    }

    private fun streamInputStreamRange(
        input: InputStream?,
        offset: Long,
        length: Long,
        out: OutputStream
    ) {
        if (input == null) throw IOException("Unable to open input stream for URI")
        input.use { stream ->
            var skipped = 0L
            val skipBuf = ByteArray(64 * 1024)
            while (skipped < offset) {
                val want = minOf(skipBuf.size.toLong(), offset - skipped).toInt()
                val n = stream.read(skipBuf, 0, want)
                if (n < 0) break
                skipped += n
            }
            val buf = ByteArray(STREAM_IO_BUFFER_BYTES)
            var remaining = length
            while (remaining > 0L) {
                val want = minOf(buf.size.toLong(), remaining).toInt()
                val n = stream.read(buf, 0, want)
                if (n < 0) break
                out.write(buf, 0, n)
                remaining -= n
            }
        }
    }

    /**
     * Downloads an arbitrarily large file (bytes to 10+ GB) over up to 4 parallel TCP range streams,
     * writing sequentially through a bounded reorder buffer directly to [openOutputStream].
     */
    suspend fun downloadParallel(
        messageId: String,
        host: String,
        port: Int,
        mediaId: String,
        totalBytes: Long,
        openOutputStream: () -> OutputStream
    ): Boolean = withContext(Dispatchers.IO) {
        if (totalBytes <= 0L || !securityManager.isValidMediaId(mediaId) || port <= 0) {
            return@withContext false
        }

        val handle = ActiveTransferHandle()
        activeTransfers.put(messageId, handle)?.cancel()

        val bytesWritten = AtomicLong(0L)
        val startedMs = System.currentTimeMillis()
        val lastEmitMs = AtomicLong(0L)

        fun updateProgress(force: Boolean = false) {
            val now = System.currentTimeMillis()
            val prev = lastEmitMs.get()
            if (force || now - prev >= 140L) {
                if (lastEmitMs.compareAndSet(prev, now) || force) {
                    val elapsedSec = ((now - startedMs).coerceAtLeast(1L)).toDouble() / 1000.0
                    val done = bytesWritten.get()
                    val speed = (done.toDouble() / elapsedSec).toLong().coerceAtLeast(0L)
                    _progressMap.update {
                        it + (messageId to TransferProgress(messageId, done, totalBytes, speed))
                    }
                }
            }
        }

        updateProgress(force = true)

        return@withContext try {
            val numChunks = ((totalBytes + CHUNK_SIZE_BYTES - 1L) / CHUNK_SIZE_BYTES).toInt().coerceAtLeast(1)
            val concurrency = minOf(MAX_PARALLEL_STREAMS, numChunks)
            val nextClaimIdx = AtomicInteger(0)
            val nextWriteIdx = AtomicInteger(0)
            val reorderMap = ConcurrentHashMap<Int, ByteArray>()
            val workerError = AtomicBoolean(false)

            openOutputStream().use { rawOut ->
                val out = BufferedOutputStream(rawOut, STREAM_IO_BUFFER_BYTES)

                coroutineScope {
                    val writerJob = launch {
                        while (nextWriteIdx.get() < numChunks && !handle.cancelled.get() && !workerError.get()) {
                            val idx = nextWriteIdx.get()
                            val chunkBytes = reorderMap.remove(idx)
                            if (chunkBytes != null) {
                                out.write(chunkBytes)
                                bytesWritten.addAndGet(chunkBytes.size.toLong())
                                nextWriteIdx.incrementAndGet()
                                updateProgress(force = false)
                            } else {
                                delay(4)
                            }
                        }
                        if (!handle.cancelled.get() && !workerError.get()) {
                            out.flush()
                        }
                    }

                    val workers = (0 until concurrency).map {
                        async {
                            while (!handle.cancelled.get() && !workerError.get()) {
                                val chunkIdx = nextClaimIdx.getAndIncrement()
                                if (chunkIdx >= numChunks) break

                                // Backpressure: cap RAM at MAX_IN_FLIGHT_CHUNKS * 4 MB (~24 MB)
                                while (!handle.cancelled.get() && !workerError.get() &&
                                    (chunkIdx - nextWriteIdx.get()) >= MAX_IN_FLIGHT_CHUNKS
                                ) {
                                    delay(8)
                                }
                                if (handle.cancelled.get() || workerError.get()) break

                                val offset = chunkIdx.toLong() * CHUNK_SIZE_BYTES
                                val length = minOf(CHUNK_SIZE_BYTES, totalBytes - offset)

                                val chunkData = fetchChunkWithRetries(
                                    host = host,
                                    port = port,
                                    mediaId = mediaId,
                                    offset = offset,
                                    length = length,
                                    handle = handle
                                )
                                if (chunkData == null || chunkData.size.toLong() != length) {
                                    workerError.set(true)
                                    break
                                }
                                reorderMap[chunkIdx] = chunkData
                            }
                        }
                    }

                    workers.awaitAll()
                    writerJob.join()
                }
            }

            val success = !handle.cancelled.get() &&
                !workerError.get() &&
                bytesWritten.get() == totalBytes
            if (success) updateProgress(force = true)
            success
        } catch (t: Throwable) {
            runCatching { Log.w(TAG, "Parallel transfer failed for $messageId: ${t.message}") }
            false
        } finally {
            activeTransfers.remove(messageId)
            _progressMap.update { it - messageId }
        }
    }

    private suspend fun fetchChunkWithRetries(
        host: String,
        port: Int,
        mediaId: String,
        offset: Long,
        length: Long,
        handle: ActiveTransferHandle
    ): ByteArray? {
        for (attempt in 0 until MAX_CHUNK_RETRIES) {
            if (handle.cancelled.get()) return null
            val res = runCatching {
                fetchChunkOnce(host, port, mediaId, offset, length, handle)
            }.getOrNull()
            if (res != null && res.size.toLong() == length) {
                return res
            }
            if (attempt < MAX_CHUNK_RETRIES - 1 && !handle.cancelled.get()) {
                delay(150L * (attempt + 1))
            }
        }
        return null
    }

    private fun fetchChunkOnce(
        host: String,
        port: Int,
        mediaId: String,
        offset: Long,
        length: Long,
        handle: ActiveTransferHandle
    ): ByteArray? {
        val socket = Socket()
        handle.sockets.add(socket)
        return try {
            socket.tcpNoDelay = true
            socket.receiveBufferSize = SOCKET_BUFFER_BYTES
            socket.sendBufferSize = SOCKET_BUFFER_BYTES
            socket.soTimeout = 20_000
            socket.connect(InetSocketAddress(host, port), 4_000)

            val query = securityManager.buildSignedTransferQuery(mediaId, offset, length)
            val req = "GET /transfer/$mediaId?$query HTTP/1.1\r\nHost: $host:$port\r\nConnection: close\r\n\r\n"
            val sockOut = socket.getOutputStream()
            sockOut.write(req.toByteArray(Charsets.US_ASCII))
            sockOut.flush()

            val sockIn = BufferedInputStream(socket.getInputStream(), STREAM_IO_BUFFER_BYTES)
            val headerBlock = readHttpHeaderBlock(sockIn) ?: return null
            val statusLine = headerBlock.lineSequence().firstOrNull().orEmpty()
            if (!statusLine.contains(" 200 ")) return null

            val expectedInt = length.toInt()
            val result = ByteArray(expectedInt)
            var totalRead = 0
            while (totalRead < expectedInt && !handle.cancelled.get()) {
                val n = sockIn.read(result, totalRead, expectedInt - totalRead)
                if (n < 0) break
                totalRead += n
            }
            if (totalRead == expectedInt) result else null
        } finally {
            handle.sockets.remove(socket)
            runCatching { socket.close() }
        }
    }

    private fun readHttpHeaderBlock(input: InputStream): String? {
        val baos = ByteArrayOutputStream(512)
        var prev3 = 0
        var prev2 = 0
        var prev1 = 0
        var count = 0
        while (count < 8192) {
            val b = input.read()
            if (b < 0) return null
            baos.write(b)
            count++
            if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && b == '\n'.code) {
                return baos.toString("US-ASCII")
            }
            prev3 = prev2
            prev2 = prev1
            prev1 = b
        }
        return null
    }

    private fun writeHttpError(out: OutputStream, code: Int, reason: String) {
        val body = "HTTP/1.1 $code $reason\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
        runCatching {
            out.write(body.toByteArray(Charsets.US_ASCII))
            out.flush()
        }
    }

    private fun parseQuery(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        return query.split("&").mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) null
            else {
                val k = URLDecoder.decode(pair.substring(0, idx), "UTF-8")
                val v = URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                k to v
            }
        }.toMap()
    }
}
