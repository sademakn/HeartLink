package com.example.webrtc

import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjection
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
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
import org.webrtc.PeerConnection
import org.webrtc.RtpReceiver
import org.webrtc.RtpSender
import org.webrtc.RtpTransceiver
import org.webrtc.ScreenCapturerAndroid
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

    private var screenCapturer: ScreenCapturerAndroid? = null
    private var screenTextureHelper: SurfaceTextureHelper? = null
    private var screenVideoSource: VideoSource? = null
    private var screenVideoTrack: VideoTrack? = null

    private var currentBandwidthMode = BandwidthMode.BALANCED_480P
    private var isFrontCamera = true
    @Volatile
    private var isSessionActive = false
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

            override fun onSignalingChange(p0: PeerConnection.SignalingState?) {}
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

    private fun sendOfferToPeer(peerId: String) {
        val pc = sessions[peerId]?.peerConnection ?: return
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
        }
        pc.createOffer(object : SimpleSdpObserver() {
            override fun onCreateSuccess(desc: SessionDescription?) {
                desc ?: return
                pc.setLocalDescription(SimpleSdpObserver(), desc)
                callbacks?.onPeerOffer(peerId, desc.description)
            }
        }, constraints)
    }

    fun handleOfferFromPeer(peerId: String, sdp: String) {
        ensurePeerConnection(peerId, createOffer = false)
        val session = sessions[peerId] ?: return
        val remoteDesc = SessionDescription(SessionDescription.Type.OFFER, sdp)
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
                        session.peerConnection.setLocalDescription(SimpleSdpObserver(), desc)
                        callbacks?.onPeerAnswer(peerId, desc.description)
                    }
                }, constraints)
            }
        }, remoteDesc)
    }

    fun handleAnswerFromPeer(peerId: String, sdp: String) {
        val session = sessions[peerId] ?: return
        val remoteDesc = SessionDescription(SessionDescription.Type.ANSWER, sdp)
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
        runCatching { session?.peerConnection?.dispose() }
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

    fun startScreenShare(
        permissionData: Intent,
        onStoppedBySystem: () -> Unit
    ): Boolean = synchronized(screenShareLock) {
        if (!isSessionActive) return false
        val pcFactory = baseManager.getOrInitFactory() ?: return false
        stopScreenShare(restoreCamera = false)

        val (capW, capH) = computeScreenShareDimensions()
        val stopNotified = java.util.concurrent.atomic.AtomicBoolean(false)
        var helper: SurfaceTextureHelper? = null
        var source: VideoSource? = null
        var capturer: ScreenCapturerAndroid? = null

        return runCatching {
            val texHelper = SurfaceTextureHelper.create("HearthGroupScreen", baseManager.eglBase.eglBaseContext)
            helper = texHelper
            val vidSource = pcFactory.createVideoSource(true)
            source = vidSource
            val cap = ScreenCapturerAndroid(
                permissionData,
                object : MediaProjection.Callback() {
                    override fun onStop() {
                        if (stopNotified.compareAndSet(false, true)) {
                            onStoppedBySystem()
                        }
                    }
                }
            )
            capturer = cap
            cap.initialize(texHelper, context.applicationContext, vidSource.capturerObserver)
            cap.startCapture(capW, capH, 15)
            val track = pcFactory.createVideoTrack("hearthlink_group_screen", vidSource).apply {
                setEnabled(true)
            }
            screenCapturer = cap
            screenTextureHelper = texHelper
            screenVideoSource = vidSource
            screenVideoTrack = track

            sessions.forEach { (peerId, session) ->
                val sender = session.videoSender
                if (sender != null) {
                    sender.setTrack(track, false)
                } else {
                    session.videoSender = session.peerConnection.addTrack(track, listOf("hearthlink_group"))
                    applyBandwidthToSender(session.peerConnection, session.videoSender, currentBandwidthMode)
                    sendOfferToPeer(peerId)
                }
            }
            _localVideoTrack.value = track
            _isScreenSharing.value = true
            baseManager.setAudioModeForCall(isSpeakerRouting)
            true
        }.getOrElse { err ->
            Log.e(TAG, "Group screen share failed: ${err.message}", err)
            runCatching { capturer?.stopCapture() }
            runCatching { capturer?.dispose() }
            runCatching { helper?.dispose() }
            runCatching { source?.dispose() }
            false
        }
    }

    fun stopScreenShare(restoreCamera: Boolean = true, immediateDispose: Boolean = false) = synchronized(screenShareLock) {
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
            _localVideoTrack.value = if (restore) camTrack else null
            sessions.values.forEach { session ->
                runCatching {
                    if (restore) {
                        session.videoSender?.setTrack(camTrack, false)
                    } else {
                        session.videoSender?.setTrack(null, false)
                    }
                }
            }
        }

        runCatching { oldCapturer?.stopCapture() }
        runCatching { oldCapturer?.dispose() }
        if (immediateDispose) {
            runCatching { oldHelper?.dispose() }
            runCatching { oldTrack?.dispose() }
            runCatching { oldSource?.dispose() }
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
        stopScreenShare(restoreCamera = false, immediateDispose = true)
        _localVideoTrack.value = null
        _remoteVideoTracks.value = emptyMap()
        _connectedPeerIds.value = emptySet()

        sessions.values.forEach { session ->
            runCatching { session.peerConnection.close() }
            runCatching { session.peerConnection.dispose() }
        }
        sessions.clear()

        runCatching { cameraCapturer?.stopCapture() }
        runCatching { cameraCapturer?.dispose() }
        cameraCapturer = null
        runCatching { cameraTextureHelper?.dispose() }
        cameraTextureHelper = null
        runCatching { cameraVideoTrack?.dispose() }
        cameraVideoTrack = null
        runCatching { cameraVideoSource?.dispose() }
        cameraVideoSource = null
        videoProcessor = null

        runCatching { localAudioTrack?.dispose() }
        localAudioTrack = null
        runCatching { localAudioSource?.dispose() }
        localAudioSource = null

        baseManager.resetAudioMode()
    }

    private fun applyBandwidthToSender(pc: PeerConnection, sender: RtpSender?, mode: BandwidthMode) {
        sender ?: return
        runCatching {
            val params = sender.parameters
            params.encodings.forEach { encoding ->
                encoding.maxBitrateBps = (mode.maxBitrateBps * 0.75).toInt().coerceAtLeast(150_000)
                encoding.minBitrateBps = 80_000
                encoding.maxFramerate = mode.fps
                encoding.scaleResolutionDownBy = if (mode == BandwidthMode.LOW_BANDWIDTH_AUDIO_PRIORITY) 2.0 else 1.0
            }
            sender.parameters = params
            pc.setBitrate(60_000, (mode.maxBitrateBps * 0.55).toInt(), mode.maxBitrateBps)
        }
    }

    private fun computeScreenShareDimensions(): Pair<Int, Int> {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val rawW: Int
        val rawH: Int
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.maximumWindowMetrics.bounds
            rawW = bounds.width().coerceAtLeast(320)
            rawH = bounds.height().coerceAtLeast(480)
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay?.getRealMetrics(dm)
            rawW = dm.widthPixels.coerceAtLeast(320)
            rawH = dm.heightPixels.coerceAtLeast(480)
        }
        return baseManager.alignScreenShareDimensions(rawW, rawH)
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
