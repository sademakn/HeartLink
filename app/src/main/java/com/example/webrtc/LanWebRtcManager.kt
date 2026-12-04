package com.example.webrtc

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.projection.MediaProjection
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import com.example.core.model.BandwidthMode
import com.example.core.model.VideoFilterMode
import com.example.network.tv.TvSignalingPacket
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraEnumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.MediaStreamTrack
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.RtpSender
import org.webrtc.RtpTransceiver
import org.webrtc.ScreenCapturerAndroid
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoCapturer
import org.webrtc.VideoFrame
import org.webrtc.VideoSink
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import org.webrtc.audio.JavaAudioDeviceModule

class LanWebRtcManager(
    private val context: Context
) {
    companion object {
        private const val TAG = "LanWebRtcManager"

        internal fun alignScreenShareDimensions(rawW: Int, rawH: Int, maxSide: Float = 960f): Pair<Int, Int> {
            val safeW = rawW.coerceAtLeast(320)
            val safeH = rawH.coerceAtLeast(320)
            val scale = minOf(1f, maxSide / maxOf(safeW, safeH).toFloat())
            // Align to 16px macroblock boundaries to avoid MediaCodec hardware encoder crashes
            val alignedW = (((safeW * scale).toInt() + 8) and 15.inv()).coerceAtLeast(320)
            val alignedH = (((safeH * scale).toInt() + 8) and 15.inv()).coerceAtLeast(320)
            return alignedW to alignedH
        }
    }

    interface Callbacks {
        fun onLocalOffer(sdp: String)
        fun onLocalAnswer(sdp: String)
        fun onLocalIceCandidate(candidate: IceCandidate)
        fun onPeerConnectionConnected()
        fun onPeerConnectionDisconnected(reason: String)
        fun onTvOffer(packet: TvSignalingPacket)
        fun onTvIceCandidate(packet: TvSignalingPacket)
    }

    private var eglInitialized = false
    val eglBase: EglBase by lazy {
        eglInitialized = true
        EglBase.create()
    }
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private var factory: PeerConnectionFactory? = null
    private var peerConnection: PeerConnection? = null
    private var videoCapturer: VideoCapturer? = null
    private var surfaceTextureHelper: SurfaceTextureHelper? = null
    private var localVideoSource: VideoSource? = null
    private var cameraVideoTrack: VideoTrack? = null
    private var localAudioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null
    private var localVideoSender: RtpSender? = null
    private var isSpeakerRouting: Boolean = true
    private var audioFocusRequest: AudioFocusRequest? = null
    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { /* Keep WebRTC audio active even on transient focus ducks */ }

    private var screenCapturer: ScreenCapturerAndroid? = null
    private var screenTextureHelper: SurfaceTextureHelper? = null
    private var screenVideoSource: VideoSource? = null
    private var screenVideoTrack: VideoTrack? = null

    private val _localVideoTrack = MutableStateFlow<VideoTrack?>(null)
    val localVideoTrack: StateFlow<VideoTrack?> = _localVideoTrack.asStateFlow()

    private val _remoteVideoTrack = MutableStateFlow<VideoTrack?>(null)
    val remoteVideoTrack: StateFlow<VideoTrack?> = _remoteVideoTrack.asStateFlow()

    private val _isScreenSharing = MutableStateFlow(false)
    val isScreenSharing: StateFlow<Boolean> = _isScreenSharing.asStateFlow()

    private val _videoFilterMode = MutableStateFlow(VideoFilterMode.NATURAL)
    val videoFilterMode: StateFlow<VideoFilterMode> = _videoFilterMode.asStateFlow()

    private var autoNightVisionEnabled: Boolean = true
    private var videoProcessor: LanVideoProcessor? = null

    // Dedicated PeerConnection & VideoSource for forwarding remote video to Smart TV browser (receive-only, no audio)
    private var tvPeerConnection: PeerConnection? = null
    private var tvVideoSource: VideoSource? = null
    private var tvVideoTrack: VideoTrack? = null
    private var tvForwardSink: VideoSink? = null

    private var callbacks: Callbacks? = null
    private var isFrontCamera = true
    private var currentBandwidthMode = BandwidthMode.BALANCED_480P
    private val pendingRemoteIce = mutableListOf<IceCandidate>()
    private var hasRemoteDescription = false
    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile
    private var isSessionDisposed = true

    fun initializeFactory() {
        if (factory != null) return

        val initOptions = PeerConnectionFactory.InitializationOptions.builder(context.applicationContext)
            .setEnableInternalTracer(false)
            .createInitializationOptions()
        PeerConnectionFactory.initialize(initOptions)

        val audioModule = JavaAudioDeviceModule.builder(context.applicationContext)
            .setUseHardwareAcousticEchoCanceler(true)
            .setUseHardwareNoiseSuppressor(true)
            .createAudioDeviceModule()

        factory = PeerConnectionFactory.builder()
            .setAudioDeviceModule(audioModule)
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(eglBase.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(eglBase.eglBaseContext))
            .createPeerConnectionFactory()

        audioModule.release()
    }

    fun getOrInitFactory(): PeerConnectionFactory? {
        initializeFactory()
        return factory
    }

    fun setAudioModeForCall(preferSpeaker: Boolean) {
        isSpeakerRouting = preferSpeaker
        requestCallAudioFocus()
        configureAudioRouting(preferSpeaker)
    }

    fun resetAudioMode() {
        abandonCallAudioFocus()
        runCatching {
            audioManager.isSpeakerphoneOn = false
            audioManager.mode = AudioManager.MODE_NORMAL
        }
    }

    fun startSession(
        callbacks: Callbacks,
        isVideo: Boolean,
        startMicMuted: Boolean,
        bandwidthMode: BandwidthMode,
        preferSpeaker: Boolean = true
    ) {
        initializeFactory()
        this.callbacks = callbacks
        this.currentBandwidthMode = bandwidthMode
        this.isSpeakerRouting = preferSpeaker
        this.hasRemoteDescription = false
        this.isSessionDisposed = false
        this.pendingRemoteIce.clear()

        requestCallAudioFocus()
        configureAudioRouting(preferSpeaker)

        val rtcConfig = PeerConnection.RTCConfiguration(emptyList()).apply {
            // 100% LAN-only: zero external STUN/TURN servers
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_ONCE
            iceTransportsType = PeerConnection.IceTransportsType.ALL
        }

        val pcFactory = factory ?: return
        peerConnection = pcFactory.createPeerConnection(rtcConfig, object : PeerConnection.Observer {
            override fun onIceCandidate(candidate: IceCandidate) {
                callbacks.onLocalIceCandidate(candidate)
            }

            override fun onTrack(transceiver: RtpTransceiver?) {
                val track = transceiver?.receiver?.track()
                if (track is VideoTrack) {
                    _remoteVideoTrack.value = track
                    attachTvForwarderIfActive(track)
                }
            }

            override fun onConnectionChange(newState: PeerConnection.PeerConnectionState) {
                Log.d(TAG, "PeerConnection state: $newState")
                when (newState) {
                    PeerConnection.PeerConnectionState.CONNECTED -> callbacks.onPeerConnectionConnected()
                    PeerConnection.PeerConnectionState.FAILED,
                    PeerConnection.PeerConnectionState.DISCONNECTED,
                    PeerConnection.PeerConnectionState.CLOSED -> {
                        callbacks.onPeerConnectionDisconnected(newState.name)
                    }
                    else -> Unit
                }
            }

            override fun onSignalingChange(state: PeerConnection.SignalingState?) {}
            override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {}
            override fun onIceConnectionReceivingChange(receiving: Boolean) {}
            override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) {}
            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}
            override fun onAddStream(stream: MediaStream?) {}
            override fun onRemoveStream(stream: MediaStream?) {}
            override fun onDataChannel(dc: DataChannel?) {}
            override fun onRenegotiationNeeded() {}
            override fun onAddTrack(receiver: RtpReceiver?, mediaStreams: Array<out MediaStream>?) {}
        })

        val streamIds = listOf("hearthlink_lan")

        // Audio Track with hardware AEC & Noise Suppression constraints
        val audioConstraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googHighpassFilter", "true"))
        }
        val audioSource = pcFactory.createAudioSource(audioConstraints)
        localAudioSource = audioSource
        val audioTrack: AudioTrack = pcFactory.createAudioTrack("hearthlink_audio", audioSource).apply {
            setEnabled(!startMicMuted)
        }
        localAudioTrack = audioTrack
        peerConnection?.addTrack(audioTrack, streamIds)

        // Video Track (optional for audio-only calls)
        if (isVideo) {
            setupLocalCameraTrack(pcFactory, streamIds, bandwidthMode)
        }
    }

    private fun setupLocalCameraTrack(
        pcFactory: PeerConnectionFactory,
        streamIds: List<String>,
        bandwidthMode: BandwidthMode
    ) {
        val enumerator: CameraEnumerator = Camera2Enumerator(context)
        val deviceNames = enumerator.deviceNames
        val targetName = deviceNames.firstOrNull { enumerator.isFrontFacing(it) }
            ?: deviceNames.firstOrNull()
        if (targetName == null) {
            Log.w(TAG, "No camera found on device; continuing audio-only")
            return
        }
        isFrontCamera = enumerator.isFrontFacing(targetName)

        val capturer = enumerator.createCapturer(targetName, null) ?: return
        videoCapturer = capturer
        val textureHelper = SurfaceTextureHelper.create("HearthWebRtcCapture", eglBase.eglBaseContext)
        surfaceTextureHelper = textureHelper

        val videoSource = pcFactory.createVideoSource(capturer.isScreencast)
        localVideoSource = videoSource
        val processor = LanVideoProcessor(videoSource.capturerObserver).apply {
            filterMode = _videoFilterMode.value
            autoNightVision = autoNightVisionEnabled
        }
        videoProcessor = processor
        capturer.initialize(textureHelper, context.applicationContext, processor)
        runCatching {
            capturer.startCapture(bandwidthMode.width, bandwidthMode.height, bandwidthMode.fps)
        }.onFailure {
            Log.e(TAG, "Camera startCapture failed: ${it.message}")
        }

        val track = pcFactory.createVideoTrack("hearthlink_video", videoSource).apply {
            setEnabled(true)
        }
        cameraVideoTrack = track
        _localVideoTrack.value = track
        localVideoSender = peerConnection?.addTrack(track, streamIds)
        applyBandwidthParameters(bandwidthMode)
    }

    fun applyBandwidthParameters(mode: BandwidthMode) {
        currentBandwidthMode = mode
        val sender = localVideoSender ?: return
        runCatching {
            val params = sender.parameters
            params.encodings.forEach { encoding ->
                encoding.maxBitrateBps = mode.maxBitrateBps
                encoding.minBitrateBps = if (mode == BandwidthMode.LOW_BANDWIDTH_AUDIO_PRIORITY) 60_000 else 180_000
                encoding.maxFramerate = mode.fps
                encoding.scaleResolutionDownBy = if (mode == BandwidthMode.LOW_BANDWIDTH_AUDIO_PRIORITY) 2.0 else 1.0
            }
            sender.parameters = params
            peerConnection?.setBitrate(
                60_000,
                (mode.maxBitrateBps * 0.7).toInt(),
                mode.maxBitrateBps
            )
        }
        runCatching {
            videoCapturer?.changeCaptureFormat(mode.width, mode.height, mode.fps)
        }
    }

    fun createAndSendOffer() {
        val pc = peerConnection ?: return
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
        }
        pc.createOffer(object : SimpleSdpObserver() {
            override fun onCreateSuccess(desc: SessionDescription?) {
                desc ?: return
                pc.setLocalDescription(SimpleSdpObserver(), desc)
                callbacks?.onLocalOffer(desc.description)
            }
        }, constraints)
    }

    fun handleRemoteOffer(sdp: String) {
        val pc = peerConnection ?: return
        val remoteDesc = SessionDescription(SessionDescription.Type.OFFER, sdp)
        pc.setRemoteDescription(object : SimpleSdpObserver() {
            override fun onSetSuccess() {
                hasRemoteDescription = true
                flushPendingIce()
                val constraints = MediaConstraints().apply {
                    mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
                    mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
                }
                pc.createAnswer(object : SimpleSdpObserver() {
                    override fun onCreateSuccess(desc: SessionDescription?) {
                        desc ?: return
                        pc.setLocalDescription(SimpleSdpObserver(), desc)
                        callbacks?.onLocalAnswer(desc.description)
                    }
                }, constraints)
            }
        }, remoteDesc)
    }

    fun handleRemoteAnswer(sdp: String) {
        val pc = peerConnection ?: return
        val remoteDesc = SessionDescription(SessionDescription.Type.ANSWER, sdp)
        pc.setRemoteDescription(object : SimpleSdpObserver() {
            override fun onSetSuccess() {
                hasRemoteDescription = true
                flushPendingIce()
            }
        }, remoteDesc)
    }

    fun addRemoteIceCandidate(sdpMid: String?, sdpMLineIndex: Int, candidateStr: String) {
        val candidate = IceCandidate(sdpMid ?: "0", sdpMLineIndex, candidateStr)
        if (!hasRemoteDescription) {
            pendingRemoteIce.add(candidate)
        } else {
            peerConnection?.addIceCandidate(candidate)
        }
    }

    private fun flushPendingIce() {
        val pc = peerConnection ?: return
        pendingRemoteIce.forEach { pc.addIceCandidate(it) }
        pendingRemoteIce.clear()
    }

    fun setMicMuted(muted: Boolean) {
        if (isSessionDisposed) return
        runCatching {
            localAudioTrack?.setEnabled(!muted)
            peerConnection?.senders?.forEach { sender ->
                val track = sender.track()
                if (track is AudioTrack) {
                    track.setEnabled(!muted)
                }
            }
        }
    }

    fun setCameraEnabled(enabled: Boolean) {
        if (isSessionDisposed) return
        runCatching {
            cameraVideoTrack?.setEnabled(enabled)
            if (!_isScreenSharing.value) {
                _localVideoTrack.value?.setEnabled(enabled)
            }
        }
    }

    private val screenShareLock = Any()

    fun startScreenShare(
        permissionData: Intent,
        onStoppedBySystem: () -> Unit
    ): Boolean = synchronized(screenShareLock) {
        val pc = peerConnection ?: return false
        val pcFactory = factory ?: return false
        stopScreenShare(restoreCamera = false)

        val (capW, capH) = computeScreenShareDimensions()
        val stopNotified = java.util.concurrent.atomic.AtomicBoolean(false)
        var helper: SurfaceTextureHelper? = null
        var source: VideoSource? = null
        var capturer: ScreenCapturerAndroid? = null

        return runCatching {
            val texHelper = SurfaceTextureHelper.create("HearthScreenCapture", eglBase.eglBaseContext)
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
            val track = pcFactory.createVideoTrack("hearthlink_screen", vidSource).apply {
                setEnabled(true)
            }
            screenCapturer = cap
            screenTextureHelper = texHelper
            screenVideoSource = vidSource
            screenVideoTrack = track

            val existingSender = localVideoSender
            if (existingSender != null) {
                existingSender.setTrack(track, false)
            } else {
                localVideoSender = pc.addTrack(track, listOf("hearthlink_lan"))
                applyBandwidthParameters(currentBandwidthMode)
                createAndSendOffer()
            }
            _localVideoTrack.value = track
            _isScreenSharing.value = true
            // Preserve & re-assert voice call audio focus & routing after MediaProjection activation
            requestCallAudioFocus()
            configureAudioRouting(isSpeakerRouting)
            true
        }.getOrElse { err ->
            Log.e(TAG, "Failed starting screen share: ${err.message}", err)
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

        // CRITICAL: Detach RtpSender and UI sinks BEFORE disposing the VideoTrack / VideoSource
        if (hadScreen) {
            val camTrack = cameraVideoTrack
            if (restoreCamera && camTrack != null && !isSessionDisposed) {
                _localVideoTrack.value = camTrack
                runCatching { localVideoSender?.setTrack(camTrack, false) }
            } else {
                _localVideoTrack.value = null
                runCatching { localVideoSender?.setTrack(null, false) }
            }
        }

        runCatching { oldCapturer?.stopCapture() }
        runCatching { oldCapturer?.dispose() }
        if (immediateDispose) {
            runCatching { oldHelper?.dispose() }
            runCatching { oldTrack?.dispose() }
            runCatching { oldSource?.dispose() }
        } else if (oldHelper != null || oldTrack != null || oldSource != null) {
            // Defer track/source/helper disposal past Compose frame & SurfaceTextureHelper tail
            mainHandler.postDelayed({
                runCatching { oldTrack?.dispose() }
                runCatching { oldSource?.dispose() }
                runCatching { oldHelper?.dispose() }
            }, 350L)
        }
        if (hadScreen && !isSessionDisposed) {
            configureAudioRouting(isSpeakerRouting)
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
        return alignScreenShareDimensions(rawW, rawH)
    }

    internal fun alignScreenShareDimensions(rawW: Int, rawH: Int, maxSide: Float = 960f): Pair<Int, Int> =
        LanWebRtcManager.alignScreenShareDimensions(rawW, rawH, maxSide)

    fun switchCamera(onSwitched: (Boolean) -> Unit = {}) {
        if (isSessionDisposed) return
        val capturer = videoCapturer as? CameraVideoCapturer ?: return
        runCatching {
            capturer.switchCamera(object : CameraVideoCapturer.CameraSwitchHandler {
                override fun onCameraSwitchDone(isFront: Boolean) {
                    isFrontCamera = isFront
                    onSwitched(isFront)
                }

                override fun onCameraSwitchError(errorDescription: String?) {
                    Log.w(TAG, "Switch camera failed: $errorDescription")
                }
            })
        }
    }

    fun setSpeakerphoneOn(on: Boolean) {
        isSpeakerRouting = on
        configureAudioRouting(on)
    }

    fun setVideoFilterMode(mode: VideoFilterMode) {
        _videoFilterMode.value = mode
        videoProcessor?.filterMode = mode
    }

    fun setAutoNightVision(enabled: Boolean) {
        autoNightVisionEnabled = enabled
        videoProcessor?.autoNightVision = enabled
    }

    fun captureRemoteSnapshot(onResult: (Boolean, String?) -> Unit) {
        VideoSnapshotHelper.captureOneFrame(context, _remoteVideoTrack.value, onResult)
    }

    @Suppress("DEPRECATION")
    private fun requestCallAudioFocus() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val existing = audioFocusRequest
                if (existing != null) {
                    audioManager.requestAudioFocus(existing)
                } else {
                    val attrs = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                    val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                        .setAudioAttributes(attrs)
                        .setOnAudioFocusChangeListener(audioFocusListener)
                        .setAcceptsDelayedFocusGain(false)
                        .build()
                    audioFocusRequest = req
                    audioManager.requestAudioFocus(req)
                }
            } else {
                audioManager.requestAudioFocus(
                    audioFocusListener,
                    AudioManager.STREAM_VOICE_CALL,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
                )
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun abandonCallAudioFocus() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
                audioFocusRequest = null
            } else {
                audioManager.abandonAudioFocus(audioFocusListener)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun configureAudioRouting(speakerOn: Boolean) {
        runCatching {
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            audioManager.isSpeakerphoneOn = speakerOn
        }
    }

    // --- Smart TV Browser Receive-Only Video Relay ---
    fun startTvVideoRelay() {
        val pcFactory = factory ?: return
        stopTvVideoRelay()

        val rtcConfig = PeerConnection.RTCConfiguration(emptyList()).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
        }

        tvPeerConnection = pcFactory.createPeerConnection(rtcConfig, object : PeerConnection.Observer {
            override fun onIceCandidate(candidate: IceCandidate) {
                callbacks?.onTvIceCandidate(
                    TvSignalingPacket(
                        type = "ICE_CANDIDATE",
                        candidate = candidate.sdp,
                        sdpMid = candidate.sdpMid,
                        sdpMLineIndex = candidate.sdpMLineIndex
                    )
                )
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
        })

        val relaySource = pcFactory.createVideoSource(false)
        tvVideoSource = relaySource
        val relayTrack = pcFactory.createVideoTrack("hearthlink_tv_video", relaySource)
        tvVideoTrack = relayTrack
        tvPeerConnection?.addTrack(relayTrack, listOf("hearthlink_tv_stream"))

        _remoteVideoTrack.value?.let { attachTvForwarderIfActive(it) }

        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "false"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "false"))
        }
        tvPeerConnection?.createOffer(object : SimpleSdpObserver() {
            override fun onCreateSuccess(desc: SessionDescription?) {
                desc ?: return
                tvPeerConnection?.setLocalDescription(SimpleSdpObserver(), desc)
                callbacks?.onTvOffer(TvSignalingPacket(type = "SDP_OFFER", sdp = desc.description))
            }
        }, constraints)
    }

    private fun attachTvForwarderIfActive(remoteTrack: VideoTrack) {
        val source = tvVideoSource ?: return
        tvForwardSink?.let { runCatching { remoteTrack.removeSink(it) } }
        val sink = VideoSink { frame: VideoFrame ->
            runCatching { source.capturerObserver.onFrameCaptured(frame) }
        }
        tvForwardSink = sink
        runCatching { remoteTrack.addSink(sink) }
    }

    fun handleTvAnswer(sdp: String) {
        runCatching {
            tvPeerConnection?.setRemoteDescription(
                SimpleSdpObserver(),
                SessionDescription(SessionDescription.Type.ANSWER, sdp)
            )
        }
    }

    fun handleTvIceCandidate(pkt: TvSignalingPacket) {
        val cand = pkt.candidate ?: return
        runCatching {
            tvPeerConnection?.addIceCandidate(
                IceCandidate(pkt.sdpMid ?: "0", pkt.sdpMLineIndex ?: 0, cand)
            )
        }
    }

    fun stopTvVideoRelay() {
        tvForwardSink?.let { sink ->
            _remoteVideoTrack.value?.let { runCatching { it.removeSink(sink) } }
        }
        tvForwardSink = null
        runCatching { tvPeerConnection?.close() }
        tvPeerConnection = null
        runCatching { tvVideoTrack?.dispose() }
        tvVideoTrack = null
        runCatching { tvVideoSource?.dispose() }
        tvVideoSource = null
    }

    fun stopSession() {
        isSessionDisposed = true
        stopScreenShare(restoreCamera = false, immediateDispose = true)
        stopTvVideoRelay()
        _localVideoTrack.value = null
        _remoteVideoTrack.value = null
        cameraVideoTrack = null
        runCatching { videoCapturer?.stopCapture() }
        runCatching { videoCapturer?.dispose() }
        videoCapturer = null
        runCatching { surfaceTextureHelper?.dispose() }
        surfaceTextureHelper = null
        runCatching { localVideoSource?.dispose() }
        localVideoSource = null
        runCatching { localAudioTrack?.dispose() }
        localAudioTrack = null
        runCatching { localAudioSource?.dispose() }
        localAudioSource = null
        videoProcessor = null
        runCatching { peerConnection?.close() }
        runCatching { peerConnection?.dispose() }
        peerConnection = null
        localVideoSender = null
        resetAudioMode()
    }

    fun release() {
        stopSession()
        runCatching { factory?.dispose() }
        factory = null
        if (eglInitialized) {
            runCatching { eglBase.release() }
        }
    }

    private open class SimpleSdpObserver : SdpObserver {
        override fun onCreateSuccess(desc: SessionDescription?) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(error: String?) {
            Log.w(TAG, "SDP create failure: $error")
        }
        override fun onSetFailure(error: String?) {
            Log.w(TAG, "SDP set failure: $error")
        }
    }
}
