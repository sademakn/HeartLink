package com.example.network.tv

import android.util.Log
import com.example.network.discovery.LanPortAllocator
import com.example.network.discovery.NetworkUtils
import com.example.network.security.LanSecurityManager
import com.example.network.share.ByteRangeResult
import com.example.network.share.HttpRangeParser
import com.example.network.share.LanFileShareManager
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.connector
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.origin
import io.ktor.server.response.header
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondBytesWriter
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.head
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.webSocket
import io.ktor.utils.io.writeFully
import io.ktor.websocket.CloseReason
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
    val cameraFacing: String = "BACK",
    val alertType: String? = null,
    val message: String? = null
)

@JsonClass(generateAdapter = true)
data class BabyPortalCommand(
    val type: String, // "SWITCH_CAMERA", "SET_CAMERA"
    val camera: String? = null // "FRONT", "BACK", "TOGGLE"
)

class TvCastServer(
    val securityManager: LanSecurityManager = LanSecurityManager(),
    val fileShareManager: LanFileShareManager = LanFileShareManager()
) {
    companion object {
        private const val TAG = "WebPortalServer"
        const val TV_PORT = 8080
        const val HTTPS_PORT = LanTlsProxy.DEFAULT_HTTPS_PORT
        private const val MAX_PORT_ATTEMPTS = 64
        private const val UNAUTHORIZED_HTML =
            "<!DOCTYPE html><html><body style='background:#111317;color:#F2EFE9;font-family:sans-serif;display:flex;align-items:center;justify-content:center;min-height:100vh;padding:24px;text-align:center'><div><h2>Access Token Required</h2><p style='color:#9AA2B1;margin-top:8px'>Open the HearthLink link with its full security token from the host device.</p></div></body></html>"
    }

    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val tvAdapter = moshi.adapter(TvSignalingPacket::class.java)
    private val webAdapter = moshi.adapter(WebPortalPacket::class.java)
    private val babyAdapter = moshi.adapter(BabyPortalBroadcast::class.java)
    private val babyCmdAdapter = moshi.adapter(BabyPortalCommand::class.java)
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

    private val _babyCommands = MutableSharedFlow<BabyPortalCommand>(
        replay = 0,
        extraBufferCapacity = 32
    )
    val babyCommands: SharedFlow<BabyPortalCommand> = _babyCommands.asSharedFlow()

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
                                if (!authorizeHttpCall(call)) return@get
                                call.respondText(
                                    WebPortalHtml.buildCallPortalHtml(hostDisplayName, activeHttpsPort.value),
                                    ContentType.Text.Html,
                                    HttpStatusCode.OK
                                )
                            }
                            get("/call") {
                                if (!authorizeHttpCall(call)) return@get
                                call.respondText(
                                    WebPortalHtml.buildCallPortalHtml(hostDisplayName, activeHttpsPort.value),
                                    ContentType.Text.Html,
                                    HttpStatusCode.OK
                                )
                            }
                            get("/baby") {
                                if (!authorizeHttpCall(call)) return@get
                                call.respondText(
                                    WebPortalHtml.buildBabyPortalHtml(hostDisplayName, activeHttpsPort.value),
                                    ContentType.Text.Html,
                                    HttpStatusCode.OK
                                )
                            }
                            get("/tv") {
                                if (!authorizeHttpCall(call)) return@get
                                call.respondText(
                                    WebPortalHtml.buildTvReceiverHtml(hostDisplayName),
                                    ContentType.Text.Html,
                                    HttpStatusCode.OK
                                )
                            }
                            get("/files") {
                                if (!authorizeHttpCall(call)) return@get
                                val tok = call.request.queryParameters["token"]
                                    ?: call.request.headers["X-HearthLink-Token"]
                                    ?: securityManager.portalToken
                                call.respondText(
                                    HttpFileHubHtml.buildFileHubHtml(
                                        hostName = hostDisplayName,
                                        files = fileShareManager.hostedFiles.value,
                                        token = tok,
                                        httpsPort = activeHttpsPort.value
                                    ),
                                    ContentType.Text.Html,
                                    HttpStatusCode.OK
                                )
                            }
                            get("/connect") {
                                handleDirectConnectLanding(call)
                            }
                            get("/share/{fileId}/{fileName...}") {
                                handleFileShareRequest(call, headOnly = false)
                            }
                            head("/share/{fileId}/{fileName...}") {
                                handleFileShareRequest(call, headOnly = true)
                            }
                            get("/share/{fileId}") {
                                handleFileShareRequest(call, headOnly = false)
                            }
                            head("/share/{fileId}") {
                                handleFileShareRequest(call, headOnly = true)
                            }
                            get("/hearthlink.cer") {
                                if (!authorizeHttpCall(call)) return@get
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
                                val tok = call.request.queryParameters["token"]
                                    ?: call.request.headers["X-HearthLink-Token"]
                                if (!securityManager.validatePortalToken(tok)) {
                                    close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Unauthorized"))
                                    return@webSocket
                                }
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
                                val tok = call.request.queryParameters["token"]
                                    ?: call.request.headers["X-HearthLink-Token"]
                                if (!securityManager.validatePortalToken(tok)) {
                                    close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Unauthorized"))
                                    return@webSocket
                                }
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
                                val tok = call.request.queryParameters["token"]
                                    ?: call.request.headers["X-HearthLink-Token"]
                                if (!securityManager.validatePortalToken(tok)) {
                                    close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Unauthorized"))
                                    return@webSocket
                                }
                                babySessions.add(this)
                                try {
                                    incoming.consumeEach { frame ->
                                        if (frame is Frame.Text) {
                                            val cmd = runCatching {
                                                babyCmdAdapter.fromJson(frame.readText())
                                            }.getOrNull()
                                            if (cmd != null) _babyCommands.emit(cmd)
                                        }
                                    }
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

    private suspend fun handleFileShareRequest(call: ApplicationCall, headOnly: Boolean) {
        if (!authorizeHttpCall(call, noStore = false)) return
        val fileId = call.parameters["fileId"]
        val hosted = if (!fileId.isNullOrBlank()) fileShareManager.getFile(fileId) else null
        if (hosted == null) {
            call.respondText("File not found", ContentType.Text.Plain, HttpStatusCode.NotFound)
            return
        }

        val totalSize = fileShareManager.resolveActualSize(hosted)
        val parsedRange = HttpRangeParser.parseRangeHeader(
            rangeHeader = call.request.headers[HttpHeaders.Range],
            totalSize = totalSize
        )

        val contentType = runCatching { ContentType.parse(hosted.mimeType) }
            .getOrDefault(ContentType.Application.OctetStream)
        val forceDownload = call.request.queryParameters["download"] == "1"
        val cleanName = hosted.displayName.replace("\"", "").replace("\r", "").replace("\n", "")
        val dispositionType = if (forceDownload) "attachment" else "inline"

        call.response.header(HttpHeaders.AcceptRanges, "bytes")
        call.response.header(HttpHeaders.ContentDisposition, "$dispositionType; filename=\"$cleanName\"")

        when (parsedRange) {
            is ByteRangeResult.Unsatisfiable -> {
                call.response.header(HttpHeaders.ContentRange, "bytes */$totalSize")
                call.respondText(
                    "Requested Range Not Satisfiable",
                    ContentType.Text.Plain,
                    HttpStatusCode.RequestedRangeNotSatisfiable
                )
            }

            is ByteRangeResult.FullContent -> {
                if (headOnly || parsedRange.length <= 0L) {
                    call.respondBytes(ByteArray(0), contentType, HttpStatusCode.OK)
                    return
                }
                val stream = fileShareManager.openStreamForRange(hosted, 0L)
                if (stream == null) {
                    call.respondText("File unavailable", ContentType.Text.Plain, HttpStatusCode.NotFound)
                    return
                }
                fileShareManager.incrementDownloads(hosted.id)
                stream.use { input ->
                    call.respondBytesWriter(
                        contentType = contentType,
                        status = HttpStatusCode.OK,
                        contentLength = if (totalSize > 0L) totalSize else null
                    ) {
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            writeFully(buffer, 0, read)
                        }
                    }
                }
            }

            is ByteRangeResult.PartialContent -> {
                call.response.header(
                    HttpHeaders.ContentRange,
                    "bytes ${parsedRange.start}-${parsedRange.end}/${parsedRange.totalSize}"
                )
                if (headOnly || parsedRange.length <= 0L) {
                    call.respondBytes(ByteArray(0), contentType, HttpStatusCode.PartialContent)
                    return
                }
                val stream = fileShareManager.openStreamForRange(hosted, parsedRange.start)
                if (stream == null) {
                    call.respondText("File unavailable", ContentType.Text.Plain, HttpStatusCode.NotFound)
                    return
                }
                if (parsedRange.start == 0L) {
                    fileShareManager.incrementDownloads(hosted.id)
                }
                stream.use { input ->
                    call.respondBytesWriter(
                        contentType = contentType,
                        status = HttpStatusCode.PartialContent,
                        contentLength = parsedRange.length
                    ) {
                        val buffer = ByteArray(64 * 1024)
                        var remaining = parsedRange.length
                        while (remaining > 0L) {
                            val maxRead = minOf(buffer.size.toLong(), remaining).toInt()
                            val read = input.read(buffer, 0, maxRead)
                            if (read <= 0) break
                            writeFully(buffer, 0, read)
                            remaining -= read
                        }
                    }
                }
            }
        }
    }

    private suspend fun authorizeHttpCall(call: ApplicationCall, noStore: Boolean = true): Boolean {
        call.response.header("X-Content-Type-Options", "nosniff")
        call.response.header("X-Frame-Options", "SAMEORIGIN")
        call.response.header("Referrer-Policy", "no-referrer")
        if (noStore) {
            call.response.header(HttpHeaders.CacheControl, "no-store")
        }
        val remoteHost = call.request.origin.remoteHost
        if (!securityManager.allowRequestFrom(remoteHost, maxRequestsPer10Sec = 120)) {
            call.respondText("Too many requests", ContentType.Text.Plain, HttpStatusCode.TooManyRequests)
            return false
        }
        val token = call.request.queryParameters["token"] ?: call.request.headers["X-HearthLink-Token"]
        if (!securityManager.validatePortalToken(token)) {
            call.respondText(UNAUTHORIZED_HTML, ContentType.Text.Html, HttpStatusCode.Unauthorized)
            return false
        }
        return true
    }

    private suspend fun handleDirectConnectLanding(call: ApplicationCall) {
        call.response.header("X-Content-Type-Options", "nosniff")
        call.response.header("X-Frame-Options", "SAMEORIGIN")
        call.response.header("Referrer-Policy", "no-referrer")
        call.response.header(HttpHeaders.CacheControl, "no-store")
        val remoteHost = call.request.origin.remoteHost
        if (!securityManager.allowRequestFrom(remoteHost, maxRequestsPer10Sec = 60)) {
            call.respondText("Too many requests", ContentType.Text.Plain, HttpStatusCode.TooManyRequests)
            return
        }

        val ipParam = call.request.queryParameters["ip"]?.trim()
            ?.takeIf { NetworkUtils.isValidIpv4(it) }
            ?: NetworkUtils.getLocalLanIpAddress()
        val portParam = call.request.queryParameters["port"]?.toIntOrNull()?.takeIf { it in 1..65535 } ?: 8989
        val idParam = call.request.queryParameters["id"]?.trim()?.take(64)
        val nameParam = call.request.queryParameters["name"]?.trim()?.take(32) ?: hostDisplayName

        val appDeepLink = NetworkUtils.buildPeerConnectLink(
            ip = ipParam,
            port = portParam,
            deviceId = idParam,
            nickname = nameParam
        )
        val safeName = escapeHtml(nameParam)
        val safeEndpoint = escapeHtml("$ipParam:$portParam")
        val safeDeepLink = escapeHtml(appDeepLink)

        val html = """
            <!DOCTYPE html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width,initial-scale=1" />
              <title>Connect to $safeName • HearthLink</title>
              <style>
                body{margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;background:#0D121D;color:#EEF3FF;font-family:-apple-system,BlinkMacSystemFont,Segoe UI,Roboto,sans-serif;padding:20px;}
                .card{max-width:420px;width:100%;background:rgba(255,255,255,.07);border:1px solid rgba(255,255,255,.14);border-radius:24px;padding:24px;text-align:center;box-shadow:0 20px 50px rgba(0,0,0,.4);}
                .badge{display:inline-block;padding:4px 12px;border-radius:999px;background:rgba(56,189,248,.16);color:#7DD3FC;font-size:12px;font-weight:700;letter-spacing:.4px;}
                h1{margin:14px 0 6px;font-size:22px;}
                .sub{color:#9FB0CC;font-size:14px;margin-bottom:20px;}
                .endpoint{background:rgba(0,0,0,.32);border:1px solid rgba(255,255,255,.1);border-radius:14px;padding:12px;font-family:monospace;font-size:15px;margin-bottom:18px;word-break:break-all;}
                .btn{display:block;width:100%;box-sizing:border-box;padding:14px 16px;border-radius:14px;background:linear-gradient(135deg,#0EA5E9,#2563EB);color:#fff;text-decoration:none;font-weight:700;font-size:15px;border:none;cursor:pointer;margin-bottom:10px;}
                .btn-sec{background:rgba(255,255,255,.1);color:#EEF3FF;}
              </style>
            </head>
            <body>
              <div class="card">
                <div class="badge">LOCAL WI-FI PEER</div>
                <h1>$safeName</h1>
                <div class="sub">Tap below to add and connect to this device in HearthLink on local Wi-Fi.</div>
                <div class="endpoint">$safeEndpoint</div>
                <a class="btn" href="$safeDeepLink">Open in HearthLink</a>
                <button class="btn btn-sec" onclick="copyText('$safeEndpoint')">Copy IP:Port</button>
              </div>
              <script>
                function copyText(txt){
                  if(navigator.clipboard){navigator.clipboard.writeText(txt);}
                  else{var t=document.createElement('textarea');t.value=txt;document.body.appendChild(t);t.select();document.execCommand('copy');document.body.removeChild(t);}
                }
              </script>
            </body>
            </html>
        """.trimIndent()
        call.respondText(html, ContentType.Text.Html, HttpStatusCode.OK)
    }

    private fun escapeHtml(raw: String): String = buildString(raw.length) {
        raw.forEach { ch ->
            when (ch) {
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '&' -> append("&amp;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(ch)
            }
        }
    }
}
