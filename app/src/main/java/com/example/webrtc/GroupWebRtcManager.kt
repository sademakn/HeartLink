package com.example.webrtc

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.core.model.BandwidthMode
import com.example.core.model.VideoFilterMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.MediaStreamTrack
import org.webrtc.PeerConnection
import org.webrtc.RtpParameters
import org.webrtc.RtpReceiver
import org.webrtc.RtpSender
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoCapturer
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import java.util.concurrent.ConcurrentHashMap

/**
 * Multi-peer P2P Mesh WebRTC manager for serverless LAN Group Video & Voice calls.
 * Reuses the shared PeerConnectionFactory and EglBase from [LanWebRtcManager]
 * and shares one local AudioTrack + Camera/Screen VideoTrack across all remote participants.
 */
class GroupWebRtcManager(
    private val context: Context,
    private val baseManager: LanWebRtcManager
) {
    companion object {
        private const val TAG = "GroupWebRtcManager"
    }

    interface Callbacks {
        fun onPeerOffer(peerId: String, sdp: String)
        fun onPeerAnswer(peerId: String, sdp: String)
        fun onPeerIceCandidate(peerId: String, candidate: IceCandidate)
        fun onPeerConnected(peerId: String)
        fun onPeerDisconnected(peerId: String)
    }

    private data class PeerSession(
        val peerConnection: PeerConnection,
        var videoSender: RtpSender? = null,
        var hasRemoteDescription: Boolean = false,
        var pendingRenegotiation: Boolean = false,
        val pendingIce: MutableList<IceCandidate> = mutableListOf()
    )

    private val sessions = ConcurrentHashMap<String, PeerSession>()

    private var callbacks: Callbacks? = null
    private var localAudioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null

    private var cameraCapturer: VideoCapturer? = null
    private var cameraTextureHelper: SurfaceTextureHelper? = null
    private var cameraVideoSource: VideoSource? = null
    private var cameraVideoTrack: VideoTrack? = null
    private var videoProcessor: LanVideoProcessor? = null

    private var screenCapturer: LanScreenCapturer? = null
    private var screenTextureHelper: SurfaceTextureHelper? = null
    private var screenVideoSource: VideoSource? = null
    private var screenVideoTrack: VideoTrack? = null
    @Volatile
    var lastScreenShareError: String? = null
        private set

    private var currentBandwidthMode = BandwidthMode.BALANCED_480P
    private var isFrontCamera = true
    @Volatile
    private var isSessionActive = false
    @Volatile
    private var cameraPausedForScreenShare = false
    private var isSpeakerRouting = true
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _localVideoTrack = MutableStateFlow<VideoTrack?>(null)
    val localVideoTrack: StateFlow<VideoTrack?> = _localVideoTrack.asStateFlow()

    private val _remoteVideoTracks = MutableStateFlow<Map<String, VideoTrack?>>(emptyMap())
    val remoteVideoTracks: StateFlow<Map<String, VideoTrack?>> = _remoteVideoTracks.asStateFlow()

    private val _connectedPeerIds = MutableStateFlow<Set<String>>(emptySet())
    val connectedPeerIds: StateFlow<Set<String>> = _connectedPeerIds.asStateFlow()

    private val _isScreenSharing = MutableStateFlow(false)
    val isScreenSharing: StateFlow<Boolean> = _isScreenSharing.asStateFlow()

    fun startGroupSession(
        callbacks: Callbacks,
        isVideo: Boolean,
        startMicMuted: Boolean,
        bandwidthMode: BandwidthMode,
        preferSpeaker: Boolean = true
    ) {
        stopAll()
        val pcFactory = baseManager.getOrInitFactory() ?: return
        this.callbacks = callbacks
        this.currentBandwidthMode = bandwidthMode
        this.isSpeakerRouting = preferSpeaker
        this.isSessionActive = true
        baseManager.setAudioModeForCall(preferSpeaker)

        val audioConstraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googHighpassFilter", "true"))
        }
        val audioSource = pcFactory.createAudioSource(audioConstraints)
        localAudioSource = audioSource
        localAudioTrack = pcFactory.createAudioTrack("hearthlink_group_audio", audioSource).apply {
            setEnabled(!startMicMuted)
        }

        if (isVideo) {
            setupCamera(pcFactory, bandwidthMode)
        }
    }

    private fun setupCamera(pcFactory: org.webrtc.PeerConnectionFactory, bandwidthMode: BandwidthMode) {
        val enumerator = Camera2Enumerator(context)
        val names = enumerator.deviceNames
        val target = names.firstOrNull { enumerator.isFrontFacing(it) } ?: names.firstOrNull() ?: return
        isFrontCamera = enumerator.isFrontFacing(target)
        val capturer = enumerator.createCapturer(target, null) ?: return
        cameraCapturer = capturer
        val helper = SurfaceTextureHelper.create("HearthGroupCam", baseManager.eglBase.eglBaseContext)
        cameraTextureHelper = helper
        val source = pcFactory.createVideoSource(false)
        cameraVideoSource = source
        val processor = LanVideoProcessor(source.capturerObserver).apply {
            filterMode = baseManager.videoFilterMode.value
        }
        videoProcessor = processor
        capturer.initialize(helper, context.applicationContext, processor)
        runCatching {
            capturer.startCapture(bandwidthMode.width, bandwidthMode.height, bandwidthMode.fps)
        }.onFailure {
            Log.e(TAG, "Group camera startCapture failed: ${it.message}")
        }
        val track = pcFactory.createVideoTrack("hearthlink_group_cam", source).apply {
            setEnabled(true)
        }
        cameraVideoTrack = track
        _localVideoTrack.value = track
    }

    fun ensurePeerConnection(peerId: String, createOffer: Boolean) {
        if (!isSessionActive) return
        if (sessions.containsKey(peerId)) {
            if (createOffer) {
                sendOfferToPeer(peerId)
            }
            return
        }
        val pcFactory = baseManager.getOrInitFactory() ?: return
        val rtcConfig = PeerConnection.RTCConfiguration(emptyList()).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_ONCE
            iceTransportsType = PeerConnection.IceTransportsType.ALL
            tcpCandidatePolicy = PeerConnection.TcpCandidatePolicy.DISABLED
            bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
            rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE
            audioJitterBufferMaxPackets = 16
            audioJitterBufferFastAccelerate = true
        }

        val pc = pcFactory.createPeerConnection(rtcConfig, object : PeerConnection.Observer {
            override fun onIceCandidate(candidate: IceCandidate) {
                callbacks?.onPeerIceCandidate(peerId, candidate)
            }

            override fun onTrack(transceiver: RtpTransceiver?) {
                val track = transceiver?.receiver?.track()
                if (track is VideoTrack) {
                    _remoteVideoTracks.update { it + (peerId to track) }
                }
            }

            override fun onConnectionChange(newState: PeerConnection.PeerConnectionState) {
                when (newState) {
                    PeerConnection.PeerConnectionState.CONNECTED -> {
                        _connectedPeerIds.update { it + peerId }
                        mainHandler.post {
                            sessions[peerId]?.let { sess ->
                                applyBandwidthToSender(sess.peerConnection, sess.videoSender, currentBandwidthMode)
                            }
                        }
                        callbacks?.onPeerConnected(peerId)
                    }
                    PeerConnection.PeerConnectionState.FAILED,
                    PeerConnection.PeerConnectionState.CLOSED -> {
                        _connectedPeerIds.update { it - peerId }
                        callbacks?.onPeerDisconnected(peerId)
                    }
                    else -> Unit
                }
            }

            override fun onSignalingChange(state: PeerConnection.SignalingState?) {
                val sess = sessions[peerId]
                if (state == PeerConnection.SignalingState.STABLE &&
                    sess?.pendingRenegotiation == true &&
                    isSessionActive
                ) {
                    sess.pendingRenegotiation = false
                    mainHandler.post {
                        if (isSessionActive) sendOfferToPeer(peerId)
                    }
                }
            }
            override fun onIceConnectionChange(p0: PeerConnection.IceConnectionState?) {}
            override fun onIceConnectionReceivingChange(p0: Boolean) {}
            override fun onIceGatheringChange(p0: PeerConnection.IceGatheringState?) {}
            override fun onIceCandidatesRemoved(p0: Array<out IceCandidate>?) {}
            override fun onAddStream(p0: MediaStream?) {}
            override fun onRemoveStream(p0: MediaStream?) {}
            override fun onDataChannel(p0: DataChannel?) {}
            override fun onRenegotiationNeeded() {}
            override fun onAddTrack(p0: RtpReceiver?, p1: Array<out MediaStream>?) {}
        }) ?: return

        val streamIds = listOf("hearthlink_group")
        localAudioTrack?.let { pc.addTrack(it, streamIds) }
        val activeLocalVideo = _localVideoTrack.value
        val sender = activeLocalVideo?.let { pc.addTrack(it, streamIds) }
        val session = PeerSession(peerConnection = pc, videoSender = sender)
        sessions[peerId] = session
        applyBandwidthToSender(pc, sender, currentBandwidthMode)

        if (createOffer) {
            sendOfferToPeer(peerId)
        }
    }

    private fun requestGroupPeerRenegotiation(peerId: String, session: PeerSession) {
        if (!isSessionActive) return
        if (session.peerConnection.signalingState() == PeerConnection.SignalingState.STABLE) {
            session.pendingRenegotiation = false
            sendOfferToPeer(peerId)
        } else {
            session.pendingRenegotiation = true
        }
    }

    private fun sendOfferToPeer(peerId: String) {
        val session = sessions[peerId] ?: return
        val pc = session.peerConnection
        if (pc.signalingState() != PeerConnection.SignalingState.STABLE) {
            Log.w(TAG, "Deferring sendOfferToPeer($peerId) while signalingState=${pc.signalingState()}")
            session.pendingRenegotiation = true
            return
        }
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
        }
        pc.createOffer(object : SimpleSdpObserver() {
            override fun onCreateSuccess(desc: SessionDescription?) {
                desc ?: return
                val tunedSdp = SdpLatencyTuner.optimizeForLanLowLatency(
                    desc.description,
                    effectiveGroupTargetBitrateBps()
                )
                val tunedDesc = SessionDescription(desc.type, tunedSdp)
                pc.setLocalDescription(SimpleSdpObserver(), tunedDesc)
                callbacks?.onPeerOffer(peerId, tunedSdp)
            }
        }, constraints)
    }

    fun handleOfferFromPeer(peerId: String, sdp: String) {
        ensurePeerConnection(peerId, createOffer = false)
        val session = sessions[peerId] ?: return
        val tunedRemote = SdpLatencyTuner.optimizeForLanLowLatency(sdp, effectiveGroupTargetBitrateBps())
        val remoteDesc = SessionDescription(SessionDescription.Type.OFFER, tunedRemote)
        session.peerConnection.setRemoteDescription(object : SimpleSdpObserver() {
            override fun onSetSuccess() {
                session.hasRemoteDescription = true
                flushIce(session)
                val constraints = MediaConstraints().apply {
                    mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
                    mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
                }
                session.peerConnection.createAnswer(object : SimpleSdpObserver() {
                    override fun onCreateSuccess(desc: SessionDescription?) {
                        desc ?: return
                        val tunedAnswer = SdpLatencyTuner.optimizeForLanLowLatency(
                            desc.description,
                            effectiveGroupTargetBitrateBps()
                        )
                        val tunedDesc = SessionDescription(desc.type, tunedAnswer)
                        session.peerConnection.setLocalDescription(SimpleSdpObserver(), tunedDesc)
                        callbacks?.onPeerAnswer(peerId, tunedAnswer)
                    }
                }, constraints)
            }
        }, remoteDesc)
    }

    fun handleAnswerFromPeer(peerId: String, sdp: String) {
        val session = sessions[peerId] ?: return
        val tunedRemote = SdpLatencyTuner.optimizeForLanLowLatency(sdp, effectiveGroupTargetBitrateBps())
        val remoteDesc = SessionDescription(SessionDescription.Type.ANSWER, tunedRemote)
        session.peerConnection.setRemoteDescription(object : SimpleSdpObserver() {
            override fun onSetSuccess() {
                session.hasRemoteDescription = true
                flushIce(session)
            }
        }, remoteDesc)
    }

    fun addIceFromPeer(peerId: String, sdpMid: String?, sdpMLineIndex: Int, candidateStr: String) {
        val candidate = IceCandidate(sdpMid ?: "0", sdpMLineIndex, candidateStr)
        val session = sessions[peerId] ?: return
        if (!session.hasRemoteDescription) {
            session.pendingIce.add(candidate)
        } else {
            session.peerConnection.addIceCandidate(candidate)
        }
    }

    private fun flushIce(session: PeerSession) {
        session.pendingIce.forEach { session.peerConnection.addIceCandidate(it) }
        session.pendingIce.clear()
    }

    fun removePeer(peerId: String) {
        val session = sessions.remove(peerId)
        _remoteVideoTracks.update { it - peerId }
        _connectedPeerIds.update { it - peerId }
        runCatching { session?.peerConnection?.close() }
        if (session != null) {
            mainHandler.postDelayed({
                runCatching { session.peerConnection.dispose() }
            }, 350L)
        }
    }

    fun setMicMuted(muted: Boolean) {
        if (!isSessionActive) return
        runCatching { localAudioTrack?.setEnabled(!muted) }
    }

    fun setCameraEnabled(enabled: Boolean) {
        if (!isSessionActive) return
        runCatching {
            cameraVideoTrack?.setEnabled(enabled)
            if (!_isScreenSharing.value) {
                _localVideoTrack.value?.setEnabled(enabled)
            }
        }
    }

    fun switchCamera(onSwitched: (Boolean) -> Unit = {}) {
        if (!isSessionActive) return
        val capturer = cameraCapturer as? CameraVideoCapturer ?: return
        runCatching {
            capturer.switchCamera(object : CameraVideoCapturer.CameraSwitchHandler {
                override fun onCameraSwitchDone(isFront: Boolean) {
                    isFrontCamera = isFront
                    onSwitched(isFront)
                }
                override fun onCameraSwitchError(errorDescription: String?) {}
            })
        }
    }

    fun setSpeakerphoneOn(on: Boolean) {
        isSpeakerRouting = on
        baseManager.setAudioModeForCall(on)
    }

    fun setVideoFilterMode(mode: VideoFilterMode) {
        videoProcessor?.filterMode = mode
    }

    fun applyBandwidthMode(mode: BandwidthMode) {
        currentBandwidthMode = mode
        sessions.values.forEach { session ->
            applyBandwidthToSender(session.peerConnection, session.videoSender, mode)
        }
        runCatching {
            cameraCapturer?.changeCaptureFormat(mode.width, mode.height, mode.fps)
        }
    }

    private val screenShareLock = Any()
    private val screenShareGeneration = java.util.concurrent.atomic.AtomicLong(0L)

    private fun attachOrReplaceGroupVideoTrack(
        peerId: String,
        session: PeerSession,
        track: VideoTrack
    ): Boolean {
        val pc = session.peerConnection
        val existingSender = session.videoSender
        val senderValid = existingSender != null && runCatching {
            pc.senders.any { it == existingSender } && existingSender.id().isNotBlank()
        }.getOrDefault(false)

        if (senderValid && existingSender != null) {
            val transceiver = runCatching {
                pc.transceivers.firstOrNull { !it.isStopped && it.sender == existingSender }
            }.getOrNull()
            var dirChanged = false
            if (transceiver != null) {
                val dir = transceiver.direction
                if (dir != RtpTransceiver.RtpTransceiverDirection.SEND_RECV &&
                    dir != RtpTransceiver.RtpTransceiverDirection.SEND_ONLY
                ) {
                    runCatching {
                        transceiver.direction = RtpTransceiver.RtpTransceiverDirection.SEND_RECV
                        dirChanged = true
                    }
                }
            }
            val replaced = runCatching { existingSender.setTrack(track, false) }.getOrDefault(false)
            if (replaced) {
                if (dirChanged) {
                    requestGroupPeerRenegotiation(peerId, session)
                }
                return true
            }
        }

        val videoTransceiver = runCatching {
            pc.transceivers.firstOrNull {
                !it.isStopped && it.mediaType == MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO
            }
        }.getOrNull()
        if (videoTransceiver != null) {
            var dirChanged = false
            val dir = videoTransceiver.direction
            if (dir != RtpTransceiver.RtpTransceiverDirection.SEND_RECV &&
                dir != RtpTransceiver.RtpTransceiverDirection.SEND_ONLY
            ) {
                runCatching {
                    videoTransceiver.direction = RtpTransceiver.RtpTransceiverDirection.SEND_RECV
                    dirChanged = true
                }
            }
            val swapped = runCatching { videoTransceiver.sender.setTrack(track, false) }.getOrDefault(false)
            if (swapped) {
                session.videoSender = videoTransceiver.sender
                applyBandwidthToSender(pc, session.videoSender, currentBandwidthMode)
                if (dirChanged || !senderValid) {
                    requestGroupPeerRenegotiation(peerId, session)
                }
                return true
            }
        }

        if (existingSender != null) {
            runCatching { pc.removeTrack(existingSender) }
        }
        val streamIds = listOf("hearthlink_group")
        val addedSender = runCatching { pc.addTrack(track, streamIds) }.getOrNull()
            ?: runCatching {
                pc.addTransceiver(
                    track,
                    RtpTransceiver.RtpTransceiverInit(RtpTransceiver.RtpTransceiverDirection.SEND_RECV, streamIds)
                ).sender
            }.getOrNull()
        if (addedSender != null) {
            session.videoSender = addedSender
            applyBandwidthToSender(pc, addedSender, currentBandwidthMode)
            requestGroupPeerRenegotiation(peerId, session)
            return true
        }
        return false
    }

    fun startScreenShare(
        permissionData: Intent,
        onStoppedBySystem: () -> Unit
    ): Boolean = synchronized(screenShareLock) {
        lastScreenShareError = null
        if (!isSessionActive) {
            lastScreenShareError = "Group session is not active"
            return false
        }
        val pcFactory = baseManager.getOrInitFactory() ?: run {
            lastScreenShareError = "PeerConnectionFactory not initialized"
            return false
        }
        stopScreenShare(restoreCamera = false)

        val camCap = cameraCapturer
        if (camCap != null && !cameraPausedForScreenShare) {
            runCatching { camCap.stopCapture() }
            cameraPausedForScreenShare = true
        }

        val gen = screenShareGeneration.incrementAndGet()
        val (capW, capH) = computeScreenShareDimensions()
        val stopNotified = java.util.concurrent.atomic.AtomicBoolean(false)
        var helper: SurfaceTextureHelper? = null
        var source: VideoSource? = null
        var capturer: LanScreenCapturer? = null
        var createdTrack: VideoTrack? = null

        return runCatching {
            val texHelper = SurfaceTextureHelper.create("HearthGroupScreen", baseManager.eglBase.eglBaseContext)
                ?: throw IllegalStateException("SurfaceTextureHelper creation failed")
            helper = texHelper
            val vidSource = pcFactory.createVideoSource(true)
            source = vidSource
            val cap = LanScreenCapturer(
                context = context,
                permissionData = permissionData,
                onStoppedBySystem = {
                    if (screenShareGeneration.get() == gen && stopNotified.compareAndSet(false, true)) {
                        mainHandler.post { onStoppedBySystem() }
                    }
                }
            )
            capturer = cap
            cap.start(texHelper, vidSource.capturerObserver, capW, capH)
            val track = pcFactory.createVideoTrack("hearthlink_group_screen", vidSource).apply {
                setEnabled(true)
            }
            createdTrack = track

            var anyFailure = false
            sessions.forEach { (peerId, session) ->
                if (!attachOrReplaceGroupVideoTrack(peerId, session, track)) {
                    anyFailure = true
                }
            }
            if (sessions.isNotEmpty() && anyFailure && sessions.values.all { it.videoSender == null }) {
                throw IllegalStateException("Unable to bind group screen track to peer senders")
            }

            screenCapturer = cap
            screenTextureHelper = texHelper
            screenVideoSource = vidSource
            screenVideoTrack = track
            _localVideoTrack.value = track
            _isScreenSharing.value = true
            baseManager.setAudioModeForCall(isSpeakerRouting)
            true
        }.getOrElse { err ->
            lastScreenShareError = err.message ?: err.javaClass.simpleName
            Log.e(TAG, "Group screen share failed: ${err.message}", err)
            runCatching { capturer?.stop() }
            runCatching { createdTrack?.dispose() }
            runCatching { source?.dispose() }
            runCatching { helper?.dispose() }
            if (cameraPausedForScreenShare && isSessionActive) {
                runCatching {
                    cameraCapturer?.startCapture(
                        currentBandwidthMode.width,
                        currentBandwidthMode.height,
                        currentBandwidthMode.fps
                    )
                }
                cameraPausedForScreenShare = false
            }
            false
        }
    }

    fun stopScreenShare(restoreCamera: Boolean = true, immediateDispose: Boolean = false) = synchronized(screenShareLock) {
        screenShareGeneration.incrementAndGet()
        val hadScreen = _isScreenSharing.value || screenCapturer != null || screenVideoTrack != null
        _isScreenSharing.value = false

        val oldCapturer = screenCapturer
        val oldHelper = screenTextureHelper
        val oldTrack = screenVideoTrack
        val oldSource = screenVideoSource
        screenCapturer = null
        screenTextureHelper = null
        screenVideoTrack = null
        screenVideoSource = null

        // CRITICAL: Detach all peer senders and UI sinks BEFORE disposing the track/source
        if (hadScreen) {
            val camTrack = cameraVideoTrack
            val restore = restoreCamera && camTrack != null && isSessionActive
            if (restore && cameraPausedForScreenShare) {
                runCatching {
                    cameraCapturer?.startCapture(
                        currentBandwidthMode.width,
                        currentBandwidthMode.height,
                        currentBandwidthMode.fps
                    )
                }
                cameraPausedForScreenShare = false
            }
            _localVideoTrack.value = if (restore) camTrack else null
            sessions.forEach { (peerId, session) ->
                runCatching {
                    if (restore && camTrack != null) {
                        attachOrReplaceGroupVideoTrack(peerId, session, camTrack)
                    } else {
                        session.videoSender?.setTrack(null, false)
                    }
                }
            }
        } else if (restoreCamera && cameraPausedForScreenShare && isSessionActive) {
            runCatching {
                cameraCapturer?.startCapture(
                    currentBandwidthMode.width,
                    currentBandwidthMode.height,
                    currentBandwidthMode.fps
                )
            }
            cameraPausedForScreenShare = false
        }

        runCatching { oldCapturer?.stop() }
        if (immediateDispose) {
            runCatching { oldTrack?.dispose() }
            runCatching { oldSource?.dispose() }
            runCatching { oldHelper?.dispose() }
        } else if (oldHelper != null || oldTrack != null || oldSource != null) {
            mainHandler.postDelayed({
                runCatching { oldTrack?.dispose() }
                runCatching { oldSource?.dispose() }
                runCatching { oldHelper?.dispose() }
            }, 350L)
        }
        if (hadScreen && isSessionActive) {
            baseManager.setAudioModeForCall(isSpeakerRouting)
        }
    }

    fun stopAll() {
        isSessionActive = false
        cameraPausedForScreenShare = false
        _localVideoTrack.value = null
        _remoteVideoTracks.value = emptyMap()
        _connectedPeerIds.value = emptySet()
        stopScreenShare(restoreCamera = false, immediateDispose = false)

        val oldSessions = sessions.values.toList()
        sessions.clear()
        oldSessions.forEach { session ->
            runCatching { session.peerConnection.close() }
        }

        val oldCamCap = cameraCapturer
        val oldCamHelper = cameraTextureHelper
        val oldCamTrack = cameraVideoTrack
        val oldCamSource = cameraVideoSource
        val oldAudioTrack = localAudioTrack
        val oldAudioSource = localAudioSource

        cameraCapturer = null
        cameraTextureHelper = null
        cameraVideoTrack = null
        cameraVideoSource = null
        videoProcessor = null
        localAudioTrack = null
        localAudioSource = null

        runCatching { oldCamCap?.stopCapture() }
        baseManager.resetAudioMode()

        mainHandler.postDelayed({
            oldSessions.forEach { session ->
                runCatching { session.peerConnection.dispose() }
            }
            runCatching { oldCamCap?.dispose() }
            runCatching { oldCamTrack?.dispose() }
            runCatching { oldCamSource?.dispose() }
            runCatching { oldCamHelper?.dispose() }
            runCatching { oldAudioTrack?.dispose() }
            runCatching { oldAudioSource?.dispose() }
        }, 350L)
    }

    private fun effectiveGroupTargetBitrateBps(): Int {
        return if (_isScreenSharing.value) {
            maxOf(currentBandwidthMode.maxBitrateBps, 2_400_000)
        } else {
            (currentBandwidthMode.maxBitrateBps * 0.80).toInt().coerceAtLeast(250_000)
        }
    }

    private fun applyBandwidthToSender(pc: PeerConnection, sender: RtpSender?, mode: BandwidthMode) {
        sender ?: return
        val isScreen = _isScreenSharing.value
        val maxBps = if (isScreen) maxOf(mode.maxBitrateBps, 2_400_000) else (mode.maxBitrateBps * 0.80).toInt().coerceAtLeast(250_000)
        val minBps = (maxBps * 0.35).toInt().coerceAtLeast(150_000)
        val startBps = (maxBps * 0.85).toInt().coerceAtLeast(minBps)
        runCatching {
            val params = sender.parameters
            params.degradationPreference = if (isScreen) {
                RtpParameters.DegradationPreference.MAINTAIN_RESOLUTION
            } else {
                RtpParameters.DegradationPreference.MAINTAIN_FRAMERATE
            }
            params.encodings.forEach { encoding ->
                encoding.maxBitrateBps = maxBps
                encoding.minBitrateBps = minBps
                encoding.maxFramerate = if (isScreen) 24 else mode.fps
                encoding.scaleResolutionDownBy = if (mode == BandwidthMode.LOW_BANDWIDTH_AUDIO_PRIORITY && !isScreen) 2.0 else 1.0
                encoding.bitratePriority = 2.0
                encoding.networkPriority = 3
            }
            sender.parameters = params
            pc.setBitrate(minBps, startBps, maxBps)
        }
    }

    private fun computeScreenShareDimensions(): Pair<Int, Int> {
        return LanScreenCapturer.computeSafeDimensions(context)
    }

    private open class SimpleSdpObserver : SdpObserver {
        override fun onCreateSuccess(desc: SessionDescription?) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(error: String?) {
            Log.w(TAG, "Group SDP create failure: $error")
        }
        override fun onSetFailure(error: String?) {
            Log.w(TAG, "Group SDP set failure: $error")
        }
    }
}
