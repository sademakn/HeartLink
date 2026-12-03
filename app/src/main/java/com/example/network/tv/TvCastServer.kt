package com.example.network.tv

import android.util.Log
import com.example.network.discovery.LanPortAllocator
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.connector
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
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
import java.util.concurrent.CopyOnWriteArraySet

@JsonClass(generateAdapter = true)
data class TvSignalingPacket(
    val type: String, // "TV_READY", "SDP_OFFER", "SDP_ANSWER", "ICE_CANDIDATE"
    val sdp: String? = null,
    val candidate: String? = null,
    val sdpMid: String? = null,
    val sdpMLineIndex: Int? = null
)

@JsonClass(generateAdapter = true)
data class WebPortalPacket(
    val type: String, // "WEB_JOIN", "WEB_DECLINE", "WEB_ACCEPTED", "WEB_REJECTED", "SDP_OFFER", "SDP_ANSWER", "ICE_CANDIDATE", "WEB_HANGUP", "WEB_PTT"
    val mode: String? = null, // "call" or "baby"
    val guestName: String? = null,
    val isVideo: Boolean = true,
    val sendAudio: Boolean = true,
    val sendVideo: Boolean = true,
    val sdp: String? = null,
    val candidate: String? = null,
    val sdpMid: String? = null,
    val sdpMLineIndex: Int? = null,
    val pttActive: Boolean? = null
)

@JsonClass(generateAdapter = true)
data class BabyPortalBroadcast(
    val type: String, // "TELEMETRY" or "BABY_ALERT"
    val motion: Float = 0f,
    val db: Float = -60f,
    val label: String = "Quiet",
    val armed: Boolean = false,
    val alertType: String? = null,
    val message: String? = null
)

class TvCastServer {
    companion object {
        private const val TAG = "WebPortalServer"
        const val TV_PORT = 8080
        const val HTTPS_PORT = LanTlsProxy.DEFAULT_HTTPS_PORT
        private const val MAX_PORT_ATTEMPTS = 64
    }

    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val tvAdapter = moshi.adapter(TvSignalingPacket::class.java)
    private val webAdapter = moshi.adapter(WebPortalPacket::class.java)
    private val babyAdapter = moshi.adapter(BabyPortalBroadcast::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val tlsProxy = LanTlsProxy(preferredHttpsPort = HTTPS_PORT, targetHttpPort = TV_PORT)

    private var server: EmbeddedServer<*, *>? = null
    private var startJob: Job? = null
    @Volatile
    private var activeTvSession: DefaultWebSocketSession? = null
    @Volatile
    private var activeWebSession: DefaultWebSocketSession? = null
    private val babySessions = CopyOnWriteArraySet<DefaultWebSocketSession>()

    @Volatile
    private var hostDisplayName: String = "HearthLink"

    @Volatile
    private var lastExcludedPorts: Set<Int> = emptySet()

    private val _activeHttpPort = MutableStateFlow(TV_PORT)
    val activeHttpPort: StateFlow<Int> = _activeHttpPort.asStateFlow()

    val activeHttpsPort: StateFlow<Int> = tlsProxy.activeHttpsPort

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _tvConnected = MutableStateFlow(false)
    val tvConnected: StateFlow<Boolean> = _tvConnected.asStateFlow()

    private val _webConnected = MutableStateFlow(false)
    val webConnected: StateFlow<Boolean> = _webConnected.asStateFlow()

    private val _tvEvents = MutableSharedFlow<TvSignalingPacket>(
        replay = 0,
        extraBufferCapacity = 32
    )
    val tvEvents: SharedFlow<TvSignalingPacket> = _tvEvents.asSharedFlow()

    private val _webEvents = MutableSharedFlow<WebPortalPacket>(
        replay = 0,
        extraBufferCapacity = 32
    )
    val webEvents: SharedFlow<WebPortalPacket> = _webEvents.asSharedFlow()

    @Synchronized
    fun start(
        callerName: String,
        port: Int = TV_PORT,
        lanIp: String = "0.0.0.0",
        excludedPorts: Set<Int> = lastExcludedPorts
    ) {
        hostDisplayName = callerName
        lastExcludedPorts = excludedPorts
        if (server != null || startJob?.isActive == true) {
            if (server != null) {
                tlsProxy.startOrUpdateIp(
                    lanIp = lanIp,
                    targetPort = _activeHttpPort.value,
                    excludedPorts = excludedPorts + _activeHttpPort.value
                )
            }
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
                        CIO,
                        configure = {
                            connector {
                                host = "0.0.0.0"
                                this.port = candidate
                            }
                        }
                    ) {
                        install(WebSockets)
                        routing {
                            get("/") {
                                call.respondText(
                                    WebPortalHtml.buildCallPortalHtml(hostDisplayName, activeHttpsPort.value),
                                    ContentType.Text.Html,
                                    HttpStatusCode.OK
                                )
                            }
                            get("/call") {
                                call.respondText(
                                    WebPortalHtml.buildCallPortalHtml(hostDisplayName, activeHttpsPort.value),
                                    ContentType.Text.Html,
                                    HttpStatusCode.OK
                                )
                            }
                            get("/baby") {
                                call.respondText(
                                    WebPortalHtml.buildBabyPortalHtml(hostDisplayName, activeHttpsPort.value),
                                    ContentType.Text.Html,
                                    HttpStatusCode.OK
                                )
                            }
                            get("/tv") {
                                call.respondText(
                                    WebPortalHtml.buildTvReceiverHtml(hostDisplayName),
                                    ContentType.Text.Html,
                                    HttpStatusCode.OK
                                )
                            }
                            get("/hearthlink.cer") {
                                val der = tlsProxy.latestCertDer
                                if (der != null) {
                                    call.respondBytes(
                                        bytes = der,
                                        contentType = ContentType("application", "pkix-cert"),
                                        status = HttpStatusCode.OK
                                    )
                                } else {
                                    call.respondText("Certificate initializing", status = HttpStatusCode.ServiceUnavailable)
                                }
                            }
                            webSocket("/tv-ws") {
                                activeTvSession = this
                                _tvConnected.value = true
                                try {
                                    incoming.consumeEach { frame ->
                                        if (frame is Frame.Text) {
                                            val pkt = runCatching {
                                                tvAdapter.fromJson(frame.readText())
                                            }.getOrNull()
                                            if (pkt != null) _tvEvents.emit(pkt)
                                        }
                                    }
                                } catch (e: Exception) {
                                    Log.d(TAG, "TV WS closed: ${e.message}")
                                } finally {
                                    if (activeTvSession == this) {
                                        activeTvSession = null
                                        _tvConnected.value = false
                                    }
                                }
                            }
                            webSocket("/web-ws") {
                                activeWebSession = this
                                _webConnected.value = true
                                try {
                                    incoming.consumeEach { frame ->
                                        if (frame is Frame.Text) {
                                            val pkt = runCatching {
                                                webAdapter.fromJson(frame.readText())
                                            }.getOrNull()
                                            if (pkt != null) _webEvents.emit(pkt)
                                        }
                                    }
                                } catch (e: Exception) {
                                    Log.d(TAG, "Web guest WS closed: ${e.message}")
                                } finally {
                                    if (activeWebSession == this) {
                                        activeWebSession = null
                                        _webConnected.value = false
                                        _webEvents.emit(WebPortalPacket(type = "WEB_HANGUP"))
                                    }
                                }
                            }
                            webSocket("/baby-ws") {
                                babySessions.add(this)
                                try {
                                    incoming.consumeEach { _ -> }
                                } catch (_: Exception) {
                                } finally {
                                    babySessions.remove(this)
                                }
                            }
                        }
                    }
                }

                val created = createdResult.getOrNull()
                if (created == null) {
                    Log.w(TAG, "Web Portal failed creating server on :$candidate -> ${createdResult.exceptionOrNull()?.message}")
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
                    Log.w(TAG, "Web Portal bind failed on :$candidate (${startedOk.exceptionOrNull()?.message}), retrying next port...")
                    runCatching { created.stop(50, 100) }
                }
            }

            if (isActive && boundServer != null && boundPort != null) {
                server = boundServer
                _activeHttpPort.value = boundPort
                _isRunning.value = true
                tlsProxy.startOrUpdateIp(
                    lanIp = lanIp,
                    targetPort = boundPort,
                    excludedPorts = excludedPorts + boundPort
                )
                Log.i(TAG, "LAN Web Portal running on port $boundPort (/call, /baby, /tv)")
            } else {
                runCatching { boundServer?.stop(50, 100) }
                server = null
                _isRunning.value = false
                Log.e(TAG, "Failed starting Web Portal server after $MAX_PORT_ATTEMPTS attempts")
            }
        }
    }

    fun updateHostName(name: String) {
        hostDisplayName = name
    }

    fun updateLanIp(lanIp: String) {
        tlsProxy.startOrUpdateIp(
            lanIp = lanIp,
            targetPort = _activeHttpPort.value,
            excludedPorts = lastExcludedPorts + _activeHttpPort.value
        )
    }

    fun sendToTv(packet: TvSignalingPacket) {
        val session = activeTvSession ?: return
        val json = tvAdapter.toJson(packet)
        scope.launch { runCatching { session.send(json) } }
    }

    fun sendToWebGuest(packet: WebPortalPacket) {
        val session = activeWebSession ?: return
        val json = webAdapter.toJson(packet)
        scope.launch { runCatching { session.send(json) } }
    }

    fun broadcastToBabyViewers(payload: BabyPortalBroadcast) {
        if (babySessions.isEmpty()) return
        val json = babyAdapter.toJson(payload)
        scope.launch {
            babySessions.forEach { session ->
                runCatching { session.send(json) }
            }
        }
    }

    @Synchronized
    fun stop() {
        startJob?.cancel()
        startJob = null
        tlsProxy.stop()
        runCatching { server?.stop(150, 400) }
        server = null
        activeTvSession = null
        activeWebSession = null
        babySessions.clear()
        _isRunning.value = false
        _tvConnected.value = false
        _webConnected.value = false
    }
}
