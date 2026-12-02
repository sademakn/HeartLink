package com.example.network.tv

import android.util.Log
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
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
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.consumeEach
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@JsonClass(generateAdapter = true)
data class TvSignalingPacket(
    val type: String, // "TV_READY", "SDP_OFFER", "SDP_ANSWER", "ICE_CANDIDATE"
    val sdp: String? = null,
    val candidate: String? = null,
    val sdpMid: String? = null,
    val sdpMLineIndex: Int? = null
)

class TvCastServer {
    companion object {
        private const val TAG = "TvCastServer"
        const val TV_PORT = 8080
    }

    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val adapter = moshi.adapter(TvSignalingPacket::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var server: EmbeddedServer<*, *>? = null
    @Volatile
    private var activeTvSession: DefaultWebSocketSession? = null

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _tvConnected = MutableStateFlow(false)
    val tvConnected: StateFlow<Boolean> = _tvConnected.asStateFlow()

    private val _tvEvents = MutableSharedFlow<TvSignalingPacket>(
        replay = 0,
        extraBufferCapacity = 32
    )
    val tvEvents: SharedFlow<TvSignalingPacket> = _tvEvents.asSharedFlow()

    fun start(callerName: String, port: Int = TV_PORT) {
        if (server != null) return
        scope.launch {
            runCatching {
                val created = embeddedServer(CIO, host = "0.0.0.0", port = port) {
                    install(WebSockets)
                    routing {
                        get("/") {
                            call.respondText(
                                buildTvReceiverHtml(callerName),
                                ContentType.Text.Html,
                                HttpStatusCode.OK
                            )
                        }
                        webSocket("/tv-ws") {
                            activeTvSession = this
                            _tvConnected.value = true
                            Log.i(TAG, "Smart TV browser connected to /tv-ws")
                            try {
                                incoming.consumeEach { frame ->
                                    if (frame is Frame.Text) {
                                        val pkt = runCatching {
                                            adapter.fromJson(frame.readText())
                                        }.getOrNull()
                                        if (pkt != null) {
                                            _tvEvents.emit(pkt)
                                        }
                                    }
                                }
                            } catch (e: Exception) {
                                Log.d(TAG, "TV WebSocket closed: ${e.message}")
                            } finally {
                                if (activeTvSession == this) {
                                    activeTvSession = null
                                    _tvConnected.value = false
                                }
                            }
                        }
                    }
                }
                server = created
                _isRunning.value = true
                created.start(wait = false)
                Log.i(TAG, "TV Cast HTTP/WS server running on port $port")
            }.onFailure {
                server = null
                _isRunning.value = false
                Log.e(TAG, "Failed starting TV Cast server: ${it.message}")
            }
        }
    }

    fun sendToTv(packet: TvSignalingPacket) {
        val session = activeTvSession ?: return
        val json = adapter.toJson(packet)
        scope.launch {
            runCatching { session.send(json) }
        }
    }

    fun stop() {
        runCatching { server?.stop(150, 400) }
        server = null
        activeTvSession = null
        _isRunning.value = false
        _tvConnected.value = false
    }

    private fun buildTvReceiverHtml(callerName: String): String {
        val safeCaller = callerName.replace("<", "&lt;").replace(">", "&gt;")
        return """
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>HearthLink TV Viewer</title>
<style>
  * { box-sizing: border-box; margin: 0; padding: 0; }
  body {
    background: #0B0F15;
    color: #F4EFE6;
    font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
    height: 100vh;
    width: 100vw;
    overflow: hidden;
    display: flex;
    align-items: center;
    justify-content: center;
  }
  video {
    width: 100%;
    height: 100%;
    object-fit: contain;
    background: #000;
  }
  .hud {
    position: fixed;
    top: 24px;
    left: 24px;
    background: rgba(14, 18, 24, 0.78);
    border: 1px solid rgba(255, 159, 104, 0.35);
    padding: 12px 20px;
    border-radius: 14px;
    display: flex;
    align-items: center;
    gap: 12px;
    backdrop-filter: blur(8px);
  }
  .dot {
    width: 12px;
    height: 12px;
    border-radius: 50%;
    background: #FF9F68;
    animation: pulse 1.6s infinite;
  }
  @keyframes pulse {
    0% { opacity: 1; transform: scale(1); }
    50% { opacity: 0.45; transform: scale(0.85); }
    100% { opacity: 1; transform: scale(1); }
  }
  .status-overlay {
    position: fixed;
    bottom: 28px;
    right: 28px;
    background: rgba(14, 18, 24, 0.72);
    padding: 8px 14px;
    border-radius: 10px;
    font-size: 14px;
    color: #9FB0C4;
  }
</style>
</head>
<body>
  <video id="tvVideo" autoplay playsinline muted></video>
  <div class="hud">
    <div class="dot"></div>
    <div>
      <div style="font-weight:700;font-size:16px;">HearthLink TV View &bull; $safeCaller</div>
      <div style="font-size:12px;color:#9FB0C4;">Video-only LAN relay (Audio stays on phone)</div>
    </div>
  </div>
  <div id="status" class="status-overlay">Connecting to phone...</div>
  <script>
    const videoEl = document.getElementById('tvVideo');
    const statusEl = document.getElementById('status');
    const wsProto = location.protocol === 'https:' ? 'wss:' : 'ws:';
    const ws = new WebSocket(wsProto + '//' + location.host + '/tv-ws');
    let pc = null;

    function createPc() {
      pc = new RTCPeerConnection({ iceServers: [] });
      pc.ontrack = (event) => {
        if (event.streams && event.streams[0]) {
          videoEl.srcObject = event.streams[0];
        } else {
          const stream = new MediaStream([event.track]);
          videoEl.srcObject = stream;
        }
        statusEl.textContent = 'Live LAN Stream Active';
      };
      pc.onicecandidate = (event) => {
        if (event.candidate) {
          ws.send(JSON.stringify({
            type: 'ICE_CANDIDATE',
            candidate: event.candidate.candidate,
            sdpMid: event.candidate.sdpMid,
            sdpMLineIndex: event.candidate.sdpMLineIndex
          }));
        }
      };
      pc.onconnectionstatechange = () => {
        statusEl.textContent = 'WebRTC: ' + pc.connectionState;
      };
    }

    ws.onopen = () => {
      statusEl.textContent = 'Requesting video stream...';
      createPc();
      ws.send(JSON.stringify({ type: 'TV_READY' }));
    };

    ws.onmessage = async (msg) => {
      const data = JSON.parse(msg.data);
      if (data.type === 'SDP_OFFER' && data.sdp) {
        if (!pc) createPc();
        await pc.setRemoteDescription({ type: 'offer', sdp: data.sdp });
        const answer = await pc.createAnswer();
        await pc.setLocalDescription(answer);
        ws.send(JSON.stringify({ type: 'SDP_ANSWER', sdp: answer.sdp }));
      } else if (data.type === 'ICE_CANDIDATE' && data.candidate && pc) {
        try {
          await pc.addIceCandidate({
            candidate: data.candidate,
            sdpMid: data.sdpMid,
            sdpMLineIndex: data.sdpMLineIndex || 0
          });
        } catch (e) {}
      }
    };

    ws.onclose = () => {
      statusEl.textContent = 'Cast session ended';
    };
  </script>
</body>
</html>
        """.trimIndent()
    }
}
