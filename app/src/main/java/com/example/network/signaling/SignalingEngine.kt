package com.example.network.signaling

import android.net.Network
import android.util.Log
import com.example.core.model.SignalingMessage
import com.example.core.model.SignalingType
import com.example.network.discovery.LanPortAllocator
import com.example.network.discovery.NetworkUtils
import com.example.network.security.LanSecurityManager
import java.net.HttpURLConnection
import java.net.URL
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.prepareGet
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.application.install
import io.ktor.server.cio.CIO as ServerCIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.connector
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.origin
import io.ktor.server.request.receiveText
import io.ktor.server.response.respond
import io.ktor.server.response.respondOutputStream
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readAvailable
import java.io.File
import io.ktor.server.websocket.WebSockets as ServerWebSockets
import io.ktor.server.websocket.pingPeriod
import io.ktor.server.websocket.timeout
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.DefaultWebSocketSession
import io.ktor.websocket.Frame
import io.ktor.websocket.close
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
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Duration.Companion.seconds
import io.ktor.client.engine.cio.CIO as ClientCIO
import io.ktor.client.plugins.websocket.WebSockets as ClientWebSockets

data class IncomingSignalingPacket(
    val message: SignalingMessage,
    val remoteHost: String
)

private data class SessionEntry(
    val session: DefaultWebSocketSession,
    val lastActiveMs: AtomicLong = AtomicLong(System.currentTimeMillis())
) {
    fun touch() {
        lastActiveMs.set(System.currentTimeMillis())
    }

    fun isFresh(nowMs: Long, maxIdleMs: Long): Boolean {
        return session.isActive && (nowMs - lastActiveMs.get()) <= maxIdleMs
    }
}

class SignalingEngine(
    val securityManager: LanSecurityManager = LanSecurityManager()
) {
    companion object {
        private const val TAG = "SignalingEngine"
        const val SIGNALING_PORT = 8989
        private const val MAX_PORT_ATTEMPTS = 64
        private const val MAX_WS_PAYLOAD_CHARS = 262_144
        private const val SESSION_FRESH_MS = 18_000L
        private const val WS_SEND_TIMEOUT_MS = 1_800L
        private const val WS_CONNECT_TIMEOUT_MS = 2_400L

        private fun safeLogD(msg: String) { runCatching { Log.d(TAG, msg) } }
        private fun safeLogI(msg: String) { runCatching { Log.i(TAG, msg) } }
        private fun safeLogW(msg: String) { runCatching { Log.w(TAG, msg) } }
        private fun safeLogE(msg: String) { runCatching { Log.e(TAG, msg) } }
    }

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()
    private val adapter = moshi.adapter(SignalingMessage::class.java)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var server: EmbeddedServer<*, *>? = null
    private var startJob: Job? = null
    private val activeInboundSessions = ConcurrentHashMap<String, SessionEntry>()
    private val activeOutboundSessions = ConcurrentHashMap<String, SessionEntry>()

    @Volatile
    var mediaFileProvider: ((String) -> File?)? = null

    @Volatile
    var wifiNetworkProvider: (() -> Network?)? = null

    @Volatile
    var udpSignalingSender: ((targetIp: String, signedJson: String) -> Boolean)? = null

    @Volatile
    var lastSendFailureReason: String? = null

    private val httpClient = HttpClient(ClientCIO) {
        install(ClientWebSockets) {
            pingIntervalMillis = 12_000L
        }
        install(HttpTimeout) {
            connectTimeoutMillis = 1800
            requestTimeoutMillis = 120_000
        }
    }

    private val signalHttpClient = HttpClient(ClientCIO) {
        install(HttpTimeout) {
            connectTimeoutMillis = 1600
            requestTimeoutMillis = 2600
            socketTimeoutMillis = 2600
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
                        install(ServerWebSockets) {
                            pingPeriod = 12.seconds
                            timeout = 20.seconds
                        }
                        routing {
                            get("/health") {
                                val remoteHost = call.request.origin.remoteHost
                                if (!securityManager.allowRequestFrom(remoteHost, maxRequestsPer10Sec = 120)) {
                                    call.respond(HttpStatusCode.TooManyRequests)
                                    return@get
                                }
                                call.respondText("HEARTHLINK_OK", ContentType.Text.Plain, HttpStatusCode.OK)
                            }
                            post("/signal") {
                                val rawRemote = call.request.origin.remoteHost
                                val cleanRemote = NetworkUtils.extractCleanIpv4(rawRemote) ?: rawRemote
                                if (!securityManager.allowRequestFrom(cleanRemote, maxRequestsPer10Sec = 300)) {
                                    call.respond(HttpStatusCode.TooManyRequests)
                                    return@post
                                }
                                val text = runCatching { call.receiveText() }.getOrNull()
                                if (text.isNullOrBlank() || text.length > MAX_WS_PAYLOAD_CHARS) {
                                    call.respond(HttpStatusCode.BadRequest)
                                    return@post
                                }
                                val msg = runCatching { adapter.fromJson(text) }.getOrNull()
                                if (msg == null || !securityManager.verifyIncomingMessage(msg)) {
                                    call.respond(HttpStatusCode.Unauthorized)
                                    return@post
                                }
                                _incomingMessages.emit(IncomingSignalingPacket(msg, cleanRemote))
                                call.respondText("OK", ContentType.Text.Plain, HttpStatusCode.OK)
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
                                val rawRemote = call.request.origin.remoteHost
                                val cleanRemote = NetworkUtils.extractCleanIpv4(rawRemote) ?: rawRemote
                                var registeredKey = cleanRemote
                                val entry = SessionEntry(this)
                                activeInboundSessions[registeredKey] = entry
                                var registeredSenderId: String? = null
                                try {
                                    incoming.consumeEach { frame ->
                                        entry.touch()
                                        if (frame is Frame.Text) {
                                            if (!securityManager.allowRequestFrom(cleanRemote, maxRequestsPer10Sec = 300)) {
                                                return@consumeEach
                                            }
                                            val text = frame.readText()
                                            if (text.length > MAX_WS_PAYLOAD_CHARS) return@consumeEach
                                            val msg = runCatching { adapter.fromJson(text) }.getOrNull()
                                            if (msg != null && securityManager.verifyIncomingMessage(msg)) {
                                                val cleanSenderIp = NetworkUtils.extractCleanIpv4(msg.senderIp) ?: cleanRemote
                                                registeredKey = cleanSenderIp
                                                registeredSenderId = msg.senderId
                                                activeInboundSessions[registeredKey] = entry
                                                if (msg.senderId.isNotBlank()) {
                                                    activeInboundSessions[msg.senderId] = entry
                                                }
                                                _incomingMessages.emit(IncomingSignalingPacket(msg, cleanRemote))
                                            }
                                        }
                                    }
                                } catch (e: Exception) {
                                    Log.d(TAG, "Inbound WS closed from $cleanRemote: ${e.message}")
                                } finally {
                                    activeInboundSessions.remove(registeredKey, entry)
                                    registeredSenderId?.let { activeInboundSessions.remove(it, entry) }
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

    suspend fun ingestExternalSignalingJson(rawJson: String, remoteHost: String): Boolean {
        if (rawJson.isBlank() || rawJson.length > MAX_WS_PAYLOAD_CHARS) return false
        val cleanRemote = NetworkUtils.extractCleanIpv4(remoteHost) ?: remoteHost
        if (!securityManager.allowRequestFrom(cleanRemote, maxRequestsPer10Sec = 300)) {
            return false
        }
        val msg = runCatching { adapter.fromJson(rawJson) }.getOrNull() ?: return false
        if (!securityManager.verifyIncomingMessage(msg)) return false
        _incomingMessages.emit(IncomingSignalingPacket(msg, cleanRemote))
        return true
    }

    suspend fun pingPeer(ip: String, port: Int = SIGNALING_PORT): Boolean = withContext(Dispatchers.IO) {
        val host = NetworkUtils.formatHostForUrl(ip)
        if (host.isBlank() || host == "0.0.0.0") return@withContext false
        val ktorOk = runCatching {
            val response = pingClient.get("http://$host:$port/health")
            response.status == HttpStatusCode.OK && response.bodyAsText().contains("HEARTHLINK_OK")
        }.getOrDefault(false)
        if (ktorOk) return@withContext true

        val wifiNet = wifiNetworkProvider?.invoke() ?: return@withContext false
        runCatching {
            val conn = (wifiNet.openConnection(URL("http://$host:$port/health")) as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 1000
                readTimeout = 1000
                useCaches = false
            }
            try {
                conn.responseCode == HttpURLConnection.HTTP_OK &&
                    conn.inputStream.bufferedReader().use { it.readText() }.contains("HEARTHLINK_OK")
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(false)
    }

    suspend fun downloadMedia(
        ip: String,
        port: Int,
        mediaId: String,
        destFile: File,
        maxBytes: Long
    ): Boolean = withContext(Dispatchers.IO) {
        val host = NetworkUtils.formatHostForUrl(ip)
        if (host.isBlank() || host == "0.0.0.0") return@withContext false
        runCatching {
            destFile.parentFile?.mkdirs()
            val safeId = mediaId.trim()
            if (!securityManager.isValidMediaId(safeId)) return@runCatching false
            val authQuery = securityManager.buildSignedMediaQuery(safeId)
            var ok = false
            httpClient.prepareGet("http://$host:$port/chat-media/$safeId?$authQuery").execute { response ->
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
        val host = NetworkUtils.formatHostForUrl(targetIp)
        if (host.isBlank() || host == "0.0.0.0") return@withContext false

        val currentBoundPort = _activePort.value
        val normalizedMsg = if (message.senderPort == SIGNALING_PORT && currentBoundPort != SIGNALING_PORT) {
            message.copy(senderPort = currentBoundPort)
        } else {
            message
        }
        val signedMsg = securityManager.signMessage(normalizedMsg)
        val json = adapter.toJson(signedMsg)
        val key = "$host:$targetPort"

        lastSendFailureReason = null

        if (prefersHttpPostAck(message.type)) {
            when (sendViaHttpSignal(host, targetPort, json, message.type)) {
                HttpPostResult.OK -> return@withContext true
                HttpPostResult.UNAUTHORIZED -> {
                    lastSendFailureReason = "AUTH_OR_CLOCK"
                    return@withContext false
                }
                HttpPostResult.FAILED -> {
                    // Fall through to any live inbound/outbound WS session or UDP 8990 relay
                }
            }
            if (trySendOverExistingSession(activeOutboundSessions, key, json)) return@withContext true
            if (trySendOverExistingSession(activeInboundSessions, host, json)) return@withContext true
            if (isUdpRelaySupported(message.type) && udpSignalingSender?.invoke(host, json) == true) {
                safeLogI("Delivered ${message.type} to $host via UDP 8990 signaling relay")
                return@withContext true
            }
            lastSendFailureReason = "UNREACHABLE"
            return@withContext false
        }

        // High-frequency call signaling (SDP/ICE/sync): prefer fresh WebSocket, else open WS, else POST /signal, else UDP 8990 relay
        if (trySendOverExistingSession(activeOutboundSessions, key, json)) return@withContext true
        if (trySendOverExistingSession(activeInboundSessions, host, json)) return@withContext true

        val wsSent = runCatching {
            val session = withTimeoutOrNull(WS_CONNECT_TIMEOUT_MS) {
                httpClient.webSocketSession("ws://$host:$targetPort/ws")
            } ?: throw IllegalStateException("WS connect timeout")
            val entry = SessionEntry(session)
            activeOutboundSessions[key] = entry
            launchOutboundListener(key, host, entry)
            val sentOk = withTimeoutOrNull(WS_SEND_TIMEOUT_MS) {
                session.send(json)
                true
            } ?: false
            if (!sentOk) {
                activeOutboundSessions.remove(key, entry)
                runCatching { session.close() }
            }
            sentOk
        }.onFailure {
            safeLogD("WS connect/send skipped for ${message.type} -> $host:$targetPort (${it.message})")
        }.getOrDefault(false)

        if (wsSent) return@withContext true
        when (sendViaHttpSignal(host, targetPort, json, message.type)) {
            HttpPostResult.OK -> return@withContext true
            HttpPostResult.UNAUTHORIZED -> {
                lastSendFailureReason = "AUTH_OR_CLOCK"
                return@withContext false
            }
            HttpPostResult.FAILED -> Unit
        }
        if (isUdpRelaySupported(message.type) && udpSignalingSender?.invoke(host, json) == true) {
            safeLogI("Delivered ${message.type} to $host via UDP 8990 fallback relay")
            return@withContext true
        }
        lastSendFailureReason = "UNREACHABLE"
        return@withContext false
    }

    private enum class HttpPostResult { OK, UNAUTHORIZED, FAILED }

    private fun isUdpRelaySupported(type: String): Boolean = when (type) {
        SignalingType.CALL_REQUEST,
        SignalingType.BABY_STREAM_REQUEST,
        SignalingType.CALL_ACCEPT,
        SignalingType.CALL_REJECT,
        SignalingType.HANGUP,
        SignalingType.SDP_OFFER,
        SignalingType.SDP_ANSWER,
        SignalingType.ICE_CANDIDATE,
        SignalingType.PUSH_TO_TALK_STATE,
        SignalingType.WATCH_SUBSCRIBE,
        SignalingType.WATCH_UNSUBSCRIBE,
        SignalingType.ALARM_EVENT,
        SignalingType.STATION_COMMAND,
        SignalingType.CALL_STATE_SYNC,
        SignalingType.CALL_REACTION,
        SignalingType.CALL_IN_CALL_CHAT,
        SignalingType.GROUP_CALL_INVITE,
        SignalingType.GROUP_CALL_JOIN,
        SignalingType.GROUP_CALL_ROSTER,
        SignalingType.GROUP_CALL_SDP_OFFER,
        SignalingType.GROUP_CALL_SDP_ANSWER,
        SignalingType.GROUP_CALL_ICE,
        SignalingType.GROUP_CALL_STATE,
        SignalingType.GROUP_CALL_LEAVE,
        SignalingType.CALL_UPGRADE_TO_GROUP -> true
        else -> false
    }

    private fun prefersHttpPostAck(type: String): Boolean = when (type) {
        SignalingType.CALL_REQUEST,
        SignalingType.BABY_STREAM_REQUEST,
        SignalingType.CALL_ACCEPT,
        SignalingType.CALL_REJECT,
        SignalingType.HANGUP,
        SignalingType.CHAT_MESSAGE,
        SignalingType.CHAT_GROUP_SYNC,
        SignalingType.CHAT_REACTION,
        SignalingType.CHAT_MEDIA_REMOVED,
        SignalingType.CHAT_DELIVERED,
        SignalingType.CHAT_READ,
        SignalingType.GROUP_CALL_INVITE,
        SignalingType.GROUP_CALL_JOIN,
        SignalingType.GROUP_CALL_LEAVE,
        SignalingType.CALL_UPGRADE_TO_GROUP,
        SignalingType.WATCH_SUBSCRIBE,
        SignalingType.WATCH_UNSUBSCRIBE,
        SignalingType.STATION_COMMAND -> true
        else -> false
    }

    private suspend fun trySendOverExistingSession(
        pool: ConcurrentHashMap<String, SessionEntry>,
        key: String,
        json: String
    ): Boolean {
        val entry = pool[key] ?: return false
        val now = System.currentTimeMillis()
        if (!entry.isFresh(now, SESSION_FRESH_MS)) {
            pool.remove(key, entry)
            runCatching { entry.session.close() }
            return false
        }
        val sent = runCatching {
            withTimeoutOrNull(WS_SEND_TIMEOUT_MS) {
                entry.session.send(json)
                true
            } ?: false
        }.getOrDefault(false)
        if (sent) {
            entry.touch()
            return true
        }
        pool.remove(key, entry)
        runCatching { entry.session.close() }
        return false
    }

    private suspend fun sendViaHttpSignal(
        host: String,
        port: Int,
        json: String,
        type: String
    ): HttpPostResult {
        val ktorResult = runCatching {
            val response = signalHttpClient.post("http://$host:$port/signal") {
                contentType(ContentType.Application.Json)
                setBody(json)
            }
            when (response.status) {
                HttpStatusCode.OK -> HttpPostResult.OK
                HttpStatusCode.Unauthorized -> {
                    safeLogW("HTTP /signal rejected ($type) by $host:$port (401 Unauthorized — check PIN)")
                    HttpPostResult.UNAUTHORIZED
                }
                else -> {
                    safeLogW("HTTP /signal $type to $host:$port returned ${response.status}")
                    HttpPostResult.FAILED
                }
            }
        }.onFailure {
            safeLogW("HTTP /signal failed for $type to $host:$port -> ${it.message}")
        }.getOrDefault(HttpPostResult.FAILED)

        if (ktorResult != HttpPostResult.FAILED) return ktorResult
        return sendViaBoundWifiHttp(host, port, json, type)
    }

    private fun sendViaBoundWifiHttp(
        host: String,
        port: Int,
        json: String,
        type: String
    ): HttpPostResult {
        val wifiNet = wifiNetworkProvider?.invoke() ?: return HttpPostResult.FAILED
        return runCatching {
            val url = URL("http://$host:$port/signal")
            val conn = (wifiNet.openConnection(url) as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 1600
                readTimeout = 2400
                doOutput = true
                useCaches = false
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            try {
                conn.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                when (conn.responseCode) {
                    HttpURLConnection.HTTP_OK -> HttpPostResult.OK
                    HttpURLConnection.HTTP_UNAUTHORIZED -> HttpPostResult.UNAUTHORIZED
                    else -> {
                        safeLogW("Bound Wi-Fi HTTP /signal $type to $host:$port returned ${conn.responseCode}")
                        HttpPostResult.FAILED
                    }
                }
            } finally {
                conn.disconnect()
            }
        }.onFailure {
            safeLogD("Bound Wi-Fi HTTP /signal skipped for $type -> $host:$port (${it.message})")
        }.getOrDefault(HttpPostResult.FAILED)
    }

    private fun launchOutboundListener(
        key: String,
        remoteHost: String,
        entry: SessionEntry
    ): Job {
        return scope.launch {
            try {
                entry.session.incoming.consumeEach { frame ->
                    entry.touch()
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
                activeOutboundSessions.remove(key, entry)
            }
        }
    }
}
