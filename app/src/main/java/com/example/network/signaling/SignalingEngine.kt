package com.example.network.signaling

import android.util.Log
import com.example.core.model.SignalingMessage
import com.example.network.discovery.LanPortAllocator
import com.example.network.security.LanSecurityManager
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.client.request.get
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.install
import io.ktor.server.cio.CIO as ServerCIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.connector
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.origin
import io.ktor.server.response.respond
import io.ktor.server.response.respondOutputStream
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readAvailable
import java.io.File
import io.ktor.server.websocket.WebSockets as ServerWebSockets
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.DefaultWebSocketSession
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import io.ktor.websocket.send
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.consumeEach
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import io.ktor.client.engine.cio.CIO as ClientCIO
import io.ktor.client.plugins.websocket.WebSockets as ClientWebSockets

data class IncomingSignalingPacket(
    val message: SignalingMessage,
    val remoteHost: String
)

class SignalingEngine(
    val securityManager: LanSecurityManager = LanSecurityManager()
) {
    companion object {
        private const val TAG = "SignalingEngine"
        const val SIGNALING_PORT = 8989
        private const val MAX_PORT_ATTEMPTS = 64
        private const val MAX_WS_PAYLOAD_CHARS = 262_144
    }

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()
    private val adapter = moshi.adapter(SignalingMessage::class.java)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var server: EmbeddedServer<*, *>? = null
    private var startJob: Job? = null
    private val activeInboundSessions = ConcurrentHashMap<String, DefaultWebSocketSession>()
    private val activeOutboundSessions = ConcurrentHashMap<String, DefaultWebSocketSession>()

    @Volatile
    var mediaFileProvider: ((String) -> File?)? = null

    private val httpClient = HttpClient(ClientCIO) {
        install(ClientWebSockets)
        install(HttpTimeout) {
            connectTimeoutMillis = 2500
            requestTimeoutMillis = 120_000
        }
    }

    private val pingClient = HttpClient(ClientCIO) {
        install(HttpTimeout) {
            connectTimeoutMillis = 900
            requestTimeoutMillis = 1000
        }
    }

    private val _incomingMessages = MutableSharedFlow<IncomingSignalingPacket>(
        replay = 0,
        extraBufferCapacity = 64
    )
    val incomingMessages: SharedFlow<IncomingSignalingPacket> = _incomingMessages.asSharedFlow()

    private val _activePort = MutableStateFlow(SIGNALING_PORT)
    val activePort: StateFlow<Int> = _activePort.asStateFlow()

    private val _isServerRunning = MutableStateFlow(false)
    val isServerRunning: StateFlow<Boolean> = _isServerRunning.asStateFlow()

    @Synchronized
    fun startServer(
        port: Int = SIGNALING_PORT,
        excludedPorts: Set<Int> = emptySet(),
        onPortBound: ((Int) -> Unit)? = null
    ) {
        if (server != null || startJob?.isActive == true) {
            if (server != null) onPortBound?.invoke(_activePort.value)
            return
        }
        startJob = scope.launch {
            val triedPorts = excludedPorts.toMutableSet()
            var boundPort: Int? = null
            var boundServer: EmbeddedServer<*, *>? = null

            for (attempt in 0 until MAX_PORT_ATTEMPTS) {
                if (!isActive) break
                val candidate = LanPortAllocator.findAvailablePort(
                    preferredPort = port + attempt,
                    maxAttempts = MAX_PORT_ATTEMPTS,
                    excludedPorts = triedPorts
                )
                triedPorts.add(candidate)

                val createdResult = runCatching {
                    embeddedServer(
                        ServerCIO,
                        configure = {
                            connector {
                                host = "0.0.0.0"
                                this.port = candidate
                            }
                        }
                    ) {
                        install(ServerWebSockets)
                        routing {
                            get("/health") {
                                val remoteHost = call.request.origin.remoteHost
                                if (!securityManager.allowRequestFrom(remoteHost, maxRequestsPer10Sec = 120)) {
                                    call.respond(HttpStatusCode.TooManyRequests)
                                    return@get
                                }
                                call.respondText("HEARTHLINK_OK", ContentType.Text.Plain, HttpStatusCode.OK)
                            }
                            get("/chat-media/{mediaId}") {
                                val remoteHost = call.request.origin.remoteHost
                                if (!securityManager.allowRequestFrom(remoteHost, maxRequestsPer10Sec = 80)) {
                                    call.respond(HttpStatusCode.TooManyRequests)
                                    return@get
                                }
                                val mediaId = call.parameters["mediaId"]
                                if (!securityManager.isValidMediaId(mediaId)) {
                                    call.respond(HttpStatusCode.BadRequest)
                                    return@get
                                }
                                val tsStr = call.request.queryParameters["ts"]
                                val nonce = call.request.queryParameters["nonce"]
                                val sig = call.request.queryParameters["sig"]
                                if (!securityManager.verifyMediaRequest(mediaId, tsStr, nonce, sig)) {
                                    call.respond(HttpStatusCode.Unauthorized)
                                    return@get
                                }
                                val file = mediaId?.let { mediaFileProvider?.invoke(it) }
                                if (file != null && file.exists() && file.isFile) {
                                    call.respondOutputStream(ContentType.Application.OctetStream, HttpStatusCode.OK) {
                                        file.inputStream().use { input ->
                                            input.copyTo(this, bufferSize = 16 * 1024)
                                        }
                                    }
                                } else {
                                    call.respond(HttpStatusCode.NotFound)
                                }
                            }
                            webSocket("/ws") {
                                val remoteHost = call.request.origin.remoteHost
                                var registeredKey = remoteHost
                                activeInboundSessions[registeredKey] = this
                                try {
                                    incoming.consumeEach { frame ->
                                        if (frame is Frame.Text) {
                                            if (!securityManager.allowRequestFrom(remoteHost, maxRequestsPer10Sec = 300)) {
                                                return@consumeEach
                                            }
                                            val text = frame.readText()
                                            if (text.length > MAX_WS_PAYLOAD_CHARS) return@consumeEach
                                            val msg = runCatching { adapter.fromJson(text) }.getOrNull()
                                            if (msg != null && securityManager.verifyIncomingMessage(msg)) {
                                                registeredKey = msg.senderIp.ifBlank { remoteHost }
                                                activeInboundSessions[registeredKey] = this
                                                activeInboundSessions[msg.senderId] = this
                                                _incomingMessages.emit(IncomingSignalingPacket(msg, remoteHost))
                                            }
                                        }
                                    }
                                } catch (e: Exception) {
                                    Log.d(TAG, "Inbound WS closed from $remoteHost: ${e.message}")
                                } finally {
                                    activeInboundSessions.remove(registeredKey, this)
                                }
                            }
                        }
                    }
                }

                val created = createdResult.getOrNull()
                if (created == null) {
                    Log.w(TAG, "Signaling failed creating server on :$candidate -> ${createdResult.exceptionOrNull()?.message}")
                    continue
                }

                val startedOk = runCatching {
                    created.start(wait = false)
                    val connectors = created.engine.resolvedConnectors()
                    connectors.firstOrNull()?.port ?: candidate
                }

                if (startedOk.isSuccess) {
                    boundPort = startedOk.getOrThrow()
                    boundServer = created
                    break
                } else {
                    Log.w(TAG, "Signaling bind failed on :$candidate (${startedOk.exceptionOrNull()?.message}), trying next port...")
                    runCatching { created.stop(50, 100) }
                }
            }

            if (isActive && boundServer != null && boundPort != null) {
                server = boundServer
                _activePort.value = boundPort
                _isServerRunning.value = true
                onPortBound?.invoke(boundPort)
                Log.i(TAG, "Local Ktor signaling server started on port $boundPort")
            } else {
                runCatching { boundServer?.stop(50, 100) }
                _isServerRunning.value = false
                server = null
                Log.e(TAG, "Failed to start Ktor signaling server after $MAX_PORT_ATTEMPTS attempts")
            }
        }
    }

    @Synchronized
    fun stopServer() {
        startJob?.cancel()
        startJob = null
        runCatching {
            server?.stop(200, 500)
        }
        server = null
        _isServerRunning.value = false
        activeInboundSessions.clear()
        activeOutboundSessions.clear()
    }

    suspend fun pingPeer(ip: String, port: Int = SIGNALING_PORT): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val response = pingClient.get("http://$ip:$port/health")
            response.status == HttpStatusCode.OK && response.bodyAsText().contains("HEARTHLINK_OK")
        }.getOrDefault(false)
    }

    suspend fun downloadMedia(
        ip: String,
        port: Int,
        mediaId: String,
        destFile: File,
        maxBytes: Long
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            destFile.parentFile?.mkdirs()
            val safeId = mediaId.trim()
            if (!securityManager.isValidMediaId(safeId)) return@runCatching false
            val authQuery = securityManager.buildSignedMediaQuery(safeId)
            var ok = false
            httpClient.prepareGet("http://$ip:$port/chat-media/$safeId?$authQuery").execute { response ->
                if (response.status != HttpStatusCode.OK) return@execute
                val channel: ByteReadChannel = response.bodyAsChannel()
                val buf = ByteArray(16 * 1024)
                var total = 0L
                destFile.outputStream().use { out ->
                    while (!channel.isClosedForRead) {
                        val n = channel.readAvailable(buf, 0, buf.size)
                        if (n <= 0) break
                        total += n
                        if (total > maxBytes) {
                            throw IllegalStateException("Media exceeds cap")
                        }
                        out.write(buf, 0, n)
                    }
                }
                ok = total > 0L
            }
            if (!ok) runCatching { destFile.delete() }
            ok
        }.getOrElse {
            runCatching { destFile.delete() }
            false
        }
    }

    suspend fun sendMessage(
        targetIp: String,
        targetPort: Int = SIGNALING_PORT,
        message: SignalingMessage
    ): Boolean = withContext(Dispatchers.IO) {
        val currentBoundPort = _activePort.value
        val normalizedMsg = if (message.senderPort == SIGNALING_PORT && currentBoundPort != SIGNALING_PORT) {
            message.copy(senderPort = currentBoundPort)
        } else {
            message
        }
        val signedMsg = securityManager.signMessage(normalizedMsg)
        val json = adapter.toJson(signedMsg)
        val key = "$targetIp:$targetPort"

        // 1. Try existing outbound session
        val existingOutbound = activeOutboundSessions[key]
        if (existingOutbound != null) {
            val sent = runCatching { existingOutbound.send(json) }.isSuccess
            if (sent) return@withContext true
            activeOutboundSessions.remove(key)
        }

        // 2. Try existing inbound session from that IP
        val existingInbound = activeInboundSessions[targetIp]
        if (existingInbound != null) {
            val sent = runCatching { existingInbound.send(json) }.isSuccess
            if (sent) return@withContext true
            activeInboundSessions.remove(targetIp)
        }

        // 3. Open fresh Ktor CIO WebSocket client session and keep listening for replies
        runCatching {
            val session = httpClient.webSocketSession("ws://$targetIp:$targetPort/ws")
            activeOutboundSessions[key] = session
            launchOutboundListener(key, targetIp, session)
            session.send(json)
            true
        }.onFailure {
            Log.w(TAG, "Failed sending signaling ${message.type} to $targetIp:$targetPort -> ${it.message}")
        }.getOrDefault(false)
    }

    private fun launchOutboundListener(
        key: String,
        remoteHost: String,
        session: DefaultWebSocketSession
    ): Job {
        return scope.launch {
            try {
                session.incoming.consumeEach { frame ->
                    if (frame is Frame.Text) {
                        val text = frame.readText()
                        if (text.length <= MAX_WS_PAYLOAD_CHARS) {
                            val msg = runCatching { adapter.fromJson(text) }.getOrNull()
                            if (msg != null && securityManager.verifyIncomingMessage(msg)) {
                                _incomingMessages.emit(IncomingSignalingPacket(msg, remoteHost))
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                // Closed
            } finally {
                activeOutboundSessions.remove(key, session)
            }
        }
    }
}
