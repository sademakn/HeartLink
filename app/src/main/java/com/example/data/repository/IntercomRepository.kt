package com.example.data.repository

import com.example.core.model.AlertEventEntity
import com.example.core.model.ContactEntity
import com.example.core.model.DeviceRole
import com.example.core.model.PeerDevice
import com.example.core.model.SignalingMessage
import com.example.core.model.SignalingType
import com.example.data.local.AlertEventDao
import com.example.data.local.ContactDao
import com.example.data.local.PreferencesRepository
import com.example.network.discovery.NetworkUtils
import com.example.network.discovery.NsdDiscoveryManager
import com.example.network.signaling.SignalingEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class IntercomRepository(
    private val contactDao: ContactDao,
    private val alertEventDao: AlertEventDao,
    val preferences: PreferencesRepository,
    val nsdDiscovery: NsdDiscoveryManager,
    val signalingEngine: SignalingEngine
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val manualPeers = MutableStateFlow<Map<String, PeerDevice>>(emptyMap())

    val recentAlerts: Flow<List<AlertEventEntity>> = alertEventDao.observeRecentAlerts()

    val peers: StateFlow<List<PeerDevice>> = combine(
        contactDao.observeContacts(),
        nsdDiscovery.discoveredPeers,
        manualPeers
    ) { savedList, discoveredMap, manualMap ->
        val merged = linkedMapOf<String, PeerDevice>()

        // 1. Saved contacts first, updated dynamically if NSD resolved their latest IP
        for (saved in savedList) {
            val live = discoveredMap[saved.deviceId]
                ?: discoveredMap.values.firstOrNull { it.ipAddress == saved.lastKnownIp }
            val role = live?.role ?: runCatching { DeviceRole.valueOf(saved.role) }
                .getOrDefault(DeviceRole.INTERCOM)
            merged[saved.deviceId] = PeerDevice(
                deviceId = saved.deviceId,
                nickname = saved.nickname,
                ipAddress = live?.ipAddress ?: saved.lastKnownIp,
                port = live?.port ?: saved.port,
                role = role,
                isSaved = true,
                isOnline = live != null || manualMap[saved.deviceId]?.isOnline == true,
                isManual = false,
                lastSeenAt = live?.lastSeenAt ?: saved.addedAt
            )
        }

        // 2. Unsaved NSD discovered peers
        for ((id, live) in discoveredMap) {
            if (!merged.containsKey(id)) {
                merged[id] = live
            }
        }

        // 3. Manual IP peers
        for ((id, manual) in manualMap) {
            if (!merged.containsKey(id)) {
                merged[id] = manual
            }
        }

        merged.values.sortedWith(
            compareByDescending<PeerDevice> { it.isOnline }
                .thenByDescending { it.isSaved }
                .thenBy { it.nickname.lowercase() }
        )
    }.stateIn(scope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        // Keep Room cached IPs dynamically updated whenever NSD resolves a saved contact's new DHCP IP
        scope.launch {
            nsdDiscovery.discoveredPeers.collect { discoveredMap ->
                discoveredMap.values.forEach { live ->
                    val existing = contactDao.getContactById(live.deviceId)
                    if (existing != null &&
                        (existing.lastKnownIp != live.ipAddress || existing.role != live.role.name)
                    ) {
                        contactDao.updateEndpoint(
                            deviceId = live.deviceId,
                            ip = live.ipAddress,
                            port = live.port,
                            role = live.role.name
                        )
                    }
                }
            }
        }
    }

    suspend fun saveDevice(peer: PeerDevice, customNickname: String? = null) {
        val name = customNickname?.trim()?.takeIf { it.isNotEmpty() } ?: peer.nickname
        contactDao.upsertContact(
            ContactEntity(
                deviceId = peer.deviceId,
                nickname = name,
                lastKnownIp = peer.ipAddress,
                port = peer.port,
                role = peer.role.name
            )
        )
    }

    suspend fun renameSavedDevice(deviceId: String, nickname: String) {
        val clean = nickname.trim()
        if (clean.isNotEmpty()) {
            contactDao.renameContact(deviceId, clean)
        }
    }

    suspend fun deleteSavedDevice(deviceId: String) {
        contactDao.deleteContact(deviceId)
    }

    suspend fun addOrVerifyManualIp(ip: String, nickname: String, port: Int = SignalingEngine.SIGNALING_PORT): Boolean {
        val parsed = NetworkUtils.parseIpv4AndPort(ip) ?: return false
        val cleanIp = parsed.first
        val explicitPort = parsed.second
        val resolvedPort: Int
        val reachable: Boolean
        if (explicitPort != null) {
            resolvedPort = explicitPort
            reachable = signalingEngine.pingPeer(cleanIp, explicitPort)
        } else {
            val candidates = (0..4).map { port + it }
            val probeResults = coroutineScope {
                candidates.map { candidatePort ->
                    async(Dispatchers.IO) {
                        candidatePort to signalingEngine.pingPeer(cleanIp, candidatePort)
                    }
                }.awaitAll()
            }
            val foundPort = probeResults.firstOrNull { it.second }?.first
            reachable = foundPort != null
            resolvedPort = foundPort ?: port
        }

        val id = "manual-$cleanIp"
        val peer = PeerDevice(
            deviceId = id,
            nickname = nickname.trim().ifEmpty { "Device ($cleanIp)" },
            ipAddress = cleanIp,
            port = resolvedPort,
            role = DeviceRole.INTERCOM,
            isSaved = false,
            isOnline = reachable,
            isManual = true,
            lastSeenAt = System.currentTimeMillis()
        )
        manualPeers.update { it + (id to peer) }
        if (reachable) {
            val identity = preferences.ensureDeviceIdentity()
            val localIp = NetworkUtils.getLocalLanIpAddress()
            signalingEngine.sendMessage(
                targetIp = cleanIp,
                targetPort = resolvedPort,
                message = SignalingMessage(
                    type = SignalingType.HEARTBEAT,
                    senderId = identity.uuid,
                    senderName = identity.nickname,
                    senderIp = localIp,
                    senderPort = signalingEngine.activePort.value,
                    senderRole = identity.role.name
                )
            )
        }
        return reachable
    }

    suspend fun refreshHeartbeats() = coroutineScope {
        val identity = preferences.identityFlow.first()
        val localIp = NetworkUtils.getLocalLanIpAddress()
        val currentPeers = peers.value
        currentPeers.map { peer ->
            async(Dispatchers.IO) {
                val ok = signalingEngine.pingPeer(peer.ipAddress, peer.port)
                if (peer.isManual) {
                    manualPeers.update { map ->
                        map[peer.deviceId]?.let { map + (peer.deviceId to it.copy(isOnline = ok)) } ?: map
                    }
                }
                if (ok) {
                    signalingEngine.sendMessage(
                        peer.ipAddress,
                        peer.port,
                        SignalingMessage(
                            type = SignalingType.HEARTBEAT,
                            senderId = identity.uuid,
                            senderName = identity.nickname,
                            senderIp = localIp,
                            senderRole = identity.role.name
                        )
                    )
                }
            }
        }.awaitAll()
    }

    suspend fun logAlert(event: AlertEventEntity) {
        alertEventDao.insertAlert(event)
    }

    suspend fun clearAlerts() {
        alertEventDao.clearAll()
    }
}
