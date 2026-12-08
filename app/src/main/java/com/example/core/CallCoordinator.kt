package com.example.core

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import android.widget.Toast
import com.example.babymonitor.CryDetectorEngine
import com.example.babymonitor.MotionDetectorAnalyzer
import com.example.babymonitor.SoothingAudioEngine
import com.example.core.model.ActiveLanCallRoom
import com.example.core.model.AlertEventEntity
import com.example.core.model.AlertType
import com.example.core.model.AppLanguage
import com.example.core.model.AppThemeMode
import com.example.core.model.BandwidthMode
import com.example.core.model.CallLogEntity
import com.example.core.model.CallReactionUi
import com.example.core.model.CallState
import com.example.core.model.DeviceRole
import com.example.core.model.GroupParticipantUi
import com.example.core.model.InCallChatBubble
import com.example.core.model.LullabyMode
import com.example.core.model.PeerDevice
import com.example.core.model.SignalingMessage
import com.example.core.model.SignalingType
import com.example.core.model.VideoFilterMode
import com.example.data.local.BabyMonitorConfig
import com.example.data.local.DeviceIdentity
import com.example.data.repository.ChatRepository
import com.example.data.repository.IntercomRepository
import com.example.network.discovery.LocalLanInterface
import com.example.network.discovery.NetworkUtils
import com.example.network.security.LanSecurityManager
import com.example.network.signaling.SignalingEngine
import com.example.network.transfer.LanTransferEngine
import com.example.network.tv.BabyPortalBroadcast
import com.example.network.tv.TvCastServer
import com.example.network.tv.TvSignalingPacket
import com.example.network.tv.WebPortalPacket
import com.example.service.IntercomForegroundService
import com.example.webrtc.GroupWebRtcManager
import com.example.webrtc.LanWebRtcManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.webrtc.IceCandidate
import java.util.UUID

class CallCoordinator(
    private val context: Context,
    val repository: IntercomRepository,
    val chatRepository: ChatRepository,
    val webRtcManager: LanWebRtcManager,
    val groupWebRtcManager: GroupWebRtcManager,
    val tvCastServer: TvCastServer,
    val cryDetector: CryDetectorEngine,
    val securityManager: LanSecurityManager = LanSecurityManager(),
    val lanTransferEngine: LanTransferEngine? = null
) {
    companion object {
        private const val TAG = "CallCoordinator"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val identity: StateFlow<DeviceIdentity> = repository.preferences.identityFlow
        .stateIn(scope, SharingStarted.Eagerly, DeviceIdentity("", "Family Phone", DeviceRole.INTERCOM, false, BandwidthMode.BALANCED_480P))

    val babyConfig: StateFlow<BabyMonitorConfig> = repository.preferences.babyConfigFlow
        .stateIn(scope, SharingStarted.Eagerly, BabyMonitorConfig())

    private val _callState = MutableStateFlow<CallState>(CallState.Idle)
    val callState: StateFlow<CallState> = _callState.asStateFlow()

    private val _isBabyStationArmed = MutableStateFlow(false)
    val isBabyStationArmed: StateFlow<Boolean> = _isBabyStationArmed.asStateFlow()

    private val _isBlackoutMode = MutableStateFlow(false)
    val isBlackoutMode: StateFlow<Boolean> = _isBlackoutMode.asStateFlow()

    private val _isTvCasting = MutableStateFlow(false)
    val isTvCasting: StateFlow<Boolean> = _isTvCasting.asStateFlow()

    private val _parentTalkingToStation = MutableStateFlow(false)
    val parentTalkingToStation: StateFlow<Boolean> = _parentTalkingToStation.asStateFlow()

    private val _localIp = MutableStateFlow("0.0.0.0")
    val localIp: StateFlow<String> = _localIp.asStateFlow()

    private val _localInterfaces = MutableStateFlow<List<LocalLanInterface>>(emptyList())
    val localInterfaces: StateFlow<List<LocalLanInterface>> = _localInterfaces.asStateFlow()

    private val _portalToken = MutableStateFlow(securityManager.portalToken)
    val portalToken: StateFlow<String> = _portalToken.asStateFlow()

    // Parent phone opt-in: which Baby Station deviceIds this phone wants alarm notifications from
    val subscribedStationIds: StateFlow<Set<String>> = repository.preferences.subscribedStationIdsFlow
        .stateIn(scope, SharingStarted.Eagerly, emptySet())

    // Baby Station side: which parent deviceIds have explicitly opted in to receive alerts
    private val _subscribedWatchers = MutableStateFlow<Set<String>>(emptySet())
    val subscribedWatchers: StateFlow<Set<String>> = _subscribedWatchers.asStateFlow()

    private val _exitRequested = MutableStateFlow(false)
    val exitRequested: StateFlow<Boolean> = _exitRequested.asStateFlow()

    private val _activeLanGroupCalls = MutableStateFlow<List<ActiveLanCallRoom>>(emptyList())
    val activeLanGroupCalls: StateFlow<List<ActiveLanCallRoom>> = _activeLanGroupCalls.asStateFlow()

    private val _callReactions = MutableStateFlow<List<CallReactionUi>>(emptyList())
    val callReactions: StateFlow<List<CallReactionUi>> = _callReactions.asStateFlow()

    private val _inCallChatMessages = MutableStateFlow<List<InCallChatBubble>>(emptyList())
    val inCallChatMessages: StateFlow<List<InCallChatBubble>> = _inCallChatMessages.asStateFlow()

    private var activePeerIp: String = ""
    private var activePeerPort: Int = SignalingEngine.SIGNALING_PORT
    private var activeCallId: String = ""
    private var activeCallDirection: String = "OUTGOING"
    private var activeRingtone: Ringtone? = null
    private var incomingIsWebGuest: Boolean = false
    private var isWebGuestSession: Boolean = false
    private var isWebBabySession: Boolean = false
    private var incomingIsGroupInvite: Boolean = false
    private var incomingGroupId: String? = null
    private var incomingGroupName: String? = null
    private var incomingGroupHostIp: String = ""
    private var incomingGroupHostPort: Int = SignalingEngine.SIGNALING_PORT
    private var incomingGroupEndpoints: List<GroupParticipantUi> = emptyList()
    private var groupAnnounceJob: Job? = null
    private var disconnectGraceJob: Job? = null
    private val isStartingScreenShare = java.util.concurrent.atomic.AtomicBoolean(false)

    val soothingAudio = SoothingAudioEngine()

    val motionAnalyzer = MotionDetectorAnalyzer { score ->
        onStationAlertTriggered(
            type = AlertType.MOTION,
            confidence = score,
            message = "Movement detected in crib (${(score * 100).toInt()}%)"
        )
    }

    init {
        observeSecurityPasscode()
        wireSignalingAndUdpNetworkBinders()
        observeSignaling()
        observeTvServer()
        observeWebPortal()
        observeBabyWebCommands()
        observeBabyConfig()
        observeBabyTelemetryBroadcast()
        observeLanRoomExpiry()
        syncSubscriptionsOnDiscovery()
        observeCallStateForForegroundService()
        observeOnlinePeersForChatSync()
    }

    private fun wireSignalingAndUdpNetworkBinders() {
        repository.signalingEngine.wifiNetworkProvider = {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            cm?.let { NetworkUtils.findBestWifiNetwork(it) }
        }
        repository.udpDiscovery.udpSocketBinder = { sock ->
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            cm?.let { NetworkUtils.findBestWifiNetwork(it) }?.let { net ->
                runCatching { net.bindSocket(sock) }
            }
        }
    }

    private fun observeSecurityPasscode() {
        scope.launch {
            repository.preferences.identityFlow.collect { id ->
                securityManager.setNetworkPasscode(id.networkPasscode)
            }
        }
    }

    @Volatile
    private var isLanStackRunning = false
    private var defaultNetworkCallback: ConnectivityManager.NetworkCallback? = null
    private var wifiNetworkCallback: ConnectivityManager.NetworkCallback? = null

    fun startLanStack() {
        if (isLanStackRunning) return
        isLanStackRunning = true
        _exitRequested.value = false
        registerConnectivityWatchers()
        scope.launch {
            val id = repository.preferences.ensureDeviceIdentity()
            securityManager.setNetworkPasscode(id.networkPasscode)
            val ifaces = withContext(Dispatchers.IO) { NetworkUtils.getAllLocalLanInterfaces() }
            val myIp = ifaces.firstOrNull()?.ipAddress ?: "0.0.0.0"
            _localInterfaces.value = ifaces
            _localIp.value = myIp
            repository.signalingEngine.startServer(SignalingEngine.SIGNALING_PORT) { boundSigPort ->
                repository.nsdDiscovery.start(id.uuid, id.nickname, id.role, boundSigPort)
                repository.udpDiscovery.start(id.uuid, id.nickname, id.role, boundSigPort)
                tvCastServer.start(
                    callerName = id.nickname,
                    port = TvCastServer.TV_PORT,
                    lanIp = myIp,
                    excludedPorts = setOf(boundSigPort)
                )
                lanTransferEngine?.startServer(
                    preferredPort = LanTransferEngine.DEFAULT_TRANSFER_PORT,
                    excludedPorts = setOf(boundSigPort, TvCastServer.TV_PORT, TvCastServer.TV_PORT + 1)
                )
            }
            IntercomForegroundService.startOrUpdate(context, isStationArmed = _isBabyStationArmed.value)
        }
    }

    private fun registerConnectivityWatchers() {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        applyWifiProcessBindingIfNeeded(cm)
        if (defaultNetworkCallback == null) {
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    applyWifiProcessBindingIfNeeded(cm)
                    if (isLanStackRunning) refreshNetwork()
                }

                override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                    applyWifiProcessBindingIfNeeded(cm)
                    if (isLanStackRunning) refreshNetwork()
                }

                override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                    applyWifiProcessBindingIfNeeded(cm)
                }

                override fun onLost(network: Network) {
                    applyWifiProcessBindingIfNeeded(cm)
                    if (isLanStackRunning) refreshNetwork()
                }
            }
            defaultNetworkCallback = cb
            runCatching { cm.registerDefaultNetworkCallback(cb) }
        }
        if (wifiNetworkCallback == null) {
            val wifiCb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    applyWifiProcessBindingIfNeeded(cm)
                    if (isLanStackRunning) refreshNetwork()
                }

                override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                    applyWifiProcessBindingIfNeeded(cm)
                    if (isLanStackRunning) refreshNetwork()
                }

                override fun onLost(network: Network) {
                    applyWifiProcessBindingIfNeeded(cm)
                    if (isLanStackRunning) refreshNetwork()
                }
            }
            wifiNetworkCallback = wifiCb
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
                .build()
            runCatching { cm.registerNetworkCallback(request, wifiCb) }
        }
    }

    private fun unregisterConnectivityWatchers() {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        defaultNetworkCallback?.let { runCatching { cm.unregisterNetworkCallback(it) } }
        wifiNetworkCallback?.let { runCatching { cm.unregisterNetworkCallback(it) } }
        defaultNetworkCallback = null
        wifiNetworkCallback = null
        runCatching { cm.bindProcessToNetwork(null) }
    }

    private fun applyWifiProcessBindingIfNeeded(cm: ConnectivityManager) {
        val binding = NetworkUtils.findWifiNetworkNeedingProcessBind(cm)
        if (binding != null) {
            val (wifiNet, shouldBind) = binding
            if (shouldBind) {
                runCatching { cm.bindProcessToNetwork(wifiNet) }
                Log.i(TAG, "Bound LAN sockets to Wi-Fi network (HyperOS activeNetwork override detected)")
            } else {
                runCatching { cm.bindProcessToNetwork(null) }
            }
        } else {
            runCatching { cm.bindProcessToNetwork(null) }
        }
    }

    fun refreshNetwork() {
        scope.launch {
            val ifaces = withContext(Dispatchers.IO) { NetworkUtils.getAllLocalLanInterfaces() }
            val myIp = ifaces.firstOrNull()?.ipAddress ?: "0.0.0.0"
            _localInterfaces.value = ifaces
            _localIp.value = myIp
            tvCastServer.updateLanIp(myIp)
            repository.nsdDiscovery.refreshDiscovery()
            repository.udpDiscovery.triggerBurst()
            repository.refreshHeartbeats()
        }
    }

    fun onAppResumed() {
        if (!isLanStackRunning) return
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm != null) {
            applyWifiProcessBindingIfNeeded(cm)
        }
        refreshNetwork()
    }

    fun connectFromDeepLink(rawUri: String, onCompleted: (Boolean, String?) -> Unit = { _, _ -> }) {
        startLanStack()
        val parsed = NetworkUtils.parseConnectInput(rawUri) ?: run {
            onCompleted(false, null)
            return
        }
        scope.launch {
            val ok = runCatching {
                repository.addOrVerifyManualIp(rawUri, parsed.nickname.orEmpty())
            }.getOrDefault(false)
            val display = parsed.nickname?.takeIf { it.isNotBlank() } ?: parsed.ip
            showShortToast(
                if (ok) "Connected to $display on LAN" else "Added $display (offline or unreachable on LAN)"
            )
            onCompleted(ok, display)
        }
    }

    fun shutdownApp(stopServiceToo: Boolean = true) {
        isLanStackRunning = false
        unregisterConnectivityWatchers()
        groupAnnounceJob?.cancel()
        groupAnnounceJob = null
        stopRingtone()
        _isBabyStationArmed.value = false
        _isBlackoutMode.value = false
        _subscribedWatchers.value = emptySet()
        cryDetector.stop()
        soothingAudio.stop()
        motionAnalyzer.reset()
        stopTvCast()
        webRtcManager.stopSession()
        groupWebRtcManager.stopAll()
        tvCastServer.stop()
        _callState.value = CallState.Idle
        _parentTalkingToStation.value = false
        _callReactions.value = emptyList()
        _inCallChatMessages.value = emptyList()
        activePeerIp = ""
        activeCallId = ""
        incomingIsWebGuest = false
        isWebGuestSession = false
        isWebBabySession = false
        incomingIsGroupInvite = false

        repository.nsdDiscovery.stop()
        repository.udpDiscovery.stop()
        repository.signalingEngine.stopServer()
        lanTransferEngine?.stopServer()
        if (stopServiceToo) {
            IntercomForegroundService.stop(context)
        } else {
            IntercomForegroundService.dismissIncomingNotifications(context)
        }
        _exitRequested.value = true
    }

    fun updateIdentityNickname(nickname: String) {
        scope.launch {
            repository.preferences.updateNickname(nickname)
            val updated = repository.preferences.identityFlow.first()
            tvCastServer.updateHostName(updated.nickname)
            val sigPort = repository.signalingEngine.activePort.value
            repository.nsdDiscovery.updateRegistration(
                updated.uuid,
                updated.nickname,
                updated.role,
                sigPort
            )
            repository.udpDiscovery.updateIdentity(
                updated.uuid,
                updated.nickname,
                updated.role,
                sigPort
            )
        }
    }

    fun setTvMode(enabled: Boolean) {
        scope.launch {
            repository.preferences.setTvModeEnabled(enabled)
            val updated = repository.preferences.identityFlow.first()
            val sigPort = repository.signalingEngine.activePort.value
            repository.nsdDiscovery.updateRegistration(
                updated.uuid,
                updated.nickname,
                updated.role,
                sigPort
            )
            repository.udpDiscovery.updateIdentity(
                updated.uuid,
                updated.nickname,
                updated.role,
                sigPort
            )
        }
    }

    fun setLanguage(language: AppLanguage) {
        scope.launch {
            repository.preferences.setLanguage(language)
        }
    }

    fun setThemeMode(mode: AppThemeMode) {
        scope.launch {
            repository.preferences.setThemeMode(mode)
        }
    }

    fun setDefaultBandwidthMode(mode: BandwidthMode) {
        scope.launch {
            repository.preferences.setBandwidthMode(mode)
        }
    }

    fun setChatRetentionDays(days: Int) {
        scope.launch {
            repository.preferences.setChatRetentionDays(days)
            chatRepository.runRetentionAndCapMaintenance()
        }
    }

    fun setNetworkPasscode(passcode: String) {
        scope.launch {
            repository.preferences.setNetworkPasscode(passcode)
            securityManager.setNetworkPasscode(passcode)
        }
    }

    fun rotatePortalToken() {
        _portalToken.value = securityManager.rotatePortalToken()
    }

    fun startCall(peer: PeerDevice, isVideo: Boolean, isBabyFeed: Boolean = false) {
        if (_callState.value !is CallState.Idle && _callState.value !is CallState.Ended) return
        val callId = UUID.randomUUID().toString()
        activeCallId = callId
        activePeerIp = peer.ipAddress
        activePeerPort = peer.port
        activeCallDirection = "OUTGOING"
        _callReactions.value = emptyList()
        _inCallChatMessages.value = emptyList()

        _callState.value = CallState.OutgoingRinging(callId, peer, isVideo, isBabyFeed)

        scope.launch {
            val id = repository.preferences.ensureDeviceIdentity()
            val myIp = NetworkUtils.getLocalLanIpAddress()
            _localIp.value = myIp
            val (liveIp, livePort) = repository.findBestLiveEndpoint(peer.deviceId, peer.ipAddress, peer.port)
            activePeerIp = liveIp
            activePeerPort = livePort
            val requestMsg = SignalingMessage(
                type = if (isBabyFeed) SignalingType.BABY_STREAM_REQUEST else SignalingType.CALL_REQUEST,
                senderId = id.uuid,
                senderName = id.nickname,
                senderIp = myIp,
                senderPort = repository.signalingEngine.activePort.value,
                senderRole = id.role.name,
                callId = callId,
                isVideo = isVideo,
                isBabyMonitorFeed = isBabyFeed
            )
            var sent = repository.signalingEngine.sendMessage(liveIp, livePort, requestMsg)
            if (!sent) {
                repository.udpDiscovery.triggerBurst()
                delay(280L)
                val (retryIp, retryPort) = repository.findBestLiveEndpoint(peer.deviceId, liveIp, livePort)
                activePeerIp = retryIp
                activePeerPort = retryPort
                sent = repository.signalingEngine.sendMessage(retryIp, retryPort, requestMsg)
            }
            if (!sent) {
                recordCallLog(
                    title = peer.nickname,
                    peerIds = listOf(peer.deviceId),
                    isGroup = false,
                    isVideo = isVideo,
                    direction = "OUTGOING",
                    durationSec = 0L
                )
                val reason = if (repository.signalingEngine.lastSendFailureReason == "AUTH_OR_CLOCK") {
                    "Auth/PIN or clock mismatch ($activePeerIp:$activePeerPort)"
                } else {
                    "Device unreachable at $activePeerIp:$activePeerPort"
                }
                _callState.value = CallState.Ended(reason)
                delay(1800)
                if (_callState.value is CallState.Ended) _callState.value = CallState.Idle
            }
        }
    }

    fun startGroupCall(
        invitedPeers: List<PeerDevice>,
        isVideo: Boolean,
        groupId: String? = null,
        groupName: String? = null
    ) {
        if (_callState.value !is CallState.Idle && _callState.value !is CallState.Ended) return
        val id = identity.value
        val callId = "grpcall-${UUID.randomUUID()}"
        val resolvedTitle = groupName?.takeIf { it.isNotBlank() }
            ?: if (invitedPeers.size == 1) {
                "${invitedPeers.first().nickname} + Group"
            } else {
                invitedPeers.take(3).joinToString(", ") { it.nickname }.ifBlank { "Family Group Call" }
            }

        val uniquePeers = invitedPeers.filter { it.deviceId != id.uuid }.distinctBy { it.deviceId }
        val participants = uniquePeers.map {
            GroupParticipantUi(
                peerId = it.deviceId,
                name = it.nickname,
                ipAddress = it.ipAddress,
                port = it.port,
                isConnected = false,
                isMicMuted = false,
                isCameraEnabled = isVideo
            )
        }

        activeCallId = callId
        activeCallDirection = "OUTGOING"
        _callReactions.value = emptyList()
        _inCallChatMessages.value = emptyList()

        groupWebRtcManager.startGroupSession(
            callbacks = createGroupWebRtcCallbacks(callId),
            isVideo = isVideo,
            startMicMuted = false,
            bandwidthMode = id.bandwidthMode,
            preferSpeaker = true
        )

        val anchorPeer = uniquePeers.firstOrNull() ?: PeerDevice(
            deviceId = groupId ?: callId,
            nickname = resolvedTitle,
            ipAddress = localIp.value,
            port = repository.signalingEngine.activePort.value,
            isOnline = true
        )
        _callState.value = CallState.Active(
            callId = callId,
            peer = anchorPeer,
            isVideo = isVideo,
            isBabyFeed = false,
            startedAt = System.currentTimeMillis(),
            isMicMuted = false,
            isCameraEnabled = isVideo,
            isSpeakerOn = true,
            isUsingFrontCamera = true,
            bandwidthMode = id.bandwidthMode,
            isGroup = true,
            groupId = groupId,
            groupName = resolvedTitle,
            participants = participants
        )

        scope.launch {
            val ensuredId = repository.preferences.ensureDeviceIdentity()
            val myIp = NetworkUtils.getLocalLanIpAddress()
            _localIp.value = myIp
            val endpoints = buildRosterEndpoints(ensuredId, myIp, participants)
            val inviteMsg = SignalingMessage(
                type = SignalingType.GROUP_CALL_INVITE,
                senderId = ensuredId.uuid,
                senderName = ensuredId.nickname,
                senderIp = myIp,
                senderPort = repository.signalingEngine.activePort.value,
                callId = callId,
                isVideo = isVideo,
                groupId = groupId,
                groupName = resolvedTitle,
                memberEndpoints = endpoints
            )
            uniquePeers.filter { it.isOnline }.forEach { peer ->
                repository.signalingEngine.sendMessage(peer.ipAddress, peer.port, inviteMsg)
            }
            startGroupRoomAnnouncer(callId)
        }
    }

    fun joinLanGroupCall(room: ActiveLanCallRoom) {
        if (_callState.value !is CallState.Idle && _callState.value !is CallState.Ended) return
        val id = identity.value
        val hostEndpoint = GroupParticipantUi(
            peerId = room.hostId,
            name = room.hostName,
            ipAddress = room.hostIp,
            port = room.hostPort,
            isConnected = false,
            isCameraEnabled = room.isVideo
        )
        activeCallId = room.callId
        activeCallDirection = "INCOMING"
        _callReactions.value = emptyList()
        _inCallChatMessages.value = emptyList()

        groupWebRtcManager.startGroupSession(
            callbacks = createGroupWebRtcCallbacks(room.callId),
            isVideo = room.isVideo,
            startMicMuted = false,
            bandwidthMode = id.bandwidthMode,
            preferSpeaker = true
        )

        _callState.value = CallState.Active(
            callId = room.callId,
            peer = PeerDevice(room.hostId, room.title, room.hostIp, room.hostPort, isOnline = true),
            isVideo = room.isVideo,
            isBabyFeed = false,
            startedAt = System.currentTimeMillis(),
            isMicMuted = false,
            isCameraEnabled = room.isVideo,
            isSpeakerOn = true,
            isUsingFrontCamera = true,
            bandwidthMode = id.bandwidthMode,
            isGroup = true,
            groupId = room.groupId,
            groupName = room.title,
            participants = listOf(hostEndpoint)
        )

        scope.launch {
            val ensuredId = repository.preferences.ensureDeviceIdentity()
            val myIp = NetworkUtils.getLocalLanIpAddress()
            repository.signalingEngine.sendMessage(
                room.hostIp,
                room.hostPort,
                SignalingMessage(
                    type = SignalingType.GROUP_CALL_JOIN,
                    senderId = ensuredId.uuid,
                    senderName = ensuredId.nickname,
                    senderIp = myIp,
                    senderPort = repository.signalingEngine.activePort.value,
                    callId = room.callId,
                    isVideo = room.isVideo,
                    groupId = room.groupId,
                    groupName = room.title
                )
            )
            startGroupRoomAnnouncer(room.callId)
        }
    }

    fun invitePeerToActiveCall(newPeer: PeerDevice) {
        val active = _callState.value as? CallState.Active ?: return
        val id = identity.value
        if (newPeer.deviceId == id.uuid) return

        if (active.isGroup) {
            if (active.participants.any { it.peerId == newPeer.deviceId }) return
            val added = GroupParticipantUi(
                peerId = newPeer.deviceId,
                name = newPeer.nickname,
                ipAddress = newPeer.ipAddress,
                port = newPeer.port,
                isConnected = false,
                isCameraEnabled = active.isVideo
            )
            val updatedList = active.participants + added
            _callState.value = active.copy(participants = updatedList)
            scope.launch {
                val myIp = NetworkUtils.getLocalLanIpAddress()
                val endpoints = buildRosterEndpoints(id, myIp, updatedList)
                repository.signalingEngine.sendMessage(
                    newPeer.ipAddress,
                    newPeer.port,
                    SignalingMessage(
                        type = SignalingType.GROUP_CALL_INVITE,
                        senderId = id.uuid,
                        senderName = id.nickname,
                        senderIp = myIp,
                        senderPort = repository.signalingEngine.activePort.value,
                        callId = active.callId,
                        isVideo = active.isVideo,
                        groupId = active.groupId,
                        groupName = active.groupName ?: active.peer.nickname,
                        memberEndpoints = endpoints
                    )
                )
            }
            return
        }

        // Upgrade active 1:1 call seamlessly to a multi-peer Group Call!
        val currentPeer = active.peer
        val existingParticipant = GroupParticipantUi(
            peerId = currentPeer.deviceId,
            name = currentPeer.nickname,
            ipAddress = currentPeer.ipAddress,
            port = currentPeer.port,
            isConnected = false,
            isCameraEnabled = active.isVideo
        )
        val addedParticipant = GroupParticipantUi(
            peerId = newPeer.deviceId,
            name = newPeer.nickname,
            ipAddress = newPeer.ipAddress,
            port = newPeer.port,
            isConnected = false,
            isCameraEnabled = active.isVideo
        )
        val newGroupCallId = "grpcall-${UUID.randomUUID()}"
        val title = "${currentPeer.nickname}, ${newPeer.nickname}"

        webRtcManager.stopSession()
        if (active.isScreenSharing) {
            IntercomForegroundService.setScreenSharingForeground(context, false)
        }

        activeCallId = newGroupCallId
        groupWebRtcManager.startGroupSession(
            callbacks = createGroupWebRtcCallbacks(newGroupCallId),
            isVideo = active.isVideo,
            startMicMuted = active.isMicMuted,
            bandwidthMode = active.bandwidthMode,
            preferSpeaker = active.isSpeakerOn
        )
        val list = listOf(existingParticipant, addedParticipant)
        _callState.value = active.copy(
            callId = newGroupCallId,
            isScreenSharing = false,
            isGroup = true,
            groupName = title,
            participants = list
        )

        scope.launch {
            val myIp = NetworkUtils.getLocalLanIpAddress()
            val endpoints = buildRosterEndpoints(id, myIp, list)
            repository.signalingEngine.sendMessage(
                currentPeer.ipAddress,
                currentPeer.port,
                SignalingMessage(
                    type = SignalingType.CALL_UPGRADE_TO_GROUP,
                    senderId = id.uuid,
                    senderName = id.nickname,
                    senderIp = myIp,
                    senderPort = repository.signalingEngine.activePort.value,
                    callId = newGroupCallId,
                    isVideo = active.isVideo,
                    groupName = title,
                    memberEndpoints = endpoints
                )
            )
            repository.signalingEngine.sendMessage(
                newPeer.ipAddress,
                newPeer.port,
                SignalingMessage(
                    type = SignalingType.GROUP_CALL_INVITE,
                    senderId = id.uuid,
                    senderName = id.nickname,
                    senderIp = myIp,
                    senderPort = repository.signalingEngine.activePort.value,
                    callId = newGroupCallId,
                    isVideo = active.isVideo,
                    groupName = title,
                    memberEndpoints = endpoints
                )
            )
            syncGroupMeshWithRoster(newGroupCallId, list)
            startGroupRoomAnnouncer(newGroupCallId)
        }
    }

    fun acceptIncomingCall() {
        val incoming = _callState.value as? CallState.IncomingRinging ?: return
        stopRingtone()
        IntercomForegroundService.dismissIncomingNotifications(context)

        if (incoming.isGroup || incomingIsGroupInvite) {
            val id = identity.value
            val hostParticipant = GroupParticipantUi(
                peerId = incoming.peerId,
                name = incoming.peerName,
                ipAddress = incoming.peerIp,
                port = incoming.peerPort,
                isConnected = false,
                isCameraEnabled = incoming.isVideo
            )
            val initialParticipants = (incomingGroupEndpoints + hostParticipant)
                .filter { it.peerId != id.uuid }
                .distinctBy { it.peerId }

            activeCallId = incoming.callId
            activeCallDirection = "INCOMING"
            incomingIsGroupInvite = false

            groupWebRtcManager.startGroupSession(
                callbacks = createGroupWebRtcCallbacks(incoming.callId),
                isVideo = incoming.isVideo,
                startMicMuted = false,
                bandwidthMode = id.bandwidthMode,
                preferSpeaker = true
            )

            _callState.value = CallState.Active(
                callId = incoming.callId,
                peer = PeerDevice(
                    deviceId = incoming.peerId,
                    nickname = incoming.groupName ?: incoming.peerName,
                    ipAddress = incoming.peerIp,
                    port = incoming.peerPort,
                    isOnline = true
                ),
                isVideo = incoming.isVideo,
                isBabyFeed = false,
                startedAt = System.currentTimeMillis(),
                isMicMuted = false,
                isCameraEnabled = incoming.isVideo,
                isSpeakerOn = true,
                isUsingFrontCamera = true,
                bandwidthMode = id.bandwidthMode,
                isGroup = true,
                groupId = incoming.groupId,
                groupName = incoming.groupName ?: incoming.peerName,
                participants = initialParticipants
            )

            scope.launch {
                val myIp = NetworkUtils.getLocalLanIpAddress()
                repository.signalingEngine.sendMessage(
                    incomingGroupHostIp.ifBlank { incoming.peerIp },
                    incomingGroupHostPort,
                    SignalingMessage(
                        type = SignalingType.GROUP_CALL_JOIN,
                        senderId = id.uuid,
                        senderName = id.nickname,
                        senderIp = myIp,
                        senderPort = repository.signalingEngine.activePort.value,
                        callId = incoming.callId,
                        isVideo = incoming.isVideo,
                        groupId = incoming.groupId,
                        groupName = incoming.groupName
                    )
                )
                syncGroupMeshWithRoster(incoming.callId, initialParticipants)
                startGroupRoomAnnouncer(incoming.callId)
            }
            return
        }

        val peer = PeerDevice(
            deviceId = incoming.peerId,
            nickname = incoming.peerName,
            ipAddress = incoming.peerIp,
            port = incoming.peerPort,
            isOnline = true
        )
        val isWeb = incomingIsWebGuest || incoming.peerId == "web-guest"
        incomingIsWebGuest = false
        isWebGuestSession = isWeb
        isWebBabySession = false
        activeCallId = incoming.callId
        activePeerIp = incoming.peerIp
        activePeerPort = incoming.peerPort
        activeCallDirection = "INCOMING"

        _callState.value = CallState.Connecting(incoming.callId, peer, incoming.isVideo, isBabyFeed = false)

        val currentIdentity = identity.value
        val startMicMuted = currentIdentity.tvModeEnabled
        webRtcManager.startSession(
            callbacks = createWebRtcCallbacks(incoming.callId, incoming.peerIp, incoming.peerPort, isWebGuest = isWeb),
            isVideo = incoming.isVideo && !currentIdentity.tvModeEnabled,
            startMicMuted = startMicMuted,
            bandwidthMode = currentIdentity.bandwidthMode,
            preferSpeaker = true
        )

        if (isWeb) {
            tvCastServer.sendToWebGuest(WebPortalPacket(type = "WEB_ACCEPTED"))
        } else {
            scope.launch {
                val myIp = NetworkUtils.getLocalLanIpAddress()
                repository.signalingEngine.sendMessage(
                    incoming.peerIp,
                    incoming.peerPort,
                    SignalingMessage(
                        type = SignalingType.CALL_ACCEPT,
                        senderId = currentIdentity.uuid,
                        senderName = currentIdentity.nickname,
                        senderIp = myIp,
                        senderPort = repository.signalingEngine.activePort.value,
                        senderRole = currentIdentity.role.name,
                        callId = incoming.callId,
                        isVideo = incoming.isVideo
                    )
                )
            }
        }
    }

    fun rejectIncomingCall() {
        val incoming = _callState.value as? CallState.IncomingRinging ?: return
        stopRingtone()
        IntercomForegroundService.dismissIncomingNotifications(context)
        val isWeb = incomingIsWebGuest || incoming.peerId == "web-guest"
        val isGroup = incoming.isGroup || incomingIsGroupInvite
        incomingIsWebGuest = false
        incomingIsGroupInvite = false
        recordCallLog(
            title = incoming.groupName ?: incoming.peerName,
            peerIds = listOf(incoming.peerId),
            isGroup = isGroup,
            isVideo = incoming.isVideo,
            direction = "MISSED",
            durationSec = 0L
        )
        if (isWeb) {
            tvCastServer.sendToWebGuest(WebPortalPacket(type = "WEB_REJECTED"))
        } else if (!isGroup) {
            scope.launch {
                val id = identity.value
                repository.signalingEngine.sendMessage(
                    incoming.peerIp,
                    incoming.peerPort,
                    SignalingMessage(
                        type = SignalingType.CALL_REJECT,
                        senderId = id.uuid,
                        senderName = id.nickname,
                        senderIp = NetworkUtils.getLocalLanIpAddress(),
                        senderPort = repository.signalingEngine.activePort.value,
                        callId = incoming.callId
                    )
                )
            }
        }
        _callState.value = CallState.Idle
    }

    fun endCall() {
        stopRingtone()
        disconnectGraceJob?.cancel()
        disconnectGraceJob = null
        groupAnnounceJob?.cancel()
        groupAnnounceJob = null

        val currentState = _callState.value
        val activeState = currentState as? CallState.Active
        val peerIp = activePeerIp
        val peerPort = activePeerPort
        val callId = activeCallId
        val wasWebSession = isWebGuestSession || isWebBabySession || incomingIsWebGuest

        if (activeState != null) {
            val dur = ((System.currentTimeMillis() - activeState.startedAt) / 1000L).coerceAtLeast(1L)
            recordCallLog(
                title = activeState.groupName ?: activeState.peer.nickname,
                peerIds = if (activeState.isGroup) activeState.participants.map { it.peerId } else listOf(activeState.peer.deviceId),
                isGroup = activeState.isGroup,
                isVideo = activeState.isVideo,
                direction = activeCallDirection,
                durationSec = dur
            )
            if (activeState.isScreenSharing) {
                IntercomForegroundService.setScreenSharingForeground(context, false)
            }
        }

        isWebGuestSession = false
        isWebBabySession = false
        incomingIsWebGuest = false
        incomingIsGroupInvite = false

        stopTvCast()
        webRtcManager.stopSession()
        groupWebRtcManager.stopAll()
        _callState.value = CallState.Idle
        _parentTalkingToStation.value = false
        _callReactions.value = emptyList()
        _inCallChatMessages.value = emptyList()

        if (activeState?.isGroup == true) {
            val participants = activeState.participants
            val cid = activeState.callId
            scope.launch {
                val id = identity.value
                val leaveMsg = SignalingMessage(
                    type = SignalingType.GROUP_CALL_LEAVE,
                    senderId = id.uuid,
                    senderName = id.nickname,
                    senderIp = NetworkUtils.getLocalLanIpAddress(),
                    senderPort = repository.signalingEngine.activePort.value,
                    callId = cid
                )
                participants.forEach { p ->
                    repository.signalingEngine.sendMessage(p.ipAddress, p.port, leaveMsg)
                }
            }
        } else if (wasWebSession) {
            tvCastServer.sendToWebGuest(WebPortalPacket(type = "WEB_HANGUP"))
        } else if (peerIp.isNotBlank() && callId.isNotBlank()) {
            scope.launch {
                val id = identity.value
                repository.signalingEngine.sendMessage(
                    peerIp,
                    peerPort,
                    SignalingMessage(
                        type = SignalingType.HANGUP,
                        senderId = id.uuid,
                        senderName = id.nickname,
                        senderIp = NetworkUtils.getLocalLanIpAddress(),
                        senderPort = repository.signalingEngine.activePort.value,
                        callId = callId
                    )
                )
            }
        }
        activePeerIp = ""
        activeCallId = ""

        if (_isBabyStationArmed.value) {
            startBabyStationAudioCryMonitor()
        }
    }

    // --- Call Controls ---
    fun toggleMicMute() {
        val active = _callState.value as? CallState.Active ?: return
        val nextMuted = !active.isMicMuted
        if (active.isGroup) {
            groupWebRtcManager.setMicMuted(nextMuted)
        } else {
            webRtcManager.setMicMuted(nextMuted)
        }
        val updated = active.copy(isMicMuted = nextMuted, isTalkLocked = !nextMuted && active.isBabyFeed)
        _callState.value = updated
        broadcastLocalCallParticipantState(updated)
    }

    fun setPushToTalkHolding(holding: Boolean) {
        val active = _callState.value as? CallState.Active ?: return
        if (!active.isBabyFeed) return
        val effectiveMuted = !(holding || active.isTalkLocked)
        webRtcManager.setMicMuted(effectiveMuted)
        _callState.value = active.copy(isPttHolding = holding, isMicMuted = effectiveMuted)
        sendPttStateToStation(holding || active.isTalkLocked)
    }

    fun toggleTalkLock() {
        val active = _callState.value as? CallState.Active ?: return
        if (!active.isBabyFeed) return
        val nextLocked = !active.isTalkLocked
        val effectiveMuted = !(nextLocked || active.isPttHolding)
        webRtcManager.setMicMuted(effectiveMuted)
        _callState.value = active.copy(isTalkLocked = nextLocked, isMicMuted = effectiveMuted)
        sendPttStateToStation(nextLocked || active.isPttHolding)
    }

    private fun sendPttStateToStation(talking: Boolean) {
        if (!NetworkUtils.isValidIpv4(activePeerIp)) return
        scope.launch {
            val id = identity.value
            repository.signalingEngine.sendMessage(
                activePeerIp,
                activePeerPort,
                SignalingMessage(
                    type = SignalingType.PUSH_TO_TALK_STATE,
                    senderId = id.uuid,
                    senderName = id.nickname,
                    senderIp = NetworkUtils.getLocalLanIpAddress(),
                    senderPort = repository.signalingEngine.activePort.value,
                    callId = activeCallId,
                    pttActive = talking
                )
            )
        }
    }

    fun toggleCamera() {
        val active = _callState.value as? CallState.Active ?: return
        val next = !active.isCameraEnabled
        if (active.isGroup) {
            groupWebRtcManager.setCameraEnabled(next)
        } else {
            webRtcManager.setCameraEnabled(next)
        }
        val updated = active.copy(isCameraEnabled = next)
        _callState.value = updated
        broadcastLocalCallParticipantState(updated)
    }

    fun switchCamera() {
        val active = _callState.value as? CallState.Active ?: return
        if (active.isGroup) {
            groupWebRtcManager.switchCamera { isFront ->
                _callState.update { (it as? CallState.Active)?.copy(isUsingFrontCamera = isFront) ?: it }
            }
        } else {
            webRtcManager.switchCamera { isFront ->
                _callState.update {
                    (it as? CallState.Active)?.copy(isUsingFrontCamera = isFront) ?: it
                }
            }
        }
    }

    fun toggleSpeakerphone() {
        val active = _callState.value as? CallState.Active ?: return
        val next = !active.isSpeakerOn
        if (active.isGroup) {
            groupWebRtcManager.setSpeakerphoneOn(next)
        } else {
            webRtcManager.setSpeakerphoneOn(next)
        }
        _callState.value = active.copy(isSpeakerOn = next)
    }

    fun startScreenShare(permissionData: Intent) {
        val active = _callState.value as? CallState.Active ?: return
        if (!isStartingScreenShare.compareAndSet(false, true)) return
        scope.launch {
            try {
                val fgsReady = IntercomForegroundService.awaitScreenShareForegroundReady(context)
                if (!fgsReady) {
                    Log.w(TAG, "MEDIA_PROJECTION foreground service unavailable; aborting screen share cleanly")
                    IntercomForegroundService.setScreenSharingForeground(context, false)
                    showShortToast("Screen sharing permission/service could not start")
                    return@launch
                }
                // Give ActivityManagerService a brief moment to commit the MEDIA_PROJECTION FGS type
                delay(60L)
                val currentActive = _callState.value as? CallState.Active
                if (currentActive == null || currentActive.callId != active.callId) {
                    IntercomForegroundService.setScreenSharingForeground(context, false)
                    return@launch
                }
                val started = if (currentActive.isGroup) {
                    groupWebRtcManager.startScreenShare(permissionData) {
                        scope.launch { stopScreenShare() }
                    }
                } else {
                    webRtcManager.startScreenShare(permissionData) {
                        scope.launch { stopScreenShare() }
                    }
                }
                if (started) {
                    if (currentActive.isGroup) {
                        groupWebRtcManager.setSpeakerphoneOn(currentActive.isSpeakerOn)
                        groupWebRtcManager.setMicMuted(currentActive.isMicMuted)
                    } else {
                        webRtcManager.setSpeakerphoneOn(currentActive.isSpeakerOn)
                        webRtcManager.setMicMuted(currentActive.isMicMuted)
                    }
                    val updated = (_callState.value as? CallState.Active)?.copy(isScreenSharing = true) ?: return@launch
                    _callState.value = updated
                    broadcastLocalCallParticipantState(updated)
                } else {
                    val errDetail = if (currentActive.isGroup) {
                        groupWebRtcManager.lastScreenShareError
                    } else {
                        webRtcManager.lastScreenShareError
                    }
                    Log.e(TAG, "Screen share start failed: $errDetail")
                    IntercomForegroundService.setScreenSharingForeground(context, false)
                    val reasonSuffix = errDetail?.take(72)?.let { ": $it" } ?: ""
                    showShortToast("Screen capture could not start$reasonSuffix")
                }
            } finally {
                isStartingScreenShare.set(false)
            }
        }
    }

    private fun showShortToast(message: String) {
        runCatching {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    fun stopScreenShare() {
        isStartingScreenShare.set(false)
        val active = _callState.value as? CallState.Active
        val restoreCam = active?.let { it.isVideo && it.isCameraEnabled } ?: false
        if (active?.isGroup == true) {
            groupWebRtcManager.stopScreenShare(restoreCamera = restoreCam)
        } else {
            webRtcManager.stopScreenShare(restoreCamera = restoreCam)
        }
        IntercomForegroundService.setScreenSharingForeground(context, false)
        if (active != null && active.isScreenSharing) {
            val updated = active.copy(isScreenSharing = false)
            _callState.value = updated
            broadcastLocalCallParticipantState(updated)
        }
    }

    fun toggleRaiseHand() {
        val active = _callState.value as? CallState.Active ?: return
        val nextRaised = !active.isHandRaised
        val updated = active.copy(isHandRaised = nextRaised)
        _callState.value = updated
        if (nextRaised) {
            appendCallReaction(identity.value.nickname, "✋")
        }
        broadcastLocalCallParticipantState(updated)
    }

    fun sendCallReaction(emoji: String) {
        val active = _callState.value as? CallState.Active ?: return
        val id = identity.value
        appendCallReaction(id.nickname, emoji)
        scope.launch {
            val msg = SignalingMessage(
                type = SignalingType.CALL_REACTION,
                senderId = id.uuid,
                senderName = id.nickname,
                senderIp = NetworkUtils.getLocalLanIpAddress(),
                senderPort = repository.signalingEngine.activePort.value,
                callId = active.callId,
                reactionEmoji = emoji
            )
            sendToActiveCallPeers(active, msg)
        }
    }

    fun sendInCallChat(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val active = _callState.value as? CallState.Active ?: return
        val id = identity.value
        _inCallChatMessages.update {
            (it + InCallChatBubble(UUID.randomUUID().toString(), id.nickname, clean, isMine = true)).takeLast(40)
        }
        scope.launch {
            val msg = SignalingMessage(
                type = SignalingType.CALL_IN_CALL_CHAT,
                senderId = id.uuid,
                senderName = id.nickname,
                senderIp = NetworkUtils.getLocalLanIpAddress(),
                senderPort = repository.signalingEngine.activePort.value,
                callId = active.callId,
                chatText = clean
            )
            sendToActiveCallPeers(active, msg)
        }
    }

    fun setBandwidthMode(mode: BandwidthMode) {
        scope.launch { repository.preferences.setBandwidthMode(mode) }
        val active = _callState.value as? CallState.Active
        if (active?.isGroup == true) {
            groupWebRtcManager.applyBandwidthMode(mode)
        } else {
            webRtcManager.applyBandwidthParameters(mode)
        }
        _callState.update {
            (it as? CallState.Active)?.copy(bandwidthMode = mode) ?: it
        }
    }

    fun setVideoFilterMode(mode: VideoFilterMode) {
        webRtcManager.setVideoFilterMode(mode)
        groupWebRtcManager.setVideoFilterMode(mode)
    }

    fun captureRemoteSnapshot(onResult: (Boolean, String?) -> Unit) {
        webRtcManager.captureRemoteSnapshot(onResult)
    }

    fun setLullabyMode(mode: LullabyMode) {
        soothingAudio.setMode(mode)
    }

    fun sendStationCommand(commandType: String, commandValue: String) {
        if (!NetworkUtils.isValidIpv4(activePeerIp)) return
        scope.launch {
            val id = identity.value
            repository.signalingEngine.sendMessage(
                activePeerIp,
                activePeerPort,
                SignalingMessage(
                    type = SignalingType.STATION_COMMAND,
                    senderId = id.uuid,
                    senderName = id.nickname,
                    senderIp = NetworkUtils.getLocalLanIpAddress(),
                    senderPort = repository.signalingEngine.activePort.value,
                    callId = activeCallId,
                    commandType = commandType,
                    commandValue = commandValue
                )
            )
        }
    }

    // --- Smart TV Video Mirroring ---
    fun startTvCast() {
        val active = _callState.value as? CallState.Active ?: return
        val myIp = NetworkUtils.getLocalLanIpAddress()
        _localIp.value = myIp
        tvCastServer.start(
            callerName = active.peer.nickname,
            port = TvCastServer.TV_PORT,
            lanIp = myIp,
            excludedPorts = setOf(repository.signalingEngine.activePort.value)
        )
        _isTvCasting.value = true
    }

    fun stopTvCast() {
        webRtcManager.stopTvVideoRelay()
        _isTvCasting.value = false
    }

    fun setStationAlertSubscription(station: PeerDevice, enabled: Boolean) {
        scope.launch {
            repository.preferences.setStationSubscribed(station.deviceId, enabled)
            val id = repository.preferences.ensureDeviceIdentity()
            val myIp = withContext(Dispatchers.IO) { NetworkUtils.getLocalLanIpAddress() }
            repository.signalingEngine.sendMessage(
                station.ipAddress,
                station.port,
                SignalingMessage(
                    type = if (enabled) SignalingType.WATCH_SUBSCRIBE else SignalingType.WATCH_UNSUBSCRIBE,
                    senderId = id.uuid,
                    senderName = id.nickname,
                    senderIp = myIp,
                    senderPort = repository.signalingEngine.activePort.value,
                    senderRole = id.role.name
                )
            )
        }
    }

    private fun syncSubscriptionsOnDiscovery() {
        scope.launch {
            repository.peers.collect { peerList ->
                val wanted = subscribedStationIds.value
                if (wanted.isEmpty()) return@collect
                val id = identity.value
                if (id.uuid.isBlank()) return@collect
                val myIp = withContext(Dispatchers.IO) { NetworkUtils.getLocalLanIpAddress() }
                peerList.filter { it.isOnline && wanted.contains(it.deviceId) }.forEach { station ->
                    repository.signalingEngine.sendMessage(
                        station.ipAddress,
                        station.port,
                        SignalingMessage(
                            type = SignalingType.WATCH_SUBSCRIBE,
                            senderId = id.uuid,
                            senderName = id.nickname,
                            senderIp = myIp,
                            senderPort = repository.signalingEngine.activePort.value,
                            senderRole = id.role.name
                        )
                    )
                }
            }
        }
    }

    // --- Baby Station Mode ---
    fun armBabyStation() {
        _isBabyStationArmed.value = true
        scope.launch {
            repository.preferences.updateRole(DeviceRole.BABY_STATION)
            val id = repository.preferences.identityFlow.first()
            val sigPort = repository.signalingEngine.activePort.value
            repository.nsdDiscovery.updateRegistration(
                id.uuid,
                id.nickname,
                DeviceRole.BABY_STATION,
                sigPort
            )
            repository.udpDiscovery.updateIdentity(
                id.uuid,
                id.nickname,
                DeviceRole.BABY_STATION,
                sigPort
            )
        }
        startBabyStationAudioCryMonitor()
        IntercomForegroundService.startOrUpdate(context, isStationArmed = true)
    }

    fun disarmBabyStation() {
        _isBabyStationArmed.value = false
        _isBlackoutMode.value = false
        _subscribedWatchers.value = emptySet()
        cryDetector.stop()
        soothingAudio.stop()
        motionAnalyzer.reset()
        scope.launch {
            val targetRole = if (identity.value.tvModeEnabled) DeviceRole.TV_RECEIVER else DeviceRole.INTERCOM
            repository.preferences.updateRole(targetRole)
            val id = repository.preferences.identityFlow.first()
            val sigPort = repository.signalingEngine.activePort.value
            repository.nsdDiscovery.updateRegistration(
                id.uuid,
                id.nickname,
                targetRole,
                sigPort
            )
            repository.udpDiscovery.updateIdentity(
                id.uuid,
                id.nickname,
                targetRole,
                sigPort
            )
        }
        IntercomForegroundService.startOrUpdate(context, isStationArmed = false)
    }

    fun setBlackoutMode(enabled: Boolean) {
        _isBlackoutMode.value = enabled
    }

    fun setBabyUseFrontCamera(useFront: Boolean) {
        scope.launch {
            repository.preferences.updateBabyConfig { it.copy(useFrontCamera = useFront) }
            val hasActiveBabySession = isWebBabySession ||
                (_callState.value as? CallState.Active)?.isBabyFeed == true ||
                (_callState.value as? CallState.Connecting)?.isBabyFeed == true ||
                (_isBabyStationArmed.value && (_callState.value is CallState.Active || _callState.value is CallState.Connecting))
            if (hasActiveBabySession) {
                webRtcManager.setCameraFacing(useFront) { actualFront ->
                    _callState.update {
                        (it as? CallState.Active)?.copy(isUsingFrontCamera = actualFront) ?: it
                    }
                }
            }
            broadcastBabyTelemetryImmediate(useFront)
        }
    }

    fun toggleBabyStationCamera() {
        setBabyUseFrontCamera(!babyConfig.value.useFrontCamera)
    }

    private fun broadcastBabyTelemetryImmediate(useFront: Boolean = babyConfig.value.useFrontCamera) {
        val audio = cryDetector.telemetry.value
        tvCastServer.broadcastToBabyViewers(
            BabyPortalBroadcast(
                type = "TELEMETRY",
                motion = motionAnalyzer.motionLevel.value,
                db = audio.decibelsDb,
                label = audio.topLabel,
                armed = _isBabyStationArmed.value,
                cameraFacing = if (useFront) "FRONT" else "BACK"
            )
        )
    }

    private fun startBabyStationAudioCryMonitor() {
        // Do not open AudioRecord if an active WebRTC session currently owns the mic
        if (_callState.value is CallState.Active || _callState.value is CallState.Connecting) return
        cryDetector.start(
            onCryDetected = { label, confidence ->
                onStationAlertTriggered(
                    type = AlertType.BABY_CRY,
                    confidence = confidence,
                    message = "Cry detected ($label, ${(confidence * 100).toInt()}%)"
                )
            },
            onSoundPeakDetected = { db ->
                if (soothingAudio.mode.value == LullabyMode.OFF) {
                    onStationAlertTriggered(
                        type = AlertType.SOUND_PEAK,
                        confidence = ((db + 60f) / 60f).coerceIn(0f, 1f),
                        message = "Loud nursery sound (${db.toInt()} dBFS)"
                    )
                }
            },
            onCoughDetected = { label, confidence ->
                onStationAlertTriggered(
                    type = AlertType.COUGH_DETECTED,
                    confidence = confidence,
                    message = "Cough/sneeze detected ($label, ${(confidence * 100).toInt()}%)"
                )
            }
        )
    }

    private fun onStationAlertTriggered(type: AlertType, confidence: Float, message: String) {
        if (!_isBabyStationArmed.value) return
        if (type == AlertType.BABY_CRY && babyConfig.value.autoLullabyOnCry && soothingAudio.mode.value == LullabyMode.OFF) {
            soothingAudio.setMode(LullabyMode.PINK_NOISE)
        }
        scope.launch {
            val id = identity.value
            val myIp = NetworkUtils.getLocalLanIpAddress()
            repository.logAlert(
                AlertEventEntity(
                    stationId = id.uuid,
                    stationName = id.nickname,
                    alertType = type.name,
                    confidence = confidence,
                    message = message
                )
            )
            val alarmMsg = SignalingMessage(
                type = SignalingType.ALARM_EVENT,
                senderId = id.uuid,
                senderName = id.nickname,
                senderIp = myIp,
                senderPort = repository.signalingEngine.activePort.value,
                senderRole = DeviceRole.BABY_STATION.name,
                alertType = type.name,
                confidence = confidence,
                alertMessage = message
            )
            // Send ONLY to parent devices that opted in via WATCH_SUBSCRIBE
            val watchers = _subscribedWatchers.value
            val targets = repository.peers.value.filter { watchers.contains(it.deviceId) }
            targets.forEach { peer ->
                repository.signalingEngine.sendMessage(peer.ipAddress, peer.port, alarmMsg)
            }
            // Broadcast alert to connected web Baby Monitor viewers
            tvCastServer.broadcastToBabyViewers(
                BabyPortalBroadcast(
                    type = "BABY_ALERT",
                    motion = motionAnalyzer.motionLevel.value,
                    db = cryDetector.telemetry.value.decibelsDb,
                    label = cryDetector.telemetry.value.topLabel,
                    armed = true,
                    cameraFacing = if (babyConfig.value.useFrontCamera) "FRONT" else "BACK",
                    alertType = type.name,
                    message = message
                )
            )
        }
    }

    private fun observeBabyConfig() {
        scope.launch {
            babyConfig.collect { cfg ->
                motionAnalyzer.sensitivity = cfg.motionSensitivity
                motionAnalyzer.cooldownMs = cfg.alertCooldownSec * 1000L
                motionAnalyzer.roiFocusCenter = cfg.cribRoiFocus
                cryDetector.soundThresholdDb = cfg.soundThresholdDb
                cryDetector.cryDetectionEnabled = cfg.cryDetectionEnabled
                cryDetector.cooldownMs = cfg.alertCooldownSec * 1000L
                val isBabyStream = _isBabyStationArmed.value || (_callState.value as? CallState.Active)?.isBabyFeed == true
                webRtcManager.setAutoNightVision(isBabyStream && cfg.lowLightBoost)
            }
        }
    }

    private fun observeTvServer() {
        scope.launch {
            tvCastServer.tvEvents.collect { pkt ->
                when (pkt.type) {
                    "TV_READY" -> webRtcManager.startTvVideoRelay()
                    "SDP_ANSWER" -> pkt.sdp?.let { webRtcManager.handleTvAnswer(it) }
                    "ICE_CANDIDATE" -> webRtcManager.handleTvIceCandidate(pkt)
                }
            }
        }
    }

    private fun observeBabyWebCommands() {
        scope.launch {
            tvCastServer.babyCommands.collect { cmd ->
                when (cmd.type) {
                    "SWITCH_CAMERA" -> toggleBabyStationCamera()
                    "SET_CAMERA" -> {
                        when (cmd.camera?.uppercase()) {
                            "FRONT" -> setBabyUseFrontCamera(true)
                            "BACK" -> setBabyUseFrontCamera(false)
                            else -> toggleBabyStationCamera()
                        }
                    }
                }
            }
        }
    }

    private fun observeBabyTelemetryBroadcast() {
        scope.launch {
            while (true) {
                if (!_isBabyStationArmed.value) {
                    _isBabyStationArmed.first { it }
                }
                val audio = cryDetector.telemetry.value
                tvCastServer.broadcastToBabyViewers(
                    BabyPortalBroadcast(
                        type = "TELEMETRY",
                        motion = motionAnalyzer.motionLevel.value,
                        db = audio.decibelsDb,
                        label = audio.topLabel,
                        armed = true,
                        cameraFacing = if (babyConfig.value.useFrontCamera) "FRONT" else "BACK"
                    )
                )
                delay(1200L)
            }
        }
    }

    private fun observeWebPortal() {
        scope.launch {
            tvCastServer.webEvents.collect { pkt ->
                when (pkt.type) {
                    "WEB_JOIN" -> {
                        if (pkt.mode == "baby") {
                            if (!_isBabyStationArmed.value ||
                                (_callState.value !is CallState.Idle && _callState.value !is CallState.Ended)
                            ) {
                                tvCastServer.sendToWebGuest(WebPortalPacket(type = "WEB_REJECTED"))
                                return@collect
                            }
                            val callId = UUID.randomUUID().toString()
                            activeCallId = callId
                            activePeerIp = "web-baby"
                            isWebGuestSession = true
                            isWebBabySession = true
                            incomingIsWebGuest = false
                            cryDetector.stop()

                            val httpPort = tvCastServer.activeHttpPort.value
                            val peer = PeerDevice(
                                deviceId = "web-baby",
                                nickname = pkt.guestName ?: "Web Parent",
                                ipAddress = localIp.value,
                                port = httpPort,
                                isOnline = true
                            )
                            _callState.value = CallState.Connecting(callId, peer, isVideo = true, isBabyFeed = false)

                            val currentId = identity.value
                            val cfg = babyConfig.value
                            webRtcManager.startSession(
                                callbacks = createWebRtcCallbacks(callId, "web-baby", httpPort, isWebGuest = true),
                                isVideo = true,
                                startMicMuted = false,
                                bandwidthMode = currentId.bandwidthMode,
                                preferSpeaker = true,
                                allowAutoNightVision = cfg.lowLightBoost,
                                preferFrontCamera = cfg.useFrontCamera
                            )
                            tvCastServer.sendToWebGuest(WebPortalPacket(type = "WEB_ACCEPTED"))
                            broadcastBabyTelemetryImmediate(cfg.useFrontCamera)
                        } else {
                            if (_callState.value !is CallState.Idle && _callState.value !is CallState.Ended) {
                                tvCastServer.sendToWebGuest(WebPortalPacket(type = "WEB_REJECTED"))
                                return@collect
                            }
                            val callId = UUID.randomUUID().toString()
                            activeCallId = callId
                            incomingIsWebGuest = true
                            _callState.value = CallState.IncomingRinging(
                                callId = callId,
                                peerId = "web-guest",
                                peerName = pkt.guestName ?: "Web Guest",
                                peerIp = "Browser LAN",
                                peerPort = tvCastServer.activeHttpPort.value,
                                isVideo = pkt.isVideo
                            )
                            if (identity.value.tvModeEnabled) {
                                acceptIncomingCall()
                            } else {
                                playIncomingRingtone()
                                IntercomForegroundService.showIncomingCallNotification(
                                    context = context,
                                    callId = callId,
                                    callerName = pkt.guestName ?: "Web Guest",
                                    callerIp = "Browser LAN",
                                    isVideo = pkt.isVideo
                                )
                            }
                        }
                    }

                    "WEB_DECLINE" -> {
                        if (_callState.value is CallState.IncomingRinging && incomingIsWebGuest) {
                            stopRingtone()
                            IntercomForegroundService.dismissIncomingNotifications(context)
                            incomingIsWebGuest = false
                            _callState.value = CallState.Ended("${pkt.guestName ?: "Web Guest"} declined")
                            delay(1500)
                            if (_callState.value is CallState.Ended) _callState.value = CallState.Idle
                        }
                    }

                    "SDP_OFFER" -> {
                        if (isWebGuestSession) {
                            pkt.sdp?.let { webRtcManager.handleRemoteOffer(it) }
                        }
                    }

                    "SDP_ANSWER" -> {
                        if (isWebGuestSession) {
                            pkt.sdp?.let { webRtcManager.handleRemoteAnswer(it) }
                        }
                    }

                    "ICE_CANDIDATE" -> {
                        if (isWebGuestSession) {
                            pkt.candidate?.let {
                                webRtcManager.addRemoteIceCandidate(pkt.sdpMid, pkt.sdpMLineIndex ?: 0, it)
                            }
                        }
                    }

                    "WEB_PTT" -> {
                        if (isWebGuestSession || isWebBabySession) {
                            _parentTalkingToStation.value = pkt.pttActive == true
                        }
                    }

                    "WEB_HANGUP" -> {
                        if (isWebGuestSession || isWebBabySession ||
                            (_callState.value is CallState.IncomingRinging && incomingIsWebGuest)
                        ) {
                            stopRingtone()
                            IntercomForegroundService.dismissIncomingNotifications(context)
                            isWebGuestSession = false
                            isWebBabySession = false
                            incomingIsWebGuest = false
                            stopTvCast()
                            webRtcManager.stopSession()
                            _parentTalkingToStation.value = false
                            _callState.value = CallState.Idle
                            if (_isBabyStationArmed.value) startBabyStationAudioCryMonitor()
                        }
                    }
                }
            }
        }
    }

    private fun observeSignaling() {
        scope.launch {
            repository.signalingEngine.incomingMessages.collect { packet ->
                try {
                    val msg = packet.message
                    val peerIp = NetworkUtils.extractCleanIpv4(msg.senderIp)
                        ?: NetworkUtils.extractCleanIpv4(packet.remoteHost)
                        ?: packet.remoteHost
                    val peerPort = msg.senderPort.takeIf { it > 0 } ?: SignalingEngine.SIGNALING_PORT

                val senderRole = runCatching { DeviceRole.valueOf(msg.senderRole) }
                    .getOrDefault(DeviceRole.INTERCOM)
                if (msg.senderId != identity.value.uuid) {
                    repository.recordLivePeerSeen(
                        deviceId = msg.senderId,
                        nickname = msg.senderName,
                        ipAddress = peerIp,
                        port = peerPort,
                        role = senderRole
                    )
                }
                msg.gossipPeers?.take(12)?.forEach { entry ->
                    val parts = entry.split("|")
                    if (parts.size >= 4) {
                        val gId = parts[0]
                        val gName = parts[1]
                        val gIp = parts[2]
                        val gPort = parts[3].toIntOrNull() ?: SignalingEngine.SIGNALING_PORT
                        val gRole = parts.getOrNull(4)?.let {
                            runCatching { DeviceRole.valueOf(it) }.getOrNull()
                        } ?: DeviceRole.INTERCOM
                        if (gId != identity.value.uuid) {
                            repository.recordLivePeerSeen(gId, gName, gIp, gPort, gRole)
                        }
                    }
                }

                when (msg.type) {
                    SignalingType.CALL_REQUEST -> handleIncomingCallRequest(msg, peerIp, peerPort)
                    SignalingType.BABY_STREAM_REQUEST -> handleIncomingBabyStreamRequest(msg, peerIp, peerPort)
                    SignalingType.CALL_ACCEPT -> handleCallAccepted(msg, peerIp, peerPort)
                    SignalingType.CALL_REJECT -> {
                        if (msg.callId == activeCallId) {
                            webRtcManager.stopSession()
                            _callState.value = CallState.Ended("${msg.senderName} declined")
                            delay(1800)
                            if (_callState.value is CallState.Ended) _callState.value = CallState.Idle
                        }
                    }
                    SignalingType.SDP_OFFER -> msg.sdp?.let { webRtcManager.handleRemoteOffer(it) }
                    SignalingType.SDP_ANSWER -> msg.sdp?.let { webRtcManager.handleRemoteAnswer(it) }
                    SignalingType.ICE_CANDIDATE -> {
                        val cand = msg.candidate ?: return@collect
                        webRtcManager.addRemoteIceCandidate(msg.sdpMid, msg.sdpMLineIndex ?: 0, cand)
                    }
                    SignalingType.HANGUP -> {
                        if (msg.callId == null || msg.callId == activeCallId) {
                            stopRingtone()
                            IntercomForegroundService.dismissIncomingNotifications(context)
                            stopTvCast()
                            webRtcManager.stopSession()
                            _parentTalkingToStation.value = false
                            _callState.value = CallState.Idle
                            if (_isBabyStationArmed.value) startBabyStationAudioCryMonitor()
                        }
                    }
                    SignalingType.PUSH_TO_TALK_STATE -> {
                        _parentTalkingToStation.value = msg.pttActive == true
                    }
                    SignalingType.WATCH_SUBSCRIBE -> {
                        _subscribedWatchers.update { it + msg.senderId }
                    }
                    SignalingType.WATCH_UNSUBSCRIBE -> {
                        _subscribedWatchers.update { it - msg.senderId }
                    }
                    SignalingType.ALARM_EVENT -> handleIncomingBabyAlarm(msg, peerIp, peerPort)
                    SignalingType.STATION_COMMAND -> {
                        when (msg.commandType) {
                            "LULLABY" -> {
                                val target = LullabyMode.entries.firstOrNull { it.name == msg.commandValue }
                                    ?: LullabyMode.OFF
                                soothingAudio.setMode(target)
                            }
                            "NIGHT_VISION" -> {
                                val enable = msg.commandValue == "true"
                                webRtcManager.setVideoFilterMode(
                                    if (enable) VideoFilterMode.NIGHT_VISION else VideoFilterMode.NATURAL
                                )
                            }
                            "SWITCH_CAMERA" -> toggleBabyStationCamera()
                            "SET_CAMERA" -> {
                                when (msg.commandValue?.uppercase()) {
                                    "FRONT" -> setBabyUseFrontCamera(true)
                                    "BACK" -> setBabyUseFrontCamera(false)
                                    else -> toggleBabyStationCamera()
                                }
                            }
                        }
                    }

                    // Group Video/Voice Call & In-Call Interactions
                    SignalingType.GROUP_CALL_INVITE -> handleIncomingGroupInvite(msg, peerIp, peerPort)
                    SignalingType.GROUP_CALL_JOIN -> handleGroupCallJoin(msg, peerIp, peerPort)
                    SignalingType.GROUP_CALL_ROSTER -> handleGroupCallRoster(msg)
                    SignalingType.GROUP_CALL_SDP_OFFER -> {
                        if (msg.callId == activeCallId) {
                            msg.sdp?.let { groupWebRtcManager.handleOfferFromPeer(msg.senderId, it) }
                        }
                    }
                    SignalingType.GROUP_CALL_SDP_ANSWER -> {
                        if (msg.callId == activeCallId) {
                            msg.sdp?.let { groupWebRtcManager.handleAnswerFromPeer(msg.senderId, it) }
                        }
                    }
                    SignalingType.GROUP_CALL_ICE -> {
                        if (msg.callId == activeCallId) {
                            val cand = msg.candidate ?: return@collect
                            groupWebRtcManager.addIceFromPeer(msg.senderId, msg.sdpMid, msg.sdpMLineIndex ?: 0, cand)
                        }
                    }
                    SignalingType.GROUP_CALL_STATE, SignalingType.CALL_STATE_SYNC -> {
                        handleRemoteCallStateSync(msg)
                    }
                    SignalingType.GROUP_CALL_LEAVE -> handleGroupParticipantLeave(msg)
                    SignalingType.GROUP_CALL_ANNOUNCE -> handleGroupCallAnnounce(msg, peerIp, peerPort)
                    SignalingType.CALL_UPGRADE_TO_GROUP -> handleCallUpgradeToGroup(msg, peerIp, peerPort)
                    SignalingType.CALL_REACTION -> {
                        if (msg.callId == activeCallId && !msg.reactionEmoji.isNullOrBlank()) {
                            appendCallReaction(msg.senderName, msg.reactionEmoji)
                        }
                    }
                    SignalingType.CALL_IN_CALL_CHAT -> {
                        if (msg.callId == activeCallId && !msg.chatText.isNullOrBlank()) {
                            _inCallChatMessages.update {
                                (it + InCallChatBubble(
                                    id = msg.messageId ?: UUID.randomUUID().toString(),
                                    senderName = msg.senderName,
                                    text = msg.chatText,
                                    isMine = false,
                                    timestamp = msg.timestamp
                                )).takeLast(40)
                            }
                        }
                    }

                    // Direct & Group LAN Chat + Receipts
                    SignalingType.CHAT_MESSAGE,
                    SignalingType.CHAT_GROUP_SYNC,
                    SignalingType.CHAT_REACTION,
                    SignalingType.CHAT_MEDIA_REMOVED,
                    SignalingType.CHAT_DELIVERED,
                    SignalingType.CHAT_READ -> {
                        chatRepository.handleIncomingSignaling(msg, peerIp, peerPort)
                    }
                }
                } catch (t: Throwable) {
                    Log.e(TAG, "Error handling signaling packet: ${t.message}", t)
                }
            }
        }
    }

    private fun handleIncomingCallRequest(msg: SignalingMessage, peerIp: String, peerPort: Int) {
        val callId = msg.callId ?: UUID.randomUUID().toString()
        if (_callState.value !is CallState.Idle && _callState.value !is CallState.Ended) {
            scope.launch {
                val id = identity.value
                repository.signalingEngine.sendMessage(
                    peerIp,
                    peerPort,
                    SignalingMessage(
                        type = SignalingType.CALL_REJECT,
                        senderId = id.uuid,
                        senderName = id.nickname,
                        senderIp = NetworkUtils.getLocalLanIpAddress(),
                        senderPort = repository.signalingEngine.activePort.value,
                        callId = callId
                    )
                )
            }
            return
        }

        _callState.value = CallState.IncomingRinging(
            callId = callId,
            peerId = msg.senderId,
            peerName = msg.senderName,
            peerIp = peerIp,
            peerPort = peerPort,
            isVideo = msg.isVideo
        )

        if (identity.value.tvModeEnabled) {
            acceptIncomingCall()
            return
        }

        playIncomingRingtone()
        IntercomForegroundService.showIncomingCallNotification(
            context = context,
            callId = callId,
            callerName = msg.senderName,
            callerIp = peerIp,
            isVideo = msg.isVideo
        )
    }

    private fun handleIncomingBabyStreamRequest(msg: SignalingMessage, peerIp: String, peerPort: Int) {
        if (!_isBabyStationArmed.value) return
        val callId = msg.callId ?: UUID.randomUUID().toString()
        activeCallId = callId
        activePeerIp = peerIp
        activePeerPort = peerPort

        // Pause standby CryDetectorEngine so WebRTC owns the mic & camera cleanly
        cryDetector.stop()

        val peer = PeerDevice(
            deviceId = msg.senderId,
            nickname = msg.senderName,
            ipAddress = peerIp,
            port = peerPort,
            isOnline = true
        )
        _callState.value = CallState.Connecting(callId, peer, isVideo = true, isBabyFeed = true)

        val currentIdentity = identity.value
        val cfg = babyConfig.value
        webRtcManager.startSession(
            callbacks = createWebRtcCallbacks(callId, peerIp, peerPort),
            isVideo = true,
            startMicMuted = false, // Baby station streams nursery audio to parent
            bandwidthMode = currentIdentity.bandwidthMode,
            preferSpeaker = true, // Speaker ON so parent's Push-to-Talk soothing voice plays out loud
            allowAutoNightVision = cfg.lowLightBoost,
            preferFrontCamera = cfg.useFrontCamera
        )

        scope.launch {
            repository.signalingEngine.sendMessage(
                peerIp,
                peerPort,
                SignalingMessage(
                    type = SignalingType.CALL_ACCEPT,
                    senderId = currentIdentity.uuid,
                    senderName = currentIdentity.nickname,
                    senderIp = NetworkUtils.getLocalLanIpAddress(),
                    senderPort = repository.signalingEngine.activePort.value,
                    senderRole = DeviceRole.BABY_STATION.name,
                    callId = callId,
                    isVideo = true,
                    isBabyMonitorFeed = true
                )
            )
        }
    }

    private fun handleCallAccepted(msg: SignalingMessage, peerIp: String, peerPort: Int) {
        val outgoing = _callState.value as? CallState.OutgoingRinging ?: return
        if (msg.callId != null && msg.callId != outgoing.callId) return

        activePeerIp = peerIp
        activePeerPort = peerPort
        val peer = outgoing.peer.copy(ipAddress = peerIp, port = peerPort, isOnline = true)
        _callState.value = CallState.Connecting(outgoing.callId, peer, outgoing.isVideo, outgoing.isBabyFeed)

        val currentIdentity = identity.value
        // CRITICAL: Parent mic MUST start MUTED by default on Baby Monitor feeds
        val startMicMuted = outgoing.isBabyFeed || currentIdentity.tvModeEnabled
        val sendLocalVideo = outgoing.isVideo && !outgoing.isBabyFeed && !currentIdentity.tvModeEnabled

        val callbacks = createWebRtcCallbacks(outgoing.callId, peerIp, peerPort)
        webRtcManager.startSession(
            callbacks = callbacks,
            isVideo = sendLocalVideo,
            startMicMuted = startMicMuted,
            bandwidthMode = currentIdentity.bandwidthMode,
            preferSpeaker = true
        )
        webRtcManager.createAndSendOffer()
    }

    private fun handleIncomingBabyAlarm(msg: SignalingMessage, peerIp: String, peerPort: Int) {
        // Strict opt-in guard: only alert if THIS phone explicitly enabled Watch Alerts for that station
        if (!subscribedStationIds.value.contains(msg.senderId)) {
            Log.d(TAG, "Ignoring baby alarm from ${msg.senderName}; Watch Alerts not enabled on this phone")
            return
        }
        val alertType = msg.alertType ?: AlertType.BABY_CRY.name
        val message = msg.alertMessage ?: "Baby monitor alert from ${msg.senderName}"
        scope.launch {
            repository.logAlert(
                AlertEventEntity(
                    stationId = msg.senderId,
                    stationName = msg.senderName,
                    alertType = alertType,
                    confidence = msg.confidence ?: 0.8f,
                    message = message,
                    timestamp = msg.timestamp
                )
            )
        }
        IntercomForegroundService.showBabyAlarmNotification(
            context = context,
            stationId = msg.senderId,
            stationName = msg.senderName,
            stationIp = peerIp,
            stationPort = peerPort,
            alertType = alertType,
            message = message,
            soundOverride = babyConfig.value.alarmSoundOverride
        )
    }

    private fun createWebRtcCallbacks(
        callId: String,
        peerIp: String,
        peerPort: Int,
        isWebGuest: Boolean = false
    ): LanWebRtcManager.Callbacks {
        return object : LanWebRtcManager.Callbacks {
            override fun onLocalOffer(sdp: String) {
                if (isWebGuest) {
                    tvCastServer.sendToWebGuest(WebPortalPacket(type = "SDP_OFFER", sdp = sdp))
                    return
                }
                scope.launch {
                    val id = identity.value
                    repository.signalingEngine.sendMessage(
                        peerIp,
                        peerPort,
                        SignalingMessage(
                            type = SignalingType.SDP_OFFER,
                            senderId = id.uuid,
                            senderName = id.nickname,
                            senderIp = NetworkUtils.getLocalLanIpAddress(),
                            senderPort = repository.signalingEngine.activePort.value,
                            callId = callId,
                            sdp = sdp
                        )
                    )
                }
            }

            override fun onLocalAnswer(sdp: String) {
                if (isWebGuest) {
                    tvCastServer.sendToWebGuest(WebPortalPacket(type = "SDP_ANSWER", sdp = sdp))
                    return
                }
                scope.launch {
                    val id = identity.value
                    repository.signalingEngine.sendMessage(
                        peerIp,
                        peerPort,
                        SignalingMessage(
                            type = SignalingType.SDP_ANSWER,
                            senderId = id.uuid,
                            senderName = id.nickname,
                            senderIp = NetworkUtils.getLocalLanIpAddress(),
                            senderPort = repository.signalingEngine.activePort.value,
                            callId = callId,
                            sdp = sdp
                        )
                    )
                }
            }

            override fun onLocalIceCandidate(candidate: IceCandidate) {
                if (isWebGuest) {
                    tvCastServer.sendToWebGuest(
                        WebPortalPacket(
                            type = "ICE_CANDIDATE",
                            candidate = candidate.sdp,
                            sdpMid = candidate.sdpMid,
                            sdpMLineIndex = candidate.sdpMLineIndex
                        )
                    )
                    return
                }
                scope.launch {
                    val id = identity.value
                    repository.signalingEngine.sendMessage(
                        peerIp,
                        peerPort,
                        SignalingMessage(
                            type = SignalingType.ICE_CANDIDATE,
                            senderId = id.uuid,
                            senderName = id.nickname,
                            senderIp = NetworkUtils.getLocalLanIpAddress(),
                            senderPort = repository.signalingEngine.activePort.value,
                            callId = callId,
                            candidate = candidate.sdp,
                            sdpMid = candidate.sdpMid,
                            sdpMLineIndex = candidate.sdpMLineIndex
                        )
                    )
                }
            }

            override fun onPeerConnectionConnected() {
                disconnectGraceJob?.cancel()
                disconnectGraceJob = null
                scope.launch {
                    val connecting = _callState.value as? CallState.Connecting ?: return@launch
                    val bw = identity.value.bandwidthMode
                    _callState.value = CallState.Active(
                        callId = connecting.callId,
                        peer = connecting.peer,
                        isVideo = connecting.isVideo,
                        isBabyFeed = connecting.isBabyFeed,
                        startedAt = System.currentTimeMillis(),
                        isMicMuted = connecting.isBabyFeed || identity.value.tvModeEnabled,
                        isCameraEnabled = connecting.isVideo && !connecting.isBabyFeed,
                        isSpeakerOn = true,
                        isUsingFrontCamera = webRtcManager.isFrontFacingCamera(),
                        bandwidthMode = bw
                    )
                }
            }

            override fun onPeerConnectionDisconnected(reason: String) {
                Log.d(TAG, "WebRTC connection change: $reason")
                if (reason == "DISCONNECTED") {
                    // Grace period avoids tearing down calls during renegotiation / screen share / transient LAN hiccup
                    disconnectGraceJob?.cancel()
                    disconnectGraceJob = scope.launch {
                        delay(4_500L)
                        val cur = _callState.value
                        val matches = (cur as? CallState.Active)?.callId == callId ||
                            (cur as? CallState.Connecting)?.callId == callId
                        if (matches) {
                            endCall()
                        }
                    }
                    return
                }
                scope.launch {
                    val cur = _callState.value
                    val matches = (cur as? CallState.Active)?.callId == callId ||
                        (cur as? CallState.Connecting)?.callId == callId
                    if (matches) {
                        endCall()
                    }
                }
            }

            override fun onTvOffer(packet: TvSignalingPacket) {
                tvCastServer.sendToTv(packet)
            }

            override fun onTvIceCandidate(packet: TvSignalingPacket) {
                tvCastServer.sendToTv(packet)
            }
        }
    }

    private fun handleIncomingGroupInvite(msg: SignalingMessage, peerIp: String, peerPort: Int) {
        val callId = msg.callId ?: return
        if (_callState.value !is CallState.Idle && _callState.value !is CallState.Ended) return
        val myId = identity.value.uuid
        val endpoints = parseRosterEndpoints(msg.memberEndpoints).filter { it.peerId != myId }
        incomingIsGroupInvite = true
        incomingGroupId = msg.groupId
        incomingGroupName = msg.groupName ?: "${msg.senderName}'s Group Call"
        incomingGroupHostIp = peerIp
        incomingGroupHostPort = peerPort
        incomingGroupEndpoints = endpoints

        _callState.value = CallState.IncomingRinging(
            callId = callId,
            peerId = msg.senderId,
            peerName = msg.senderName,
            peerIp = peerIp,
            peerPort = peerPort,
            isVideo = msg.isVideo,
            isGroup = true,
            groupId = msg.groupId,
            groupName = incomingGroupName,
            participantCount = (endpoints.size + 1).coerceAtLeast(2)
        )

        if (identity.value.tvModeEnabled) {
            acceptIncomingCall()
            return
        }

        playIncomingRingtone()
        IntercomForegroundService.showIncomingCallNotification(
            context = context,
            callId = callId,
            callerName = incomingGroupName ?: msg.senderName,
            callerIp = peerIp,
            isVideo = msg.isVideo
        )
    }

    private fun handleGroupCallJoin(msg: SignalingMessage, peerIp: String, peerPort: Int) {
        val active = _callState.value as? CallState.Active ?: return
        if (!active.isGroup || active.callId != msg.callId) return
        val id = identity.value
        if (msg.senderId == id.uuid) return

        val joiner = GroupParticipantUi(
            peerId = msg.senderId,
            name = msg.senderName,
            ipAddress = peerIp,
            port = peerPort,
            isConnected = false,
            isCameraEnabled = msg.isVideo
        )
        val merged = (active.participants.filter { it.peerId != joiner.peerId } + joiner)
        _callState.value = active.copy(participants = merged)

        scope.launch {
            val myIp = NetworkUtils.getLocalLanIpAddress()
            val endpoints = buildRosterEndpoints(id, myIp, merged)
            val rosterMsg = SignalingMessage(
                type = SignalingType.GROUP_CALL_ROSTER,
                senderId = id.uuid,
                senderName = id.nickname,
                senderIp = myIp,
                senderPort = repository.signalingEngine.activePort.value,
                callId = active.callId,
                isVideo = active.isVideo,
                groupId = active.groupId,
                groupName = active.groupName,
                memberEndpoints = endpoints
            )
            merged.forEach { p ->
                repository.signalingEngine.sendMessage(p.ipAddress, p.port, rosterMsg)
            }
            syncGroupMeshWithRoster(active.callId, merged)
        }
    }

    private fun handleGroupCallRoster(msg: SignalingMessage) {
        val active = _callState.value as? CallState.Active ?: return
        if (!active.isGroup || active.callId != msg.callId) return
        val myId = identity.value.uuid
        val fromRoster = parseRosterEndpoints(msg.memberEndpoints).filter { it.peerId != myId }
        val connectedSet = groupWebRtcManager.connectedPeerIds.value
        val existingById = active.participants.associateBy { it.peerId }
        val merged = fromRoster.map { p ->
            val prev = existingById[p.peerId]
            p.copy(
                isConnected = connectedSet.contains(p.peerId) || (prev?.isConnected == true),
                isMicMuted = prev?.isMicMuted ?: false,
                isCameraEnabled = prev?.isCameraEnabled ?: p.isCameraEnabled,
                isScreenSharing = prev?.isScreenSharing ?: false,
                isHandRaised = prev?.isHandRaised ?: false
            )
        }
        _callState.value = active.copy(participants = merged)
        syncGroupMeshWithRoster(active.callId, merged)
    }

    private fun handleGroupParticipantLeave(msg: SignalingMessage) {
        val active = _callState.value as? CallState.Active ?: return
        if (!active.isGroup || active.callId != msg.callId) return
        groupWebRtcManager.removePeer(msg.senderId)
        val remaining = active.participants.filter { it.peerId != msg.senderId }
        _callState.value = active.copy(participants = remaining)
    }

    private fun handleGroupCallAnnounce(msg: SignalingMessage, peerIp: String, peerPort: Int) {
        val cid = msg.callId ?: return
        val myId = identity.value.uuid
        if (msg.senderId == myId) return
        val room = ActiveLanCallRoom(
            callId = cid,
            groupId = msg.groupId,
            title = msg.groupName ?: "${msg.senderName}'s Call",
            hostId = msg.senderId,
            hostName = msg.senderName,
            hostIp = peerIp,
            hostPort = peerPort,
            isVideo = msg.isVideo,
            participantCount = (msg.memberEndpoints?.size ?: 1).coerceAtLeast(1),
            lastSeenAt = System.currentTimeMillis()
        )
        _activeLanGroupCalls.update { current ->
            (current.filter { it.callId != cid } + room).sortedByDescending { it.lastSeenAt }
        }
    }

    private fun handleCallUpgradeToGroup(msg: SignalingMessage, peerIp: String, peerPort: Int) {
        val current = _callState.value as? CallState.Active ?: return
        if (current.isGroup) return
        val newCallId = msg.callId ?: return
        val id = identity.value
        val wasScreen = current.isScreenSharing
        webRtcManager.stopSession()
        if (wasScreen) {
            IntercomForegroundService.setScreenSharingForeground(context, false)
        }
        val others = parseRosterEndpoints(msg.memberEndpoints).filter { it.peerId != id.uuid }
        activeCallId = newCallId
        groupWebRtcManager.startGroupSession(
            callbacks = createGroupWebRtcCallbacks(newCallId),
            isVideo = current.isVideo,
            startMicMuted = current.isMicMuted,
            bandwidthMode = current.bandwidthMode,
            preferSpeaker = current.isSpeakerOn
        )
        _callState.value = current.copy(
            callId = newCallId,
            isScreenSharing = false,
            isGroup = true,
            groupName = msg.groupName ?: current.peer.nickname,
            participants = others
        )
        syncGroupMeshWithRoster(newCallId, others)
        startGroupRoomAnnouncer(newCallId)
    }

    private fun handleRemoteCallStateSync(msg: SignalingMessage) {
        val active = _callState.value as? CallState.Active ?: return
        if (active.callId != msg.callId) return
        if (active.isGroup) {
            var handNewlyRaised = false
            val updatedParticipants = active.participants.map { p ->
                if (p.peerId == msg.senderId) {
                    val nextHand = msg.isHandRaised ?: p.isHandRaised
                    if (!p.isHandRaised && nextHand) {
                        handNewlyRaised = true
                    }
                    p.copy(
                        isMicMuted = msg.isMicMuted ?: p.isMicMuted,
                        isCameraEnabled = msg.isCameraEnabled ?: p.isCameraEnabled,
                        isScreenSharing = msg.isScreenSharing ?: p.isScreenSharing,
                        isHandRaised = nextHand
                    )
                } else {
                    p
                }
            }
            if (handNewlyRaised) {
                appendCallReaction(msg.senderName, "✋")
            }
            _callState.value = active.copy(
                participants = updatedParticipants,
                isRemoteScreenSharing = updatedParticipants.any { it.isScreenSharing }
            )
        } else {
            val nextRemoteHand = msg.isHandRaised ?: active.isRemoteHandRaised
            if (!active.isRemoteHandRaised && nextRemoteHand) {
                appendCallReaction(msg.senderName.ifBlank { active.peer.nickname }, "✋")
            }
            _callState.value = active.copy(
                isRemoteScreenSharing = msg.isScreenSharing ?: active.isRemoteScreenSharing,
                isRemoteHandRaised = nextRemoteHand,
                isRemoteMicMuted = msg.isMicMuted ?: active.isRemoteMicMuted
            )
        }
    }

    private fun syncGroupMeshWithRoster(callId: String, roster: List<GroupParticipantUi>) {
        val myId = identity.value.uuid
        if (myId.isBlank()) return
        roster.forEach { remote ->
            if (remote.peerId != myId && _callState.value.let { it is CallState.Active && it.callId == callId }) {
                val shouldOffer = myId < remote.peerId
                groupWebRtcManager.ensurePeerConnection(remote.peerId, createOffer = shouldOffer)
            }
        }
    }

    private fun createGroupWebRtcCallbacks(callId: String): GroupWebRtcManager.Callbacks {
        return object : GroupWebRtcManager.Callbacks {
            override fun onPeerOffer(peerId: String, sdp: String) {
                val active = _callState.value as? CallState.Active ?: return
                val target = active.participants.firstOrNull { it.peerId == peerId } ?: return
                scope.launch {
                    val id = identity.value
                    repository.signalingEngine.sendMessage(
                        target.ipAddress,
                        target.port,
                        SignalingMessage(
                            type = SignalingType.GROUP_CALL_SDP_OFFER,
                            senderId = id.uuid,
                            senderName = id.nickname,
                            senderIp = NetworkUtils.getLocalLanIpAddress(),
                            senderPort = repository.signalingEngine.activePort.value,
                            callId = callId,
                            targetPeerId = peerId,
                            sdp = sdp
                        )
                    )
                }
            }

            override fun onPeerAnswer(peerId: String, sdp: String) {
                val active = _callState.value as? CallState.Active ?: return
                val target = active.participants.firstOrNull { it.peerId == peerId } ?: return
                scope.launch {
                    val id = identity.value
                    repository.signalingEngine.sendMessage(
                        target.ipAddress,
                        target.port,
                        SignalingMessage(
                            type = SignalingType.GROUP_CALL_SDP_ANSWER,
                            senderId = id.uuid,
                            senderName = id.nickname,
                            senderIp = NetworkUtils.getLocalLanIpAddress(),
                            senderPort = repository.signalingEngine.activePort.value,
                            callId = callId,
                            targetPeerId = peerId,
                            sdp = sdp
                        )
                    )
                }
            }

            override fun onPeerIceCandidate(peerId: String, candidate: IceCandidate) {
                val active = _callState.value as? CallState.Active ?: return
                val target = active.participants.firstOrNull { it.peerId == peerId } ?: return
                scope.launch {
                    val id = identity.value
                    repository.signalingEngine.sendMessage(
                        target.ipAddress,
                        target.port,
                        SignalingMessage(
                            type = SignalingType.GROUP_CALL_ICE,
                            senderId = id.uuid,
                            senderName = id.nickname,
                            senderIp = NetworkUtils.getLocalLanIpAddress(),
                            senderPort = repository.signalingEngine.activePort.value,
                            callId = callId,
                            targetPeerId = peerId,
                            candidate = candidate.sdp,
                            sdpMid = candidate.sdpMid,
                            sdpMLineIndex = candidate.sdpMLineIndex
                        )
                    )
                }
            }

            override fun onPeerConnected(peerId: String) {
                scope.launch {
                    _callState.update { state ->
                        val active = state as? CallState.Active ?: return@update state
                        active.copy(
                            participants = active.participants.map { p ->
                                if (p.peerId == peerId) p.copy(isConnected = true) else p
                            }
                        )
                    }
                }
            }

            override fun onPeerDisconnected(peerId: String) {
                scope.launch {
                    _callState.update { state ->
                        val active = state as? CallState.Active ?: return@update state
                        active.copy(
                            participants = active.participants.map { p ->
                                if (p.peerId == peerId) p.copy(isConnected = false) else p
                            }
                        )
                    }
                }
            }
        }
    }

    private fun startGroupRoomAnnouncer(callId: String) {
        groupAnnounceJob?.cancel()
        groupAnnounceJob = scope.launch {
            while (true) {
                val active = _callState.value as? CallState.Active
                if (active == null || !active.isGroup || active.callId != callId) break
                val id = identity.value
                val myIp = NetworkUtils.getLocalLanIpAddress()
                val endpoints = buildRosterEndpoints(id, myIp, active.participants)
                val announce = SignalingMessage(
                    type = SignalingType.GROUP_CALL_ANNOUNCE,
                    senderId = id.uuid,
                    senderName = id.nickname,
                    senderIp = myIp,
                    senderPort = repository.signalingEngine.activePort.value,
                    callId = callId,
                    isVideo = active.isVideo,
                    groupId = active.groupId,
                    groupName = active.groupName ?: active.peer.nickname,
                    memberEndpoints = endpoints
                )
                repository.peers.value.filter { it.isOnline && it.deviceId != id.uuid }.forEach { peer ->
                    repository.signalingEngine.sendMessage(peer.ipAddress, peer.port, announce)
                }
                delay(5000L)
            }
        }
    }

    private fun observeLanRoomExpiry() {
        scope.launch {
            while (true) {
                delay(6000L)
                val cutoff = System.currentTimeMillis() - 16_000L
                _activeLanGroupCalls.update { list -> list.filter { it.lastSeenAt >= cutoff } }
            }
        }
    }

    private fun broadcastLocalCallParticipantState(active: CallState.Active) {
        scope.launch {
            val id = identity.value
            val msg = SignalingMessage(
                type = if (active.isGroup) SignalingType.GROUP_CALL_STATE else SignalingType.CALL_STATE_SYNC,
                senderId = id.uuid,
                senderName = id.nickname,
                senderIp = NetworkUtils.getLocalLanIpAddress(),
                senderPort = repository.signalingEngine.activePort.value,
                callId = active.callId,
                isMicMuted = active.isMicMuted,
                isCameraEnabled = active.isCameraEnabled,
                isScreenSharing = active.isScreenSharing,
                isHandRaised = active.isHandRaised
            )
            sendToActiveCallPeers(active, msg)
        }
    }

    private suspend fun sendToActiveCallPeers(active: CallState.Active, msg: SignalingMessage) {
        if (active.isGroup) {
            active.participants.forEach { p ->
                if (NetworkUtils.isValidIpv4(p.ipAddress)) {
                    repository.signalingEngine.sendMessage(p.ipAddress, p.port, msg)
                }
            }
        } else if (!isWebGuestSession && !isWebBabySession && NetworkUtils.isValidIpv4(activePeerIp)) {
            repository.signalingEngine.sendMessage(activePeerIp, activePeerPort, msg)
        }
    }

    private fun appendCallReaction(senderName: String, emoji: String) {
        val reaction = CallReactionUi(
            id = UUID.randomUUID().toString(),
            senderName = senderName,
            emoji = emoji
        )
        _callReactions.update { (it + reaction).takeLast(12) }
        scope.launch {
            delay(3400L)
            _callReactions.update { list -> list.filterNot { it.id == reaction.id } }
        }
    }

    private fun recordCallLog(
        title: String,
        peerIds: List<String>,
        isGroup: Boolean,
        isVideo: Boolean,
        direction: String,
        durationSec: Long
    ) {
        scope.launch {
            chatRepository.logCall(
                CallLogEntity(
                    id = UUID.randomUUID().toString(),
                    title = title,
                    peerIdsCsv = peerIds.joinToString(","),
                    isGroup = isGroup,
                    isVideo = isVideo,
                    direction = direction,
                    durationSec = durationSec
                )
            )
        }
    }

    private fun buildRosterEndpoints(
        me: DeviceIdentity,
        myIp: String,
        participants: List<GroupParticipantUi>
    ): List<String> {
        val myPort = repository.signalingEngine.activePort.value
        val selfEntry = "${me.uuid}|${me.nickname.replace("|", " ")}|$myIp|$myPort"
        val others = participants.map { p ->
            "${p.peerId}|${p.name.replace("|", " ")}|${p.ipAddress}|${p.port}"
        }
        return (listOf(selfEntry) + others).distinctBy { it.substringBefore("|") }
    }

    private fun parseRosterEndpoints(entries: List<String>?): List<GroupParticipantUi> {
        return entries.orEmpty().mapNotNull { raw ->
            val parts = raw.split("|")
            if (parts.size < 4) return@mapNotNull null
            val port = parts[3].toIntOrNull() ?: SignalingEngine.SIGNALING_PORT
            GroupParticipantUi(
                peerId = parts[0],
                name = parts[1],
                ipAddress = parts[2],
                port = port,
                isConnected = false
            )
        }
    }

    private fun playIncomingRingtone() {
        runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            activeRingtone = RingtoneManager.getRingtone(context, uri)?.apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    isLooping = true
                }
                play()
            }
            vibratePattern(longArrayOf(0, 500, 400, 500))
        }
    }

    private fun stopRingtone() {
        runCatching { activeRingtone?.stop() }
        activeRingtone = null
    }

    private fun observeCallStateForForegroundService() {
        var wasInCall = false
        var prevVideo = false
        var prevSharing = false
        var prevMuted = false
        var prevName = ""
        scope.launch {
            _callState.collect { st ->
                val inCall = st is CallState.OutgoingRinging ||
                    st is CallState.Connecting ||
                    st is CallState.Active
                val isVideo = when (st) {
                    is CallState.OutgoingRinging -> st.isVideo
                    is CallState.Connecting -> st.isVideo
                    is CallState.Active -> st.isVideo || st.isScreenSharing || st.isRemoteScreenSharing
                    else -> false
                }
                val isSharing = (st as? CallState.Active)?.isScreenSharing == true
                val isMuted = (st as? CallState.Active)?.isMicMuted == true
                val peerName = when (st) {
                    is CallState.OutgoingRinging -> st.groupName ?: st.peer.nickname
                    is CallState.Connecting -> st.groupName ?: st.peer.nickname
                    is CallState.Active -> st.groupName ?: st.peer.nickname
                    else -> ""
                }
                if (isStartingScreenShare.get() && !isSharing) {
                    return@collect
                }
                if (inCall != wasInCall || (inCall && (isVideo != prevVideo || isSharing != prevSharing || isMuted != prevMuted || peerName != prevName))) {
                    wasInCall = inCall
                    prevVideo = isVideo
                    prevSharing = isSharing
                    prevMuted = isMuted
                    prevName = peerName
                    IntercomForegroundService.updateCallState(
                        context = context,
                        inCall = inCall,
                        isVideoCall = isVideo,
                        peerName = peerName,
                        isScreenSharing = isSharing,
                        isMicMuted = isMuted
                    )
                }
            }
        }
    }

    private fun observeOnlinePeersForChatSync() {
        var previouslyOnlineIds = emptySet<String>()
        scope.launch {
            repository.peers.collect { peerList ->
                val onlinePeers = peerList.filter { it.isOnline }
                val onlineIds = onlinePeers.map { it.deviceId }.toSet()
                val newlyOnline = onlinePeers.filter { !previouslyOnlineIds.contains(it.deviceId) }
                previouslyOnlineIds = onlineIds
                newlyOnline.forEach { peer ->
                    launch(Dispatchers.IO) {
                        chatRepository.syncPendingReceiptsAndMessagesForPeer(peer)
                    }
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun vibratePattern(pattern: LongArray) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
            } else {
                val v = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    v.vibrate(VibrationEffect.createWaveform(pattern, -1))
                } else {
                    v.vibrate(pattern, -1)
                }
            }
        }
    }
}
