package com.example.core

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.example.babymonitor.CryDetectorEngine
import com.example.babymonitor.MotionDetectorAnalyzer
import com.example.babymonitor.SoothingAudioEngine
import com.example.core.model.AlertEventEntity
import com.example.core.model.AlertType
import com.example.core.model.AppLanguage
import com.example.core.model.AppThemeMode
import com.example.core.model.BandwidthMode
import com.example.core.model.CallState
import com.example.core.model.DeviceRole
import com.example.core.model.LullabyMode
import com.example.core.model.PeerDevice
import com.example.core.model.SignalingMessage
import com.example.core.model.SignalingType
import com.example.core.model.VideoFilterMode
import com.example.data.local.BabyMonitorConfig
import com.example.data.local.DeviceIdentity
import com.example.data.repository.IntercomRepository
import com.example.network.discovery.NetworkUtils
import com.example.network.signaling.SignalingEngine
import com.example.network.tv.BabyPortalBroadcast
import com.example.network.tv.TvCastServer
import com.example.network.tv.TvSignalingPacket
import com.example.network.tv.WebPortalPacket
import com.example.service.IntercomForegroundService
import com.example.webrtc.LanWebRtcManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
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
    val webRtcManager: LanWebRtcManager,
    val tvCastServer: TvCastServer,
    val cryDetector: CryDetectorEngine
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

    // Parent phone opt-in: which Baby Station deviceIds this phone wants alarm notifications from
    val subscribedStationIds: StateFlow<Set<String>> = repository.preferences.subscribedStationIdsFlow
        .stateIn(scope, SharingStarted.Eagerly, emptySet())

    // Baby Station side: which parent deviceIds have explicitly opted in to receive alerts
    private val _subscribedWatchers = MutableStateFlow<Set<String>>(emptySet())
    val subscribedWatchers: StateFlow<Set<String>> = _subscribedWatchers.asStateFlow()

    private val _exitRequested = MutableStateFlow(false)
    val exitRequested: StateFlow<Boolean> = _exitRequested.asStateFlow()

    private var activePeerIp: String = ""
    private var activePeerPort: Int = SignalingEngine.SIGNALING_PORT
    private var activeCallId: String = ""
    private var activeRingtone: Ringtone? = null
    private var incomingIsWebGuest: Boolean = false
    private var isWebGuestSession: Boolean = false
    private var isWebBabySession: Boolean = false

    val soothingAudio = SoothingAudioEngine()

    val motionAnalyzer = MotionDetectorAnalyzer { score ->
        onStationAlertTriggered(
            type = AlertType.MOTION,
            confidence = score,
            message = "Movement detected in crib (${(score * 100).toInt()}%)"
        )
    }

    init {
        observeSignaling()
        observeTvServer()
        observeWebPortal()
        observeBabyConfig()
        observeBabyTelemetryBroadcast()
        syncSubscriptionsOnDiscovery()
    }

    @Volatile
    private var isLanStackRunning = false

    fun startLanStack() {
        if (isLanStackRunning) return
        isLanStackRunning = true
        _exitRequested.value = false
        scope.launch {
            val id = repository.preferences.ensureDeviceIdentity()
            val myIp = withContext(Dispatchers.IO) { NetworkUtils.getLocalLanIpAddress() }
            _localIp.value = myIp
            repository.signalingEngine.startServer(SignalingEngine.SIGNALING_PORT) { boundSigPort ->
                repository.nsdDiscovery.start(id.uuid, id.nickname, id.role, boundSigPort)
                tvCastServer.start(
                    callerName = id.nickname,
                    port = TvCastServer.TV_PORT,
                    lanIp = myIp,
                    excludedPorts = setOf(boundSigPort)
                )
            }
            IntercomForegroundService.startOrUpdate(context, isStationArmed = _isBabyStationArmed.value)
        }
    }

    fun refreshNetwork() {
        scope.launch {
            val myIp = withContext(Dispatchers.IO) { NetworkUtils.getLocalLanIpAddress() }
            _localIp.value = myIp
            tvCastServer.updateLanIp(myIp)
            repository.nsdDiscovery.refreshDiscovery()
            repository.refreshHeartbeats()
        }
    }

    fun shutdownApp(stopServiceToo: Boolean = true) {
        isLanStackRunning = false
        stopRingtone()
        _isBabyStationArmed.value = false
        _isBlackoutMode.value = false
        _subscribedWatchers.value = emptySet()
        cryDetector.stop()
        soothingAudio.stop()
        motionAnalyzer.reset()
        stopTvCast()
        tvCastServer.stop()
        webRtcManager.stopSession()
        _callState.value = CallState.Idle
        _parentTalkingToStation.value = false
        activePeerIp = ""
        activeCallId = ""
        incomingIsWebGuest = false
        isWebGuestSession = false
        isWebBabySession = false

        repository.nsdDiscovery.stop()
        repository.signalingEngine.stopServer()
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
            repository.nsdDiscovery.updateRegistration(
                updated.uuid,
                updated.nickname,
                updated.role,
                repository.signalingEngine.activePort.value
            )
        }
    }

    fun setTvMode(enabled: Boolean) {
        scope.launch {
            repository.preferences.setTvModeEnabled(enabled)
            val updated = repository.preferences.identityFlow.first()
            repository.nsdDiscovery.updateRegistration(
                updated.uuid,
                updated.nickname,
                updated.role,
                repository.signalingEngine.activePort.value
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

    fun startCall(peer: PeerDevice, isVideo: Boolean, isBabyFeed: Boolean = false) {
        if (_callState.value !is CallState.Idle && _callState.value !is CallState.Ended) return
        val callId = UUID.randomUUID().toString()
        activeCallId = callId
        activePeerIp = peer.ipAddress
        activePeerPort = peer.port

        _callState.value = CallState.OutgoingRinging(callId, peer, isVideo, isBabyFeed)

        scope.launch {
            val id = repository.preferences.ensureDeviceIdentity()
            val myIp = NetworkUtils.getLocalLanIpAddress()
            _localIp.value = myIp
            val sent = repository.signalingEngine.sendMessage(
                peer.ipAddress,
                peer.port,
                SignalingMessage(
                    type = if (isBabyFeed) SignalingType.BABY_STREAM_REQUEST else SignalingType.CALL_REQUEST,
                    senderId = id.uuid,
                    senderName = id.nickname,
                    senderIp = myIp,
                    senderRole = id.role.name,
                    callId = callId,
                    isVideo = isVideo,
                    isBabyMonitorFeed = isBabyFeed
                )
            )
            if (!sent) {
                _callState.value = CallState.Ended("Device unreachable at ${peer.ipAddress}:${peer.port}")
                delay(1800)
                if (_callState.value is CallState.Ended) _callState.value = CallState.Idle
            }
        }
    }

    fun acceptIncomingCall() {
        val incoming = _callState.value as? CallState.IncomingRinging ?: return
        stopRingtone()
        IntercomForegroundService.dismissIncomingNotifications(context)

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
        incomingIsWebGuest = false
        if (isWeb) {
            tvCastServer.sendToWebGuest(WebPortalPacket(type = "WEB_REJECTED"))
        } else {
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
                        callId = incoming.callId
                    )
                )
            }
        }
        _callState.value = CallState.Idle
    }

    fun endCall() {
        stopRingtone()
        val peerIp = activePeerIp
        val peerPort = activePeerPort
        val callId = activeCallId
        val wasWebSession = isWebGuestSession || isWebBabySession || incomingIsWebGuest

        isWebGuestSession = false
        isWebBabySession = false
        incomingIsWebGuest = false

        stopTvCast()
        webRtcManager.stopSession()
        _callState.value = CallState.Idle
        _parentTalkingToStation.value = false

        if (wasWebSession) {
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
        webRtcManager.setMicMuted(nextMuted)
        _callState.value = active.copy(isMicMuted = nextMuted, isTalkLocked = !nextMuted && active.isBabyFeed)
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
        if (activePeerIp.isBlank()) return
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
                    callId = activeCallId,
                    pttActive = talking
                )
            )
        }
    }

    fun toggleCamera() {
        val active = _callState.value as? CallState.Active ?: return
        val next = !active.isCameraEnabled
        webRtcManager.setCameraEnabled(next)
        _callState.value = active.copy(isCameraEnabled = next)
    }

    fun switchCamera() {
        val active = _callState.value as? CallState.Active ?: return
        webRtcManager.switchCamera { isFront ->
            _callState.update {
                (it as? CallState.Active)?.copy(isUsingFrontCamera = isFront) ?: it
            }
        }
    }

    fun toggleSpeakerphone() {
        val active = _callState.value as? CallState.Active ?: return
        val next = !active.isSpeakerOn
        webRtcManager.setSpeakerphoneOn(next)
        _callState.value = active.copy(isSpeakerOn = next)
    }

    fun setBandwidthMode(mode: BandwidthMode) {
        scope.launch { repository.preferences.setBandwidthMode(mode) }
        webRtcManager.applyBandwidthParameters(mode)
        _callState.update {
            (it as? CallState.Active)?.copy(bandwidthMode = mode) ?: it
        }
    }

    fun setVideoFilterMode(mode: VideoFilterMode) {
        webRtcManager.setVideoFilterMode(mode)
    }

    fun captureRemoteSnapshot(onResult: (Boolean, String?) -> Unit) {
        webRtcManager.captureRemoteSnapshot(onResult)
    }

    fun setLullabyMode(mode: LullabyMode) {
        soothingAudio.setMode(mode)
    }

    fun sendStationCommand(commandType: String, commandValue: String) {
        if (activePeerIp.isBlank()) return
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
            repository.nsdDiscovery.updateRegistration(
                id.uuid,
                id.nickname,
                DeviceRole.BABY_STATION,
                repository.signalingEngine.activePort.value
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
            repository.nsdDiscovery.updateRegistration(
                id.uuid,
                id.nickname,
                targetRole,
                repository.signalingEngine.activePort.value
            )
        }
        IntercomForegroundService.startOrUpdate(context, isStationArmed = false)
    }

    fun setBlackoutMode(enabled: Boolean) {
        _isBlackoutMode.value = enabled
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
                webRtcManager.setAutoNightVision(cfg.lowLightBoost)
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

    private fun observeBabyTelemetryBroadcast() {
        scope.launch {
            while (true) {
                delay(1200L)
                if (_isBabyStationArmed.value) {
                    val audio = cryDetector.telemetry.value
                    tvCastServer.broadcastToBabyViewers(
                        BabyPortalBroadcast(
                            type = "TELEMETRY",
                            motion = motionAnalyzer.motionLevel.value,
                            db = audio.decibelsDb,
                            label = audio.topLabel,
                            armed = true
                        )
                    )
                }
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
                            webRtcManager.startSession(
                                callbacks = createWebRtcCallbacks(callId, "web-baby", httpPort, isWebGuest = true),
                                isVideo = true,
                                startMicMuted = false,
                                bandwidthMode = currentId.bandwidthMode,
                                preferSpeaker = true
                            )
                            tvCastServer.sendToWebGuest(WebPortalPacket(type = "WEB_ACCEPTED"))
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
                val msg = packet.message
                val peerIp = msg.senderIp.takeIf { it.isNotBlank() && it != "0.0.0.0" } ?: packet.remoteHost
                val peerPort = msg.senderPort.takeIf { it > 0 } ?: SignalingEngine.SIGNALING_PORT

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
                        }
                    }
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
        webRtcManager.startSession(
            callbacks = createWebRtcCallbacks(callId, peerIp, peerPort),
            isVideo = true,
            startMicMuted = false, // Baby station streams nursery audio to parent
            bandwidthMode = currentIdentity.bandwidthMode,
            preferSpeaker = true // Speaker ON so parent's Push-to-Talk soothing voice plays out loud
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
                            callId = callId,
                            candidate = candidate.sdp,
                            sdpMid = candidate.sdpMid,
                            sdpMLineIndex = candidate.sdpMLineIndex
                        )
                    )
                }
            }

            override fun onPeerConnectionConnected() {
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
                        isUsingFrontCamera = true,
                        bandwidthMode = bw
                    )
                }
            }

            override fun onPeerConnectionDisconnected(reason: String) {
                Log.d(TAG, "WebRTC disconnected: $reason")
                scope.launch {
                    if (_callState.value is CallState.Active || _callState.value is CallState.Connecting) {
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
