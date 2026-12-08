package com.example.network.discovery

import android.util.Log
import com.example.core.model.DeviceRole
import com.example.core.model.PeerDevice
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress

@JsonClass(generateAdapter = true)
data class UdpDiscoveryBeacon(
    val magic: String = "HEARTHLINK_V1",
    val deviceId: String,
    val nickname: String,
    val port: Int,
    val role: String,
    val senderIp: String = "",
    val gossipPeers: List<String> = emptyList(),
    val timestamp: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
data class UdpSignalingEnvelope(
    val magic: String = "HEARTHLINK_SIG_V1",
    val payloadJson: String
)

/**
 * Complementary UDP Broadcast & Peer Gossip discovery engine.
 * Works reliably on Android Mobile Hotspots (where mDNS/NSD often fails on host devices)
 * and shares known peer endpoints across multi-router campus Wi-Fi topologies.
 */
class UdpDiscoveryManager {
    companion object {
        private const val TAG = "UdpDiscoveryManager"
        const val UDP_DISCOVERY_PORT = 8990
        private const val FAST_BURST_INTERVAL_MS = 3_500L
        private const val BEACON_INTERVAL_MS = 18_000L
        private const val STALE_PEER_MS = 48_000L
        private const val EXPIRY_CHECK_INTERVAL_MS = 20_000L
        private const val MAX_UDP_PACKET_BYTES = 32_768
        const val MAGIC_SIGNALING = "HEARTHLINK_SIG_V1"
    }

    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val adapter = moshi.adapter(UdpDiscoveryBeacon::class.java)
    private val sigEnvelopeAdapter = moshi.adapter(UdpSignalingEnvelope::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    var onSignalingPacketReceived: ((payloadJson: String, remoteIp: String) -> Unit)? = null

    @Volatile
    var udpSocketBinder: ((DatagramSocket) -> Unit)? = null

    private var listenerJob: Job? = null
    private var broadcasterJob: Job? = null
    private var cleanupJob: Job? = null
    private var listenSocket: DatagramSocket? = null

    @Volatile
    private var localUuid: String = ""
    @Volatile
    private var localNickname: String = ""
    @Volatile
    private var localRole: DeviceRole = DeviceRole.INTERCOM
    @Volatile
    private var localSignalingPort: Int = 8989

    private val _discoveredPeers = MutableStateFlow<Map<String, PeerDevice>>(emptyMap())
    val discoveredPeers: StateFlow<Map<String, PeerDevice>> = _discoveredPeers.asStateFlow()

    fun start(uuid: String, nickname: String, role: DeviceRole, signalingPort: Int) {
        localUuid = uuid
        localNickname = nickname
        localRole = role
        localSignalingPort = signalingPort

        if (listenerJob?.isActive != true) {
            startListener()
        }
        if (broadcasterJob?.isActive != true) {
            startBroadcaster()
        }
        if (cleanupJob?.isActive != true) {
            startExpiryLoop()
        }
    }

    fun updateIdentity(uuid: String, nickname: String, role: DeviceRole, signalingPort: Int) {
        localUuid = uuid
        localNickname = nickname
        localRole = role
        localSignalingPort = signalingPort
        triggerBurst()
    }

    fun triggerBurst() {
        scope.launch {
            sendBeaconOnce()
        }
    }

    fun sendUnicastSignaling(
        targetIp: String,
        payloadJson: String,
        port: Int = UDP_DISCOVERY_PORT
    ): Boolean {
        val cleanIp = NetworkUtils.extractCleanIpv4(targetIp) ?: return false
        val envelopeBytes = sigEnvelopeAdapter.toJson(
            UdpSignalingEnvelope(payloadJson = payloadJson)
        ).toByteArray(Charsets.UTF_8)
        if (envelopeBytes.size > MAX_UDP_PACKET_BYTES) {
            Log.w(TAG, "UDP signaling packet too large (${envelopeBytes.size} bytes) for $cleanIp")
            return false
        }
        return runCatching {
            DatagramSocket().use { sock ->
                udpSocketBinder?.invoke(sock)
                val addr = InetAddress.getByName(cleanIp)
                val pkt = DatagramPacket(envelopeBytes, envelopeBytes.size, addr, port)
                sock.send(pkt)
            }
            true
        }.onFailure {
            Log.w(TAG, "UDP unicast signaling send failed to $cleanIp:$port -> ${it.message}")
        }.getOrDefault(false)
    }

    /**
     * Records a peer discovered out-of-band (e.g. via incoming signaling heartbeat/call
     * or peer gossip across campus Wi-Fi subnets).
     */
    fun upsertLivePeer(
        deviceId: String,
        nickname: String,
        ipAddress: String,
        port: Int,
        role: DeviceRole
    ) {
        if (deviceId.isBlank() || deviceId == localUuid) return
        if (!NetworkUtils.isValidIpv4(ipAddress) || ipAddress == "0.0.0.0") return
        val peer = PeerDevice(
            deviceId = deviceId,
            nickname = nickname.ifBlank { "Device ($ipAddress)" },
            ipAddress = ipAddress,
            port = port.takeIf { it in 1..65535 } ?: 8989,
            role = role,
            isSaved = false,
            isOnline = true,
            isManual = false,
            lastSeenAt = System.currentTimeMillis()
        )
        _discoveredPeers.update { it + (deviceId to peer) }
    }

    fun stop() {
        listenerJob?.cancel()
        listenerJob = null
        broadcasterJob?.cancel()
        broadcasterJob = null
        cleanupJob?.cancel()
        cleanupJob = null
        runCatching { listenSocket?.close() }
        listenSocket = null
        _discoveredPeers.value = emptyMap()
    }

    private fun startListener() {
        listenerJob = scope.launch {
            val socket = runCatching {
                DatagramSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    bind(InetSocketAddress(UDP_DISCOVERY_PORT))
                }
            }.getOrElse { err ->
                Log.w(TAG, "UDP discovery bind :$UDP_DISCOVERY_PORT failed: ${err.message}")
                return@launch
            }
            listenSocket = socket
            val buffer = ByteArray(MAX_UDP_PACKET_BYTES)
            while (isActive && !socket.isClosed) {
                try {
                    val packet = DatagramPacket(buffer, buffer.size)
                    socket.receive(packet)
                    val remoteIp = NetworkUtils.extractCleanIpv4(packet.address?.hostAddress)
                        ?: packet.address?.hostAddress
                        ?: continue
                    val raw = String(packet.data, packet.offset, packet.length, Charsets.UTF_8)
                    if (raw.length > MAX_UDP_PACKET_BYTES) continue
                    if (raw.contains(MAGIC_SIGNALING)) {
                        val envelope = runCatching { sigEnvelopeAdapter.fromJson(raw) }.getOrNull()
                        if (envelope != null && envelope.magic == MAGIC_SIGNALING && envelope.payloadJson.isNotBlank()) {
                            onSignalingPacketReceived?.invoke(envelope.payloadJson, remoteIp)
                            continue
                        }
                    }
                    val beacon = runCatching { adapter.fromJson(raw) }.getOrNull() ?: continue
                    if (beacon.magic != "HEARTHLINK_V1" || beacon.deviceId == localUuid) continue

                    val effectiveIp = if (NetworkUtils.isValidIpv4(remoteIp) && remoteIp != "0.0.0.0") {
                        remoteIp
                    } else {
                        beacon.senderIp
                    }
                    val role = runCatching { DeviceRole.valueOf(beacon.role) }.getOrDefault(DeviceRole.INTERCOM)
                    upsertLivePeer(
                        deviceId = beacon.deviceId,
                        nickname = beacon.nickname,
                        ipAddress = effectiveIp,
                        port = beacon.port,
                        role = role
                    )

                    // Ingest gossiped peers (only if valid IPv4 & distinct from self)
                    beacon.gossipPeers.take(12).forEach { entry ->
                        val parts = entry.split("|")
                        if (parts.size >= 4) {
                            val gId = parts[0]
                            val gName = parts[1]
                            val gIp = parts[2]
                            val gPort = parts[3].toIntOrNull() ?: 8989
                            val gRole = parts.getOrNull(4)?.let {
                                runCatching { DeviceRole.valueOf(it) }.getOrNull()
                            } ?: DeviceRole.INTERCOM
                            if (gId != localUuid && NetworkUtils.isValidIpv4(gIp) && !_discoveredPeers.value.containsKey(gId)) {
                                upsertLivePeer(gId, gName, gIp, gPort, gRole)
                            }
                        }
                    }
                } catch (_: Exception) {
                    if (socket.isClosed) break
                }
            }
        }
    }

    private fun startBroadcaster() {
        broadcasterJob = scope.launch {
            var burstCount = 0
            while (isActive) {
                sendBeaconOnce()
                val nextDelay = if (burstCount < 3) {
                    burstCount++
                    FAST_BURST_INTERVAL_MS
                } else {
                    BEACON_INTERVAL_MS
                }
                delay(nextDelay)
            }
        }
    }

    private fun startExpiryLoop() {
        cleanupJob = scope.launch {
            while (isActive) {
                delay(EXPIRY_CHECK_INTERVAL_MS)
                val cutoff = System.currentTimeMillis() - STALE_PEER_MS
                _discoveredPeers.update { map ->
                    if (map.values.none { it.lastSeenAt < cutoff }) {
                        map
                    } else {
                        map.filterValues { it.lastSeenAt >= cutoff }
                    }
                }
            }
        }
    }

    private fun sendBeaconOnce() {
        val uuid = localUuid
        if (uuid.isBlank()) return
        val interfaces = NetworkUtils.getAllLocalLanInterfaces()
        if (interfaces.isEmpty()) return

        val gossip = _discoveredPeers.value.values.take(10).map { p ->
            "${p.deviceId}|${p.nickname.replace("|", " ")}|${p.ipAddress}|${p.port}|${p.role.name}"
        }
        val targets = NetworkUtils.getBroadcastAddresses()

        runCatching {
            DatagramSocket().use { sendSocket ->
                sendSocket.broadcast = true
                udpSocketBinder?.invoke(sendSocket)
                for (iface in interfaces) {
                    val beacon = UdpDiscoveryBeacon(
                        deviceId = uuid,
                        nickname = localNickname.ifBlank { "Family Device" },
                        port = localSignalingPort,
                        role = localRole.name,
                        senderIp = iface.ipAddress,
                        gossipPeers = gossip
                    )
                    val bytes = adapter.toJson(beacon).toByteArray(Charsets.UTF_8)
                    for (bcast in targets) {
                        runCatching {
                            val addr = InetAddress.getByName(bcast)
                            val pkt = DatagramPacket(bytes, bytes.size, addr, UDP_DISCOVERY_PORT)
                            sendSocket.send(pkt)
                        }
                    }
                }
            }
        }.onFailure {
            Log.d(TAG, "UDP beacon send skipped: ${it.message}")
        }
    }
}
