package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Brightness2
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PresentToAll
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.StopScreenShare
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import com.example.ui.components.WebRtcVideoView
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.StatusCryAlert
import com.example.ui.theme.StatusOnline
import kotlinx.coroutines.delay
import org.webrtc.EglBase
import org.webrtc.VideoTrack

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
    onStopTvCast: () -> Unit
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

                val hasAnyVideoSurface = callState.isGroup ||
                    callState.isVideo ||
                    callState.isRemoteScreenSharing ||
                    callState.isScreenSharing ||
                    remoteVideoTrack != null
                val showChrome = controlsVisible || !hasAnyVideoSurface
                val pipTopPadding by animateDpAsState(
                    targetValue = if (showChrome) 72.dp else 16.dp,
                    animationSpec = tween(durationMillis = 240),
                    label = "pip_top_padding"
                )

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
                    val showRemoteVideo = callState.isVideo || callState.isRemoteScreenSharing || remoteVideoTrack != null
                    Box(modifier = Modifier.fillMaxSize()) {
                        if (showRemoteVideo) {
                            WebRtcVideoView(
                                videoTrack = remoteVideoTrack,
                                eglBase = eglBase,
                                mirror = false,
                                fitInside = callState.isRemoteScreenSharing,
                                placeholderText = strings.connectingWebRtc,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            AudioOnlyCallBackdrop(peerName = callState.peer.nickname)
                        }

                        if (showRemoteVideo) {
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

                    // Local Camera or Screen Share PIP (1:1 calls)
                    if (!callState.isBabyFeed && ((callState.isVideo && callState.isCameraEnabled) || callState.isScreenSharing)) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .statusBarsPadding()
                                .padding(top = pipTopPadding, end = 16.dp)
                                .size(width = 108.dp, height = 156.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .border(
                                    width = if (callState.isScreenSharing) 2.dp else 1.5.dp,
                                    color = if (callState.isScreenSharing) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        Color.White.copy(alpha = 0.45f)
                                    },
                                    shape = RoundedCornerShape(16.dp)
                                )
                        ) {
                            WebRtcVideoView(
                                videoTrack = localVideoTrack,
                                eglBase = eglBase,
                                mirror = !callState.isScreenSharing && callState.isUsingFrontCamera,
                                fitInside = callState.isScreenSharing,
                                placeholderText = if (callState.isScreenSharing) strings.screenSharingBadge else strings.cameraLabel,
                                modifier = Modifier.fillMaxSize()
                            )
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
                    Surface(
                        color = Color.Black.copy(alpha = 0.56f),
                        shape = CircleShape
                    ) {
                        Text(
                            text = strings.tapForFullscreen,
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.9f),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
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

                // Top Status & Bandwidth HUD (slides up & fades out on tap)
                AnimatedVisibility(
                    visible = showChrome,
                    enter = slideInVertically(animationSpec = tween(240)) { -it } + fadeIn(tween(200)),
                    exit = slideOutVertically(animationSpec = tween(240)) { -it } + fadeOut(tween(200)),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                ) {
                    CallTopHud(
                        callState = callState,
                        parentTalkingToStation = parentTalkingToStation,
                        onSelectBandwidth = onSelectBandwidth,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                                )
                            )
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }

                // Bottom Controls (slides down & fades out on tap)
                AnimatedVisibility(
                    visible = showChrome,
                    enter = slideInVertically(animationSpec = tween(240)) { it } + fadeIn(tween(200)),
                    exit = slideOutVertically(animationSpec = tween(240)) { it } + fadeOut(tween(200)),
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
                            .padding(horizontal = 16.dp, vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        if (!callState.isBabyFeed) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AnimatedVisibility(visible = showReactionPicker) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        listOf("❤️", "👍", "😂", "👏", "🔥").forEach { emoji ->
                                            Surface(
                                                onClick = {
                                                    onSendReaction(emoji)
                                                    showReactionPicker = false
                                                },
                                                color = Color.Black.copy(alpha = 0.78f),
                                                shape = CircleShape,
                                                modifier = Modifier.testTag("reaction_btn_$emoji")
                                            ) {
                                                Text(
                                                    text = emoji,
                                                    style = MaterialTheme.typography.titleLarge,
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                                )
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
                                                val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                                                screenCaptureLauncher.launch(mpm.createScreenCaptureIntent())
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
                                        selected = showInCallChatSheet,
                                        onClick = { showInCallChatSheet = true },
                                        leadingIcon = {
                                            Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null, modifier = Modifier.size(16.dp))
                                        },
                                        label = {
                                            Text(
                                                if (inCallChatMessages.isNotEmpty()) {
                                                    "${strings.inCallChatLabel} (${inCallChatMessages.size})"
                                                } else {
                                                    strings.inCallChatLabel
                                                }
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            containerColor = Color.Black.copy(alpha = 0.65f),
                                            labelColor = Color.White,
                                            iconColor = Color.White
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

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!callState.isBabyFeed) {
                                CallCircleToggle(
                                    checked = !callState.isMicMuted,
                                    onCheckedChange = { onToggleMic() },
                                    icon = if (callState.isMicMuted) Icons.Default.MicOff else Icons.Default.Mic,
                                    label = if (callState.isMicMuted) strings.muteLabel else strings.micLabel,
                                    testTag = "call_mute_button"
                                )
                            }

                            if (callState.isVideo && !callState.isBabyFeed) {
                                CallCircleToggle(
                                    checked = callState.isCameraEnabled,
                                    onCheckedChange = { onToggleCamera() },
                                    icon = if (callState.isCameraEnabled) Icons.Default.Videocam else Icons.Default.VideocamOff,
                                    label = strings.cameraLabel,
                                    testTag = "call_camera_button"
                                )
                                CallCircleAction(
                                    onClick = onSwitchCamera,
                                    icon = Icons.Default.Cameraswitch,
                                    label = strings.flipLabel,
                                    testTag = "call_flip_button"
                                )
                            }

                            CallCircleToggle(
                                checked = callState.isSpeakerOn,
                                onCheckedChange = { onToggleSpeaker() },
                                icon = if (callState.isSpeakerOn) Icons.AutoMirrored.Filled.VolumeUp else Icons.Default.PhoneInTalk,
                                label = if (callState.isSpeakerOn) strings.speakerLabel else strings.earpieceLabel,
                                testTag = "call_speaker_button"
                            )

                            CallCircleToggle(
                                checked = isTvCasting,
                                onCheckedChange = {
                                    if (!isTvCasting) onStartTvCast()
                                    showTvDialog = true
                                },
                                icon = if (isTvCasting) Icons.Default.CastConnected else Icons.Default.Cast,
                                label = strings.tvViewLabel,
                                testTag = "send_to_tv_button"
                            )

                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                FilledTonalIconButton(
                                    onClick = onEndCall,
                                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.error,
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier
                                        .size(56.dp)
                                        .testTag("call_end_button")
                                ) {
                                    Icon(Icons.Default.CallEnd, contentDescription = strings.endLabel)
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(strings.endLabel, style = MaterialTheme.typography.labelMedium, color = Color.White)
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
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    var bwMenuOpen by remember { mutableStateOf(false) }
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
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            color = Color.Black.copy(alpha = 0.62f),
            shape = RoundedCornerShape(14.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text(
                    text = callState.groupName ?: callState.peer.nickname,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(StatusOnline)
                    )
                    Spacer(Modifier.width(6.dp))
                    val subtitleSuffix = if (callState.isGroup) {
                        " • ${callState.participants.size + 1} ${strings.participantsLabel}"
                    } else {
                        ""
                    }
                    Text(
                        text = "LAN P2P • $timerText$subtitleSuffix",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }
                AnimatedVisibility(visible = parentTalkingToStation) {
                    Text(
                        text = strings.speakingToBaby,
                        style = MaterialTheme.typography.labelSmall,
                        color = StatusCryAlert
                    )
                }
            }
        }

        Box {
            Surface(
                onClick = { bwMenuOpen = true },
                color = Color.Black.copy(alpha = 0.62f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.testTag("bandwidth_selector_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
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
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .height(58.dp)
                    .width(210.dp)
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
                Row(verticalAlignment = Alignment.CenterVertically) {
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
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    listOf(
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f),
                        Color(0xFF0B0D11)
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(96.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Default.PhoneInTalk,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(44.dp)
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = peerName,
                style = MaterialTheme.typography.headlineMedium,
                color = Color.White
            )
            Text(
                text = strings.audioBtn,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.7f)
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
    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(28.dp)
    ) {
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(104.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Default.Videocam,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(48.dp)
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
                    .height(56.dp)
                    .testTag("ringing_decline_button")
            ) {
                Icon(Icons.Default.CallEnd, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (isIncoming) strings.declineBtn else strings.cancelBtn)
            }

            if (isIncoming) {
                Button(
                    onClick = onAccept,
                    colors = ButtonDefaults.buttonColors(containerColor = StatusOnline),
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp)
                        .testTag("ringing_accept_button")
                ) {
                    Icon(Icons.Default.Call, contentDescription = null, tint = Color.Black)
                    Spacer(Modifier.width(8.dp))
                    Text(strings.answerBtn, color = Color.Black)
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
    testTag: String
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        FilledIconToggleButton(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier
                .size(52.dp)
                .testTag(testTag)
        ) {
            Icon(icon, contentDescription = label)
        }
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = Color.White)
    }
}

@Composable
private fun CallCircleAction(
    onClick: () -> Unit,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    testTag: String
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        FilledTonalIconButton(
            onClick = onClick,
            modifier = Modifier
                .size(52.dp)
                .testTag(testTag)
        ) {
            Icon(icon, contentDescription = label)
        }
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = Color.White)
    }
}

@Composable
private fun TvCastModalDialog(
    url: String,
    tvConnected: Boolean,
    onStopCast: () -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    val qrBitmap = remember(url) { NetworkUtils.generateQrCodeBitmap(url, 420) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.tvCastTitle) },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = strings.tvCastBody,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center
                )
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = url,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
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
