package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import com.example.ui.icons.Chat
import com.example.ui.icons.VolumeUp
import com.example.ui.icons.AutoFixHigh
import com.example.ui.icons.Brightness2
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Share
import com.example.ui.icons.CallEnd
import com.example.ui.icons.Cameraswitch
import com.example.ui.icons.Cast
import com.example.ui.icons.CastConnected
import com.example.ui.icons.ContentCopy
import com.example.ui.icons.EmojiEmotions
import com.example.ui.icons.LockOpen
import com.example.ui.icons.Mic
import com.example.ui.icons.MicOff
import com.example.ui.icons.MusicNote
import com.example.ui.icons.OpenInNew
import com.example.ui.icons.PanTool
import com.example.ui.icons.PersonAdd
import com.example.ui.icons.PhoneInTalk
import com.example.ui.icons.PhotoCamera
import com.example.ui.icons.PictureInPictureAlt
import com.example.ui.icons.PresentToAll
import com.example.ui.icons.Speed
import com.example.ui.icons.StopScreenShare
import com.example.ui.icons.SwapVert
import com.example.ui.icons.VerticalSplit
import com.example.ui.icons.Videocam
import com.example.ui.icons.VideocamOff
import com.example.ui.icons.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.core.model.BandwidthMode
import com.example.core.model.CallReactionUi
import com.example.core.model.CallState
import com.example.core.model.DeviceRole
import com.example.core.model.InCallChatBubble
import com.example.core.model.LullabyMode
import com.example.core.model.PeerDevice
import com.example.core.model.VideoFilterMode
import com.example.network.discovery.NetworkUtils
import com.example.ui.components.LiquidGlassSurface
import com.example.ui.components.MonogramGlassAvatar
import com.example.ui.components.PulseStatusDot
import com.example.ui.components.WebRtcVideoView
import com.example.ui.components.copyToClipboard
import com.example.ui.components.liquidSpecularBorder
import com.example.ui.components.shareText
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.StatusCryAlert
import com.example.ui.theme.StatusOnline
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.webrtc.EglBase
import org.webrtc.VideoTrack
import kotlin.math.roundToInt

@Composable
fun ActiveCallScreen(
    callState: CallState,
    localName: String,
    localVideoTrack: VideoTrack?,
    remoteVideoTrack: VideoTrack?,
    groupRemoteTracks: Map<String, VideoTrack?>,
    availablePeers: List<PeerDevice>,
    callReactions: List<CallReactionUi>,
    inCallChatMessages: List<InCallChatBubble>,
    eglBase: EglBase,
    isTvCasting: Boolean,
    tvConnected: Boolean,
    tvCastUrl: String,
    parentTalkingToStation: Boolean,
    videoFilterMode: VideoFilterMode,
    onAccept: () -> Unit,
    onReject: () -> Unit,
    onEndCall: () -> Unit,
    onToggleMic: () -> Unit,
    onSetPttHolding: (Boolean) -> Unit,
    onToggleTalkLock: () -> Unit,
    onToggleCamera: () -> Unit,
    onSwitchCamera: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onStartScreenShare: (Intent) -> Unit,
    onStopScreenShare: () -> Unit,
    onToggleRaiseHand: () -> Unit,
    onSendReaction: (String) -> Unit,
    onSendInCallChat: (String) -> Unit,
    onInvitePeerToCall: (PeerDevice) -> Unit,
    onSelectBandwidth: (BandwidthMode) -> Unit,
    onSelectVideoFilter: (VideoFilterMode) -> Unit,
    onCaptureSnapshot: ((Boolean, String?) -> Unit) -> Unit,
    onSendStationCommand: (String, String) -> Unit,
    onStartTvCast: () -> Unit,
    onStopTvCast: () -> Unit,
    onMinimizeToPip: () -> Unit = {},
    onSwitchToHalfPage: () -> Unit = {},
    onHideCallWindow: () -> Unit = {},
    onEnterSystemPip: () -> Unit = {},
    onSuppressAutoPip: () -> Unit = {}
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    var showTvDialog by remember { mutableStateOf(false) }

    val screenCaptureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            onStartScreenShare(result.data!!)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0B0D11))
    ) {
        when (callState) {
            is CallState.OutgoingRinging -> {
                RingingOverlay(
                    title = callState.groupName ?: callState.peer.nickname,
                    subtitle = "${strings.ringingLan} (${callState.peer.ipAddress})",
                    isIncoming = false,
                    onAccept = {},
                    onDecline = onEndCall
                )
            }

            is CallState.IncomingRinging -> {
                RingingOverlay(
                    title = callState.groupName ?: callState.peerName,
                    subtitle = when {
                        callState.isGroup -> "${strings.incomingGroupCall} • ${callState.participantCount} ${strings.participantsLabel}"
                        callState.isVideo -> "${strings.incomingVideo} (${callState.peerIp})"
                        else -> "${strings.incomingAudio} (${callState.peerIp})"
                    },
                    isIncoming = true,
                    onAccept = onAccept,
                    onDecline = onReject
                )
            }

            is CallState.Connecting -> {
                RingingOverlay(
                    title = callState.groupName ?: callState.peer.nickname,
                    subtitle = strings.connectingWebRtc,
                    isIncoming = false,
                    onAccept = {},
                    onDecline = onEndCall
                )
            }

            is CallState.Ended -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = callState.reason,
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White
                    )
                }
            }

            is CallState.Active -> {
                var controlsVisible by remember(callState.callId) { mutableStateOf(true) }
                var showTapHint by remember(callState.callId) { mutableStateOf(callState.isVideo && !callState.isGroup) }
                var showFxMenu by remember(callState.callId) { mutableStateOf(false) }
                var showReactionPicker by remember(callState.callId) { mutableStateOf(false) }
                var showInCallChatSheet by remember(callState.callId) { mutableStateOf(false) }
                var showAddPersonDialog by remember(callState.callId) { mutableStateOf(false) }
                var remoteNightBoost by remember(callState.callId) { mutableStateOf(false) }
                var remoteLullabyOn by remember(callState.callId) { mutableStateOf(false) }
                var snapshotFeedback by remember(callState.callId) { mutableStateOf<String?>(null) }
                var isVideoSwapped by remember(callState.callId) { mutableStateOf(false) }
                var lastScreenShareLaunchMs by remember(callState.callId) { mutableLongStateOf(0L) }
                var lastSeenChatId by remember(callState.callId) { mutableStateOf<String?>(null) }
                var unreadChatCount by remember(callState.callId) { mutableIntStateOf(0) }
                var liveIncomingChat by remember(callState.callId) { mutableStateOf<InCallChatBubble?>(null) }

                BackHandler(
                    enabled = !showTvDialog && !showInCallChatSheet && !showAddPersonDialog
                ) {
                    onMinimizeToPip()
                }

                LaunchedEffect(showInCallChatSheet, inCallChatMessages.size) {
                    val latest = inCallChatMessages.lastOrNull()
                    if (showInCallChatSheet) {
                        unreadChatCount = 0
                        liveIncomingChat = null
                        lastSeenChatId = latest?.id
                    } else if (latest != null && latest.id != lastSeenChatId) {
                        lastSeenChatId = latest.id
                        if (!latest.isMine) {
                            unreadChatCount += 1
                            liveIncomingChat = latest
                        }
                    }
                }

                LaunchedEffect(liveIncomingChat?.id) {
                    if (liveIncomingChat != null) {
                        delay(4500L)
                        liveIncomingChat = null
                    }
                }

                LaunchedEffect(callState.callId, callState.isVideo) {
                    if (callState.isVideo && !callState.isGroup) {
                        delay(2600L)
                        showTapHint = false
                    }
                }

                LaunchedEffect(snapshotFeedback) {
                    if (snapshotFeedback != null) {
                        delay(2400L)
                        snapshotFeedback = null
                    }
                }

                val showRemoteVideo = callState.isVideo || callState.isRemoteScreenSharing || callState.isBabyFeed
                val hasLocalVideo = !callState.isBabyFeed && ((callState.isVideo && callState.isCameraEnabled) || callState.isScreenSharing)
                val hasAnyVideoSurface = callState.isGroup || showRemoteVideo || hasLocalVideo
                val showChrome = controlsVisible || !hasAnyVideoSurface

                LaunchedEffect(hasLocalVideo) {
                    if (!hasLocalVideo) isVideoSwapped = false
                }
                val effectiveSwapped = isVideoSwapped && hasLocalVideo && !callState.isGroup

                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val density = LocalDensity.current
                    val pipWidth = if (maxWidth < 400.dp) 104.dp else 118.dp
                    val pipHeight = if (maxWidth < 400.dp) 148.dp else 168.dp
                    val edgeMarginPx = with(density) { 16.dp.toPx() }
                    val statusTopPx = WindowInsets.statusBars.getTop(density).toFloat()
                    val navBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()
                    val containerW = constraints.maxWidth.toFloat()
                    val containerH = constraints.maxHeight.toFloat()
                    val pipW = with(density) { pipWidth.toPx() }
                    val pipH = with(density) { pipHeight.toPx() }
                    val minX = edgeMarginPx
                    val maxX = (containerW - pipW - edgeMarginPx).coerceAtLeast(minX)
                    val hudTopReservePx = with(density) {
                        (if (showChrome) (if (callState.isScreenSharing) 114.dp else 76.dp) else 16.dp).toPx()
                    }
                    val hudBottomReservePx = with(density) {
                        (if (showChrome) 186.dp else 20.dp).toPx()
                    }
                    val minY = (statusTopPx + hudTopReservePx)
                        .coerceAtMost((containerH - pipH - edgeMarginPx).coerceAtLeast(edgeMarginPx))
                    val maxY = (containerH - navBottomPx - hudBottomReservePx - pipH).coerceAtLeast(minY)

                    // 0=TOP_START, 1=TOP_END (default), 2=BOTTOM_START, 3=BOTTOM_END
                    val pipCornerState = remember(callState.callId) { mutableIntStateOf(1) }
                    val targetX = if (pipCornerState.intValue == 0 || pipCornerState.intValue == 2) minX else maxX
                    val targetY = if (pipCornerState.intValue == 0 || pipCornerState.intValue == 1) minY else maxY
                    val pipOffsetX = remember(callState.callId) { Animatable(targetX) }
                    val pipOffsetY = remember(callState.callId) { Animatable(targetY) }
                    var isDraggingPip by remember(callState.callId) { mutableStateOf(false) }
                    val pipScope = rememberCoroutineScope()

                    LaunchedEffect(pipCornerState.intValue, minX, maxX, minY, maxY, isDraggingPip) {
                        if (!isDraggingPip) {
                            pipScope.launch {
                                pipOffsetX.animateTo(
                                    targetValue = targetX,
                                    animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)
                                )
                            }
                            pipScope.launch {
                                pipOffsetY.animateTo(
                                    targetValue = targetY,
                                    animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)
                                )
                            }
                        }
                    }

                    // Stage: either Group Call Grid or 1:1 Fullscreen video/screen/audio backdrop
                    if (callState.isGroup) {
                        GroupCallStage(
                            callState = callState,
                            localName = localName,
                            localVideoTrack = localVideoTrack,
                            groupRemoteTracks = groupRemoteTracks,
                            eglBase = eglBase,
                            onToggleStageChrome = { controlsVisible = !controlsVisible }
                        )
                    } else {
                        val fullscreenIsLocal = effectiveSwapped
                        val fullscreenHasVideo = if (fullscreenIsLocal) true else showRemoteVideo
                        val fullscreenTrack = if (fullscreenIsLocal) localVideoTrack else remoteVideoTrack
                        val fullscreenMirror = if (fullscreenIsLocal) {
                            !callState.isScreenSharing && callState.isUsingFrontCamera
                        } else {
                            false
                        }
                        val fullscreenFitInside = if (fullscreenIsLocal) {
                            callState.isScreenSharing
                        } else {
                            callState.isRemoteScreenSharing
                        }
                        val fullscreenPlaceholder = when {
                            fullscreenIsLocal && callState.isScreenSharing -> strings.screenSharingBadge
                            fullscreenIsLocal -> strings.cameraLabel
                            else -> strings.connectingWebRtc
                        }

                        Box(modifier = Modifier.fillMaxSize()) {
                            if (fullscreenHasVideo) {
                                WebRtcVideoView(
                                    videoTrack = fullscreenTrack,
                                    eglBase = eglBase,
                                    mirror = fullscreenMirror,
                                    fitInside = fullscreenFitInside,
                                    placeholderText = fullscreenPlaceholder,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                AudioOnlyCallBackdrop(peerName = callState.peer.nickname)
                            }

                            if (fullscreenHasVideo) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .pointerInput(callState.callId) {
                                            detectTapGestures(
                                                onTap = {
                                                    controlsVisible = !controlsVisible
                                                    showTapHint = false
                                                }
                                            )
                                        }
                                        .testTag("active_call_video_canvas")
                                )
                            }
                        }

                        // Draggable, corner-snapping, tap-to-swap PiP thumbnail (1:1 calls)
                        if (hasLocalVideo) {
                            val pipShowsRemote = effectiveSwapped
                            val pipLabel = if (pipShowsRemote) callState.peer.nickname else localName
                            val pipIsMuted = if (pipShowsRemote) callState.isRemoteMicMuted else callState.isMicMuted
                            Box(
                                modifier = Modifier
                                    .offset {
                                        IntOffset(
                                            pipOffsetX.value.roundToInt(),
                                            pipOffsetY.value.roundToInt()
                                        )
                                    }
                                    .size(width = pipWidth, height = pipHeight)
                                    .pointerInput(callState.callId, minX, maxX, minY, maxY) {
                                        detectDragGestures(
                                            onDragStart = { isDraggingPip = true },
                                            onDrag = { change, dragAmount ->
                                                change.consume()
                                                pipScope.launch {
                                                    pipOffsetX.snapTo((pipOffsetX.value + dragAmount.x).coerceIn(minX, maxX))
                                                    pipOffsetY.snapTo((pipOffsetY.value + dragAmount.y).coerceIn(minY, maxY))
                                                }
                                            },
                                            onDragEnd = {
                                                isDraggingPip = false
                                                pipCornerState.intValue = nearestCallPipCorner(
                                                    pipOffsetX.value,
                                                    pipOffsetY.value,
                                                    minX,
                                                    maxX,
                                                    minY,
                                                    maxY
                                                )
                                            },
                                            onDragCancel = {
                                                isDraggingPip = false
                                                pipCornerState.intValue = nearestCallPipCorner(
                                                    pipOffsetX.value,
                                                    pipOffsetY.value,
                                                    minX,
                                                    maxX,
                                                    minY,
                                                    maxY
                                                )
                                            }
                                        )
                                    }
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(Color(0xFF101520))
                                    .border(
                                        width = if (!pipShowsRemote && callState.isScreenSharing) 2.dp else 1.5.dp,
                                        color = if (!pipShowsRemote && callState.isScreenSharing) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            Color.White.copy(alpha = 0.50f)
                                        },
                                        shape = RoundedCornerShape(18.dp)
                                    )
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = androidx.compose.material3.ripple()
                                    ) {
                                        isVideoSwapped = !isVideoSwapped
                                        showTapHint = false
                                    }
                                    .testTag("call_pip_swap_thumbnail")
                            ) {
                                if (pipShowsRemote && !showRemoteVideo) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(
                                                Brush.radialGradient(
                                                    listOf(
                                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
                                                        Color(0xFF0E131D)
                                                    )
                                                )
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        MonogramGlassAvatar(
                                            name = callState.peer.nickname,
                                            accentColor = MaterialTheme.colorScheme.primary,
                                            secondaryColor = MaterialTheme.colorScheme.secondary,
                                            size = 44.dp,
                                            shape = CircleShape
                                        )
                                    }
                                } else {
                                    WebRtcVideoView(
                                        videoTrack = if (pipShowsRemote) remoteVideoTrack else localVideoTrack,
                                        eglBase = eglBase,
                                        mirror = if (pipShowsRemote) false else (!callState.isScreenSharing && callState.isUsingFrontCamera),
                                        fitInside = if (pipShowsRemote) callState.isRemoteScreenSharing else callState.isScreenSharing,
                                        placeholderText = if (!pipShowsRemote && callState.isScreenSharing) {
                                            strings.screenSharingBadge
                                        } else if (pipShowsRemote) {
                                            callState.peer.nickname
                                        } else {
                                            strings.cameraLabel
                                        },
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }

                                Surface(
                                    color = Color.Black.copy(alpha = 0.58f),
                                    shape = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp),
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                    ) {
                                        if (pipIsMuted) {
                                            Icon(
                                                imageVector = Icons.Default.MicOff,
                                                contentDescription = strings.muteLabel,
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(12.dp)
                                            )
                                        }
                                        Text(
                                            text = pipLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Icon(
                                            imageVector = Icons.Default.SwapVert,
                                            contentDescription = strings.flipLabel,
                                            tint = Color.White.copy(alpha = 0.88f),
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                // Brief discoverability hint when video call starts
                AnimatedVisibility(
                    visible = showTapHint && showChrome && snapshotFeedback == null && !callState.isGroup,
                    enter = fadeIn(tween(200)),
                    exit = fadeOut(tween(300)),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    LiquidGlassSurface(
                        darkOverlayMode = true,
                        shape = CircleShape,
                        elevation = 4.dp
                    ) {
                        Text(
                            text = strings.tapForFullscreen,
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.92f),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
                        )
                    }
                }

                val raisedHandNames = remember(
                    callState.isHandRaised,
                    callState.isRemoteHandRaised,
                    callState.isGroup,
                    callState.participants,
                    callState.peer.nickname,
                    localName
                ) {
                    buildList {
                        if (callState.isGroup) {
                            callState.participants.filter { it.isHandRaised }.forEach { add(it.name) }
                        } else if (callState.isRemoteHandRaised) {
                            add(callState.peer.nickname)
                        }
                        if (callState.isHandRaised) {
                            add(localName)
                        }
                    }
                }

                // Active Screen Share Banner with 1-tap Stop
                AnimatedVisibility(
                    visible = callState.isScreenSharing,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 66.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        shape = CircleShape,
                        modifier = Modifier.testTag("screen_share_active_banner")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 5.dp, bottom = 5.dp)
                        ) {
                            Icon(
                                Icons.Default.PresentToAll,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = strings.sharingScreenBanner,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Surface(
                                onClick = onStopScreenShare,
                                color = MaterialTheme.colorScheme.error,
                                shape = CircleShape,
                                modifier = Modifier.testTag("stop_screen_share_chip")
                            ) {
                                Text(
                                    text = strings.stopSharingLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }

                // Raised Hand Banner (visible to both sides in 1:1 & Group calls)
                AnimatedVisibility(
                    visible = raisedHandNames.isNotEmpty(),
                    enter = slideInVertically { -it } + fadeIn(),
                    exit = slideOutVertically { -it } + fadeOut(),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = if (callState.isScreenSharing) 108.dp else 68.dp, start = 16.dp, end = 16.dp)
                ) {
                    Surface(
                        color = Color(0xFFF59E0B),
                        shape = CircleShape,
                        shadowElevation = 6.dp,
                        modifier = Modifier.testTag("raised_hand_banner")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PanTool,
                                contentDescription = strings.handRaisedLabel,
                                tint = Color.Black,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "${raisedHandNames.joinToString(", ")} • ${strings.handRaisedLabel}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.Black,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Live Incoming In-Call Chat Notification Banner (tap to open chat sheet)
                val topChatOffset = when {
                    callState.isScreenSharing && raisedHandNames.isNotEmpty() -> 150.dp
                    callState.isScreenSharing || raisedHandNames.isNotEmpty() -> 110.dp
                    else -> 70.dp
                }
                AnimatedVisibility(
                    visible = liveIncomingChat != null && !showInCallChatSheet,
                    enter = slideInVertically { -it } + fadeIn(tween(200)),
                    exit = slideOutVertically { -it } + fadeOut(tween(200)),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = topChatOffset, start = 20.dp, end = 20.dp)
                ) {
                    val msg = liveIncomingChat
                    if (msg != null) {
                        LiquidGlassSurface(
                            darkOverlayMode = true,
                            accentColor = MaterialTheme.colorScheme.primary,
                            highlighted = true,
                            shape = RoundedCornerShape(20.dp),
                            elevation = 8.dp,
                            onClick = {
                                liveIncomingChat = null
                                unreadChatCount = 0
                                showInCallChatSheet = true
                            },
                            modifier = Modifier
                                .widthIn(max = 360.dp)
                                .testTag("in_call_chat_live_banner")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Chat,
                                    contentDescription = strings.inCallChatLabel,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(modifier = Modifier.weight(1f, fill = false)) {
                                    Text(
                                        text = msg.senderName,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = msg.text,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                // Floating WhatsApp/Telegram Emoji Reactions
                FloatingReactionsOverlay(
                    reactions = callReactions,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(end = 16.dp, bottom = 188.dp)
                )

                // Snapshot saved toast badge
                AnimatedVisibility(
                    visible = snapshotFeedback != null,
                    enter = fadeIn(tween(180)),
                    exit = fadeOut(tween(240)),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 104.dp)
                ) {
                    Surface(
                        color = StatusOnline.copy(alpha = 0.92f),
                        shape = CircleShape
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        ) {
                            Icon(
                                Icons.Default.PhotoCamera,
                                contentDescription = null,
                                tint = Color.Black,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = snapshotFeedback ?: "",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.Black
                            )
                        }
                    }
                }

                // Top Status & Bandwidth HUD (spring slide up & fade out on tap)
                AnimatedVisibility(
                    visible = showChrome,
                    enter = slideInVertically(
                        animationSpec = spring(dampingRatio = 0.84f, stiffness = Spring.StiffnessMediumLow)
                    ) { -it } + fadeIn(tween(200)),
                    exit = slideOutVertically(animationSpec = tween(220)) { -it } + fadeOut(tween(180)),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                ) {
                    CallTopHud(
                        callState = callState,
                        parentTalkingToStation = parentTalkingToStation,
                        onSelectBandwidth = onSelectBandwidth,
                        onMinimizeToPip = onMinimizeToPip,
                        onSwitchToHalfPage = onSwitchToHalfPage,
                        onHideCallWindow = onHideCallWindow,
                        onEnterSystemPip = onEnterSystemPip,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Black.copy(alpha = 0.68f), Color.Transparent)
                                )
                            )
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }

                // Bottom Controls (spring slide down & fade out on tap)
                AnimatedVisibility(
                    visible = showChrome,
                    enter = slideInVertically(
                        animationSpec = spring(dampingRatio = 0.84f, stiffness = Spring.StiffnessMediumLow)
                    ) { it } + fadeIn(tween(200)),
                    exit = slideOutVertically(animationSpec = tween(220)) { it } + fadeOut(tween(180)),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
                                )
                            )
                            .navigationBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (!callState.isBabyFeed) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AnimatedVisibility(visible = showReactionPicker) {
                                    val reactionPalette = remember {
                                        listOf(
                                            "❤️", "👍", "😂", "🥳", "🔥", "👏", "🙌", "😮",
                                            "😍", "🥹", "😭", "🙏", "💯", "🎉", "✨", "🚀",
                                            "💪", "🤝", "👋", "🎶", "👶", "🍼", "😴", "🫶"
                                        )
                                    }
                                    LiquidGlassSurface(
                                        darkOverlayMode = true,
                                        shape = RoundedCornerShape(26.dp),
                                        elevation = 6.dp,
                                        modifier = Modifier.widthIn(max = 520.dp)
                                    ) {
                                        LazyRow(
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            items(reactionPalette, key = { it }) { emoji ->
                                                Surface(
                                                    onClick = {
                                                        onSendReaction(emoji)
                                                        showReactionPicker = false
                                                    },
                                                    color = Color.White.copy(alpha = 0.11f),
                                                    shape = CircleShape,
                                                    modifier = Modifier
                                                        .heightIn(min = 48.dp)
                                                        .widthIn(min = 48.dp)
                                                        .testTag("reaction_btn_$emoji")
                                                ) {
                                                    Box(
                                                        contentAlignment = Alignment.Center,
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                                    ) {
                                                        Text(
                                                            text = emoji,
                                                            style = MaterialTheme.typography.titleLarge
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                AnimatedVisibility(visible = showFxMenu && callState.isVideo) {
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        VideoFilterMode.entries.forEach { mode ->
                                            val label = when (mode) {
                                                VideoFilterMode.NATURAL -> strings.fxNatural
                                                VideoFilterMode.NIGHT_VISION -> strings.fxNightVision
                                                VideoFilterMode.WARM_STUDIO -> strings.fxWarmStudio
                                                VideoFilterMode.PRIVACY_BLUR -> strings.fxPrivacyBlur
                                            }
                                            FilterChip(
                                                selected = videoFilterMode == mode,
                                                onClick = { onSelectVideoFilter(mode) },
                                                label = { Text(label) },
                                                colors = FilterChipDefaults.filterChipColors(
                                                    containerColor = Color.Black.copy(alpha = 0.65f),
                                                    labelColor = Color.White,
                                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                                ),
                                                modifier = Modifier.testTag("fx_chip_${mode.name.lowercase()}")
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // Screen Share (works in BOTH Group & 1:1 Video or Voice calls)
                                    FilterChip(
                                        selected = callState.isScreenSharing,
                                        onClick = {
                                            if (callState.isScreenSharing) {
                                                onStopScreenShare()
                                            } else {
                                                val now = System.currentTimeMillis()
                                                if (now - lastScreenShareLaunchMs >= 1200L) {
                                                    lastScreenShareLaunchMs = now
                                                    runCatching {
                                                        val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
                                                        if (mpm != null) {
                                                            onSuppressAutoPip()
                                                            screenCaptureLauncher.launch(mpm.createScreenCaptureIntent())
                                                        }
                                                    }
                                                }
                                            }
                                        },
                                        leadingIcon = {
                                            Icon(
                                                if (callState.isScreenSharing) Icons.Default.StopScreenShare else Icons.Default.PresentToAll,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        },
                                        label = {
                                            Text(if (callState.isScreenSharing) strings.stopSharingLabel else strings.shareScreenLabel)
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            containerColor = Color.Black.copy(alpha = 0.65f),
                                            labelColor = Color.White,
                                            iconColor = Color.White,
                                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary
                                        ),
                                        modifier = Modifier.testTag("call_share_screen_button")
                                    )

                                    // Add Person (upgrades 1:1 call to Group or invites more peers)
                                    FilterChip(
                                        selected = false,
                                        onClick = { showAddPersonDialog = true },
                                        leadingIcon = {
                                            Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                        },
                                        label = { Text(strings.addPersonLabel) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            containerColor = Color.Black.copy(alpha = 0.65f),
                                            labelColor = Color.White,
                                            iconColor = Color.White
                                        ),
                                        modifier = Modifier.testTag("call_add_person_button")
                                    )

                                    // Raise Hand
                                    FilterChip(
                                        selected = callState.isHandRaised,
                                        onClick = onToggleRaiseHand,
                                        leadingIcon = {
                                            Icon(Icons.Default.PanTool, contentDescription = null, modifier = Modifier.size(16.dp))
                                        },
                                        label = { Text(if (callState.isHandRaised) strings.handRaisedLabel else strings.raiseHandLabel) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            containerColor = Color.Black.copy(alpha = 0.65f),
                                            labelColor = Color.White,
                                            iconColor = Color.White,
                                            selectedContainerColor = Color(0xFFF59E0B),
                                            selectedLabelColor = Color.Black,
                                            selectedLeadingIconColor = Color.Black
                                        ),
                                        modifier = Modifier.testTag("call_raise_hand_button")
                                    )

                                    // Reactions Picker Toggle
                                    FilterChip(
                                        selected = showReactionPicker,
                                        onClick = { showReactionPicker = !showReactionPicker },
                                        leadingIcon = {
                                            Icon(Icons.Default.EmojiEmotions, contentDescription = null, modifier = Modifier.size(16.dp))
                                        },
                                        label = { Text(strings.reactionsLabel) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            containerColor = Color.Black.copy(alpha = 0.65f),
                                            labelColor = Color.White,
                                            iconColor = Color.White
                                        ),
                                        modifier = Modifier.testTag("call_reactions_button")
                                    )

                                    // In-Call Quick Chat
                                    FilterChip(
                                        selected = showInCallChatSheet || unreadChatCount > 0,
                                        onClick = {
                                            unreadChatCount = 0
                                            liveIncomingChat = null
                                            showInCallChatSheet = true
                                        },
                                        leadingIcon = {
                                            Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null, modifier = Modifier.size(16.dp))
                                        },
                                        label = {
                                            Text(
                                                when {
                                                    unreadChatCount > 0 -> "${strings.inCallChatLabel} ($unreadChatCount)"
                                                    inCallChatMessages.isNotEmpty() -> "${strings.inCallChatLabel} (${inCallChatMessages.size})"
                                                    else -> strings.inCallChatLabel
                                                }
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            containerColor = Color.Black.copy(alpha = 0.65f),
                                            labelColor = Color.White,
                                            iconColor = Color.White,
                                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary
                                        ),
                                        modifier = Modifier.testTag("call_in_call_chat_button")
                                    )

                                    if (callState.isVideo) {
                                        FilterChip(
                                            selected = showFxMenu || videoFilterMode != VideoFilterMode.NATURAL,
                                            onClick = { showFxMenu = !showFxMenu },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Default.AutoFixHigh,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            },
                                            label = { Text(strings.videoFxLabel) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                containerColor = Color.Black.copy(alpha = 0.65f),
                                                labelColor = Color.White,
                                                iconColor = Color.White,
                                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                                selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer
                                            ),
                                            modifier = Modifier.testTag("call_fx_toggle_button")
                                        )
                                        if (!callState.isGroup) {
                                            FilterChip(
                                                selected = false,
                                                onClick = {
                                                    onCaptureSnapshot { ok, _ ->
                                                        snapshotFeedback = if (ok) strings.snapshotSavedToast else null
                                                    }
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        Icons.Default.PhotoCamera,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                },
                                                label = { Text(strings.snapshotBtn) },
                                                colors = FilterChipDefaults.filterChipColors(
                                                    containerColor = Color.Black.copy(alpha = 0.65f),
                                                    labelColor = Color.White,
                                                    iconColor = Color.White
                                                ),
                                                modifier = Modifier.testTag("call_snapshot_button")
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (callState.isBabyFeed) {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FilterChip(
                                    selected = remoteNightBoost,
                                    onClick = {
                                        val next = !remoteNightBoost
                                        remoteNightBoost = next
                                        onSendStationCommand("NIGHT_VISION", next.toString())
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Default.Brightness2, contentDescription = null, modifier = Modifier.size(16.dp))
                                    },
                                    label = { Text(strings.fxNightVision) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = Color.Black.copy(alpha = 0.62f),
                                        labelColor = Color.White,
                                        iconColor = Color.White,
                                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                        selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    modifier = Modifier.testTag("parent_remote_night_button")
                                )
                                FilterChip(
                                    selected = remoteLullabyOn,
                                    onClick = {
                                        val next = !remoteLullabyOn
                                        remoteLullabyOn = next
                                        onSendStationCommand(
                                            "LULLABY",
                                            if (next) LullabyMode.PINK_NOISE.name else LullabyMode.OFF.name
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Default.MusicNote, contentDescription = null, modifier = Modifier.size(16.dp))
                                    },
                                    label = { Text(strings.lullabyPinkNoise) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = Color.Black.copy(alpha = 0.62f),
                                        labelColor = Color.White,
                                        iconColor = Color.White,
                                        selectedContainerColor = MaterialTheme.colorScheme.secondary,
                                        selectedLabelColor = MaterialTheme.colorScheme.onSecondary,
                                        selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondary
                                    ),
                                    modifier = Modifier.testTag("parent_remote_lullaby_button")
                                )
                                FilterChip(
                                    selected = false,
                                    onClick = { onSendStationCommand("SWITCH_CAMERA", "TOGGLE") },
                                    leadingIcon = {
                                        Icon(Icons.Default.Cameraswitch, contentDescription = null, modifier = Modifier.size(16.dp))
                                    },
                                    label = { Text(strings.switchCameraBtn) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = Color.Black.copy(alpha = 0.62f),
                                        labelColor = Color.White,
                                        iconColor = Color.White
                                    ),
                                    modifier = Modifier.testTag("parent_remote_switch_cam_button")
                                )
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        onCaptureSnapshot { ok, _ ->
                                            snapshotFeedback = if (ok) strings.snapshotSavedToast else null
                                        }
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                                    },
                                    label = { Text(strings.snapshotBtn) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = Color.Black.copy(alpha = 0.62f),
                                        labelColor = Color.White,
                                        iconColor = Color.White
                                    ),
                                    modifier = Modifier.testTag("call_snapshot_button")
                                )
                            }

                            ParentPushToTalkControls(
                                isMicMuted = callState.isMicMuted,
                                isPttHolding = callState.isPttHolding,
                                isTalkLocked = callState.isTalkLocked,
                                onSetPttHolding = onSetPttHolding,
                                onToggleTalkLock = onToggleTalkLock
                            )
                        }

                        LiquidGlassSurface(
                            darkOverlayMode = true,
                            shape = RoundedCornerShape(28.dp),
                            elevation = 8.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 540.dp)
                        ) {
                            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                                val buttonSize = when {
                                    maxWidth < 330.dp -> 42.dp
                                    maxWidth < 400.dp -> 46.dp
                                    else -> 50.dp
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (!callState.isBabyFeed) {
                                        CallCircleToggle(
                                            checked = !callState.isMicMuted,
                                            onCheckedChange = { onToggleMic() },
                                            icon = if (callState.isMicMuted) Icons.Default.MicOff else Icons.Default.Mic,
                                            label = if (callState.isMicMuted) strings.muteLabel else strings.micLabel,
                                            testTag = "call_mute_button",
                                            buttonSize = buttonSize,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }

                                    if (callState.isVideo && !callState.isBabyFeed) {
                                        CallCircleToggle(
                                            checked = callState.isCameraEnabled,
                                            onCheckedChange = { onToggleCamera() },
                                            icon = if (callState.isCameraEnabled) Icons.Default.Videocam else Icons.Default.VideocamOff,
                                            label = strings.cameraLabel,
                                            testTag = "call_camera_button",
                                            buttonSize = buttonSize,
                                            modifier = Modifier.weight(1f)
                                        )
                                        CallCircleAction(
                                            onClick = onSwitchCamera,
                                            icon = Icons.Default.Cameraswitch,
                                            label = strings.flipLabel,
                                            testTag = "call_flip_button",
                                            buttonSize = buttonSize,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }

                                    CallCircleToggle(
                                        checked = callState.isSpeakerOn,
                                        onCheckedChange = { onToggleSpeaker() },
                                        icon = if (callState.isSpeakerOn) Icons.AutoMirrored.Filled.VolumeUp else Icons.Default.PhoneInTalk,
                                        label = if (callState.isSpeakerOn) strings.speakerLabel else strings.earpieceLabel,
                                        testTag = "call_speaker_button",
                                        buttonSize = buttonSize,
                                        modifier = Modifier.weight(1f)
                                    )

                                    CallCircleToggle(
                                        checked = isTvCasting,
                                        onCheckedChange = {
                                            if (!isTvCasting) onStartTvCast()
                                            showTvDialog = true
                                        },
                                        icon = if (isTvCasting) Icons.Default.CastConnected else Icons.Default.Cast,
                                        label = strings.tvViewLabel,
                                        testTag = "send_to_tv_button",
                                        buttonSize = buttonSize,
                                        modifier = Modifier.weight(1f)
                                    )

                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                    ) {
                                        FilledTonalIconButton(
                                            onClick = onEndCall,
                                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                                containerColor = MaterialTheme.colorScheme.error,
                                                contentColor = Color.White
                                            ),
                                            modifier = Modifier
                                                .size(buttonSize)
                                                .testTag("call_end_button")
                                        ) {
                                            Icon(
                                                Icons.Default.CallEnd,
                                                contentDescription = strings.endLabel,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        Spacer(Modifier.height(3.dp))
                                        Text(
                                            text = strings.endLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (showInCallChatSheet) {
                    InCallChatBottomSheet(
                        messages = inCallChatMessages,
                        onSendMessage = onSendInCallChat,
                        onDismiss = { showInCallChatSheet = false }
                    )
                }

                if (showAddPersonDialog) {
                    val alreadyInIds = if (callState.isGroup) {
                        callState.participants.map { it.peerId }.toSet()
                    } else {
                        setOf(callState.peer.deviceId)
                    }
                    val addable = availablePeers.filter {
                        it.isOnline &&
                            it.role != DeviceRole.BABY_STATION &&
                            !alreadyInIds.contains(it.deviceId)
                    }
                    AddParticipantToCallDialog(
                        availablePeers = addable,
                        onInvitePeer = onInvitePeerToCall,
                        onDismiss = { showAddPersonDialog = false }
                    )
                }
                }
            }

            CallState.Idle -> Unit
        }
    }

    if (showTvDialog) {
        TvCastModalDialog(
            url = tvCastUrl,
            tvConnected = tvConnected,
            onStopCast = {
                onStopTvCast()
                showTvDialog = false
            },
            onDismiss = { showTvDialog = false }
        )
    }
}

@Composable
private fun CallTopHud(
    callState: CallState.Active,
    parentTalkingToStation: Boolean,
    onSelectBandwidth: (BandwidthMode) -> Unit,
    onMinimizeToPip: () -> Unit,
    onSwitchToHalfPage: () -> Unit,
    onHideCallWindow: () -> Unit,
    onEnterSystemPip: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    var bwMenuOpen by remember { mutableStateOf(false) }
    var pipMenuOpen by remember { mutableStateOf(false) }
    var elapsedSec by remember { mutableLongStateOf(0L) }

    LaunchedEffect(callState.startedAt) {
        while (true) {
            elapsedSec = ((System.currentTimeMillis() - callState.startedAt) / 1000L).coerceAtLeast(0L)
            delay(1000L)
        }
    }

    val mins = elapsedSec / 60
    val secs = elapsedSec % 60
    val timerText = "%02d:%02d".format(mins, secs)

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LiquidGlassSurface(
            darkOverlayMode = true,
            shape = RoundedCornerShape(16.dp),
            elevation = 4.dp,
            modifier = Modifier.weight(1f, fill = false)
        ) {
            Column(modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp)) {
                Text(
                    text = callState.groupName ?: callState.peer.nickname,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PulseStatusDot(
                        isOnline = true,
                        activeColor = StatusOnline,
                        inactiveColor = StatusOnline,
                        size = 7.dp,
                        animate = true
                    )
                    val subtitleSuffix = if (callState.isGroup) {
                        " • ${callState.participants.size + 1} ${strings.participantsLabel}"
                    } else {
                        ""
                    }
                    Text(
                        text = "LAN P2P • $timerText$subtitleSuffix",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                AnimatedVisibility(visible = parentTalkingToStation) {
                    Text(
                        text = strings.speakingToBaby,
                        style = MaterialTheme.typography.labelSmall,
                        color = StatusCryAlert,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Resizable Window / PiP Mode Menu Button
        Box {
            LiquidGlassSurface(
                darkOverlayMode = true,
                onClick = { pipMenuOpen = true },
                shape = RoundedCornerShape(16.dp),
                elevation = 4.dp,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .widthIn(min = 48.dp)
                    .testTag("call_minimize_pip_button")
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PictureInPictureAlt,
                        contentDescription = strings.minimizePipLabel,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            DropdownMenu(expanded = pipMenuOpen, onDismissRequest = { pipMenuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(strings.miniPipModeLabel) },
                    leadingIcon = { Icon(Icons.Default.PictureInPictureAlt, contentDescription = null) },
                    onClick = {
                        pipMenuOpen = false
                        onMinimizeToPip()
                    }
                )
                DropdownMenuItem(
                    text = { Text(strings.halfPageModeLabel) },
                    leadingIcon = { Icon(Icons.Default.VerticalSplit, contentDescription = null) },
                    onClick = {
                        pipMenuOpen = false
                        onSwitchToHalfPage()
                    }
                )
                DropdownMenuItem(
                    text = { Text(strings.hideCallViewLabel) },
                    leadingIcon = { Icon(Icons.Default.VisibilityOff, contentDescription = null) },
                    onClick = {
                        pipMenuOpen = false
                        onHideCallWindow()
                    }
                )
                DropdownMenuItem(
                    text = { Text(strings.systemPipBtnLabel) },
                    leadingIcon = { Icon(Icons.Default.OpenInNew, contentDescription = null) },
                    onClick = {
                        pipMenuOpen = false
                        onEnterSystemPip()
                    }
                )
            }
        }

        Box {
            LiquidGlassSurface(
                darkOverlayMode = true,
                onClick = { bwMenuOpen = true },
                shape = RoundedCornerShape(16.dp),
                elevation = 4.dp,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("bandwidth_selector_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.Speed,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = when (callState.bandwidthMode) {
                            BandwidthMode.STANDARD_720P -> "720p"
                            BandwidthMode.BALANCED_480P -> "480p"
                            BandwidthMode.LOW_BANDWIDTH_AUDIO_PRIORITY -> "Low BW"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }
            }

            DropdownMenu(expanded = bwMenuOpen, onDismissRequest = { bwMenuOpen = false }) {
                BandwidthMode.entries.forEach { mode ->
                    DropdownMenuItem(
                        text = { Text(mode.label) },
                        onClick = {
                            bwMenuOpen = false
                            onSelectBandwidth(mode)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ParentPushToTalkControls(
    isMicMuted: Boolean,
    isPttHolding: Boolean,
    isTalkLocked: Boolean,
    onSetPttHolding: (Boolean) -> Unit,
    onToggleTalkLock: () -> Unit
) {
    val strings = LocalAppStrings.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            color = if (isMicMuted) Color.Black.copy(alpha = 0.68f) else MaterialTheme.colorScheme.primary,
            shape = CircleShape
        ) {
            Text(
                text = if (isMicMuted) strings.micMutedNursery else strings.speakingToBaby,
                style = MaterialTheme.typography.labelMedium,
                color = if (isMicMuted) Color.White else MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
            )
        }

        Row(
            modifier = Modifier.widthIn(max = 340.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 56.dp)
                    .clip(CircleShape)
                    .background(
                        if (isPttHolding || isTalkLocked) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        }
                    )
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                onSetPttHolding(true)
                                tryAwaitRelease()
                                onSetPttHolding(false)
                            }
                        )
                    }
                    .testTag("hold_to_talk_button"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = strings.holdToTalk,
                        tint = if (isPttHolding || isTalkLocked) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        }
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isPttHolding) strings.talkingNow else strings.holdToTalk,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        color = if (isPttHolding || isTalkLocked) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        }
                    )
                }
            }

            FilledIconToggleButton(
                checked = isTalkLocked,
                onCheckedChange = { onToggleTalkLock() },
                modifier = Modifier
                    .size(56.dp)
                    .testTag("lock_talk_button")
            ) {
                Icon(
                    imageVector = if (isTalkLocked) Icons.Default.LockOpen else Icons.Default.Lock,
                    contentDescription = null
                )
            }
        }
    }
}

@Composable
private fun AudioOnlyCallBackdrop(peerName: String) {
    val strings = LocalAppStrings.current
    val pulseTransition = rememberInfiniteTransition(label = "audio_call_pulse")
    val ringScale by pulseTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.38f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "audio_ring_scale"
    )
    val ringAlpha by pulseTransition.animateFloat(
        initialValue = 0.42f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "audio_ring_alpha"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    listOf(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.24f),
                        MaterialTheme.colorScheme.secondary.copy(alpha = 0.12f),
                        Color(0xFF0A0D12)
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(110.dp)
                        .graphicsLayer {
                            scaleX = ringScale
                            scaleY = ringScale
                            alpha = ringAlpha
                        }
                        .clip(CircleShape)
                        .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                )
                MonogramGlassAvatar(
                    name = peerName,
                    accentColor = MaterialTheme.colorScheme.primary,
                    secondaryColor = MaterialTheme.colorScheme.secondary,
                    size = 98.dp,
                    shape = CircleShape
                )
            }
            Spacer(Modifier.height(18.dp))
            Text(
                text = peerName,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = strings.audioBtn,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.72f)
            )
        }
    }
}

@Composable
private fun RingingOverlay(
    title: String,
    subtitle: String,
    isIncoming: Boolean,
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    val strings = LocalAppStrings.current
    val ringTransition = rememberInfiniteTransition(label = "ring_halo")
    val haloScale by ringTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.48f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring_halo_scale"
    )
    val haloAlpha by ringTransition.animateFloat(
        initialValue = 0.48f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring_halo_alpha"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    listOf(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                        Color(0xFF0A0D12)
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(28.dp)
    ) {
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(116.dp)
                        .graphicsLayer {
                            scaleX = haloScale
                            scaleY = haloScale
                            alpha = haloAlpha
                        }
                        .clip(CircleShape)
                        .border(2.5.dp, MaterialTheme.colorScheme.primary, CircleShape)
                )
                MonogramGlassAvatar(
                    name = title,
                    accentColor = MaterialTheme.colorScheme.primary,
                    secondaryColor = MaterialTheme.colorScheme.secondary,
                    size = 104.dp,
                    shape = CircleShape
                ) {
                    Icon(
                        Icons.Default.Videocam,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(46.dp)
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.headlineLarge,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White.copy(alpha = 0.78f),
                textAlign = TextAlign.Center
            )
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Button(
                onClick = onDecline,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 56.dp)
                    .testTag("ringing_decline_button")
            ) {
                Icon(Icons.Default.CallEnd, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (isIncoming) strings.declineBtn else strings.cancelBtn,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (isIncoming) {
                Button(
                    onClick = onAccept,
                    colors = ButtonDefaults.buttonColors(containerColor = StatusOnline),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp)
                        .testTag("ringing_accept_button")
                ) {
                    Icon(Icons.Default.Call, contentDescription = null, tint = Color.Black)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = strings.answerBtn,
                        color = Color.Black,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun CallCircleToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    testTag: String,
    buttonSize: androidx.compose.ui.unit.Dp = 46.dp,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        FilledIconToggleButton(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier
                .size(buttonSize)
                .testTag(testTag)
        ) {
            Icon(icon, contentDescription = label, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CallCircleAction(
    onClick: () -> Unit,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    testTag: String,
    buttonSize: androidx.compose.ui.unit.Dp = 46.dp,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        FilledTonalIconButton(
            onClick = onClick,
            modifier = Modifier
                .size(buttonSize)
                .testTag(testTag)
        ) {
            Icon(icon, contentDescription = label, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TvCastModalDialog(
    url: String,
    tvConnected: Boolean,
    onStopCast: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val qrBitmap = remember(url) { NetworkUtils.generateQrCodeBitmap(url, 420) }
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1800)
            copied = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.tvCastTitle) },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = strings.tvCastBody,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center
                )
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = url,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { shareText(context, strings.tvCastTitle, url) },
                            modifier = Modifier.testTag("share_tv_cast_link_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = strings.shareBtn,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                qrBitmap?.let { bmp ->
                    Surface(color = Color.White, shape = RoundedCornerShape(14.dp)) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "QR $url",
                            modifier = Modifier
                                .padding(8.dp)
                                .size(172.dp)
                        )
                    }
                }
                FilledTonalButton(
                    onClick = {
                        copyToClipboard(context, url)
                        copied = true
                        Toast.makeText(context, strings.copiedToast, Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("copy_tv_cast_link_button")
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (copied) strings.copiedToast else strings.copyLinkBtn,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(if (tvConnected) StatusOnline else Color.Gray)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (tvConnected) strings.browserConnected else strings.waitingForBrowser,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text(strings.keepCastingBtn)
            }
        },
        dismissButton = {
            TextButton(onClick = onStopCast) {
                Text(strings.stopTvCastBtn)
            }
        }
    )
}

internal fun nearestCallPipCorner(
    x: Float,
    y: Float,
    minX: Float,
    maxX: Float,
    minY: Float,
    maxY: Float
): Int {
    val midX = (minX + maxX) * 0.5f
    val midY = (minY + maxY) * 0.5f
    return when {
        x <= midX && y <= midY -> 0
        x > midX && y <= midY -> 1
        x <= midX && y > midY -> 2
        else -> 3
    }
}
