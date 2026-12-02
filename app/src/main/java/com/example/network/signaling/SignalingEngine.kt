package com.example.network.signaling

import android.util.Log
import com.example.core.model.SignalingMessage
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.install
import io.ktor.server.cio.CIO as ServerCIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.origin
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import io.ktor.client.engine.cio.CIO as ClientCIO
import io.ktor.client.plugins.websocket.WebSockets as ClientWebSockets

data class IncomingSignalingPacket(
    val message: SignalingMessage,
    val remoteHost: String
)

class SignalingEngine {
    companion object {
        private const val TAG = "SignalingEngine"
        const val SIGNALING_PORT = 8989
    }

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()
    private val adapter = moshi.adapter(SignalingMessage::class.java)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var server: EmbeddedServer<*, *>? = null
    private val activeInboundSessions = ConcurrentHashMap<String, DefaultWebSocketSession>()
    private val activeOutboundSessions = ConcurrentHashMap<String, DefaultWebSocketSession>()

    private val httpClient = HttpClient(ClientCIO) {
        install(ClientWebSockets)
        install(HttpTimeout) {
            connectTimeoutMillis = 2500
            requestTimeoutMillis = 3000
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

    private val _isServerRunning = MutableStateFlow(false)
    val isServerRunning: StateFlow<Boolean> = _isServerRunning.asStateFlow()

    fun startServer(port: Int = SIGNALING_PORT) {
        if (server != null) return
        scope.launch {
            runCatching {
                val created = embeddedServer(ServerCIO, host = "0.0.0.0", port = port) {
                    install(ServerWebSockets)
                    routing {
                        get("/health") {
                            call.respondText("HEARTHLINK_OK", ContentType.Text.Plain, HttpStatusCode.OK)
                        }
                        webSocket("/ws") {
                            val remoteHost = call.request.origin.remoteHost
                            var registeredKey = remoteHost
                            activeInboundSessions[registeredKey] = this
                            try {
                                incoming.consumeEach { frame ->
                                    if (frame is Frame.Text) {
                                        val text = frame.readText()
                                        val msg = runCatching { adapter.fromJson(text) }.getOrNull()
                                        if (msg != null) {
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
                server = created
                _isServerRunning.value = true
                created.start(wait = false)
                Log.i(TAG, "Local Ktor signaling server started on port $port")
            }.onFailure {
                _isServerRunning.value = false
                server = null
                Log.e(TAG, "Failed to start Ktor signaling server: ${it.message}")
            }
        }
    }

    fun stopServer() {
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

    suspend fun sendMessage(
        targetIp: String,
        targetPort: Int = SIGNALING_PORT,
        message: SignalingMessage
    ): Boolean = withContext(Dispatchers.IO) {
        val json = adapter.toJson(message)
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
                        val msg = runCatching { adapter.fromJson(frame.readText()) }.getOrNull()
                        if (msg != null) {
                            _incomingMessages.emit(IncomingSignalingPacket(msg, remoteHost))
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
