package com.example.ui.screens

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FilledTonalIconButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.core.model.BandwidthMode
import com.example.core.model.CallState
import com.example.network.discovery.NetworkUtils
import com.example.ui.components.WebRtcVideoView
import com.example.ui.theme.StatusCryAlert
import com.example.ui.theme.StatusOnline
import kotlinx.coroutines.delay
import org.webrtc.EglBase
import org.webrtc.VideoTrack

@Composable
fun ActiveCallScreen(
    callState: CallState,
    localVideoTrack: VideoTrack?,
    remoteVideoTrack: VideoTrack?,
    eglBase: EglBase,
    isTvCasting: Boolean,
    tvConnected: Boolean,
    tvCastUrl: String,
    parentTalkingToStation: Boolean,
    onAccept: () -> Unit,
    onReject: () -> Unit,
    onEndCall: () -> Unit,
    onToggleMic: () -> Unit,
    onSetPttHolding: (Boolean) -> Unit,
    onToggleTalkLock: () -> Unit,
    onToggleCamera: () -> Unit,
    onSwitchCamera: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onSelectBandwidth: (BandwidthMode) -> Unit,
    onStartTvCast: () -> Unit,
    onStopTvCast: () -> Unit
) {
    var showTvDialog by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0D12))
    ) {
        when (callState) {
            is CallState.OutgoingRinging -> {
                RingingOverlay(
                    title = callState.peer.nickname,
                    subtitle = if (callState.isBabyFeed) {
                        "Connecting to Baby Station (${callState.peer.ipAddress})..."
                    } else {
                        "Ringing on LAN (${callState.peer.ipAddress})..."
                    },
                    isIncoming = false,
                    onAccept = {},
                    onDecline = onEndCall
                )
            }

            is CallState.IncomingRinging -> {
                RingingOverlay(
                    title = callState.peerName,
                    subtitle = if (callState.isVideo) {
                        "Incoming LAN Video Call (${callState.peerIp})"
                    } else {
                        "Incoming LAN Audio Call (${callState.peerIp})"
                    },
                    isIncoming = true,
                    onAccept = onAccept,
                    onDecline = onReject
                )
            }

            is CallState.Connecting -> {
                RingingOverlay(
                    title = callState.peer.nickname,
                    subtitle = "Establishing P2P WebRTC stream...",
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
                var showTapHint by remember(callState.callId) { mutableStateOf(callState.isVideo) }

                LaunchedEffect(callState.callId, callState.isVideo) {
                    if (callState.isVideo) {
                        delay(2600L)
                        showTapHint = false
                    }
                }

                val showChrome = controlsVisible || !callState.isVideo
                val pipTopPadding by animateDpAsState(
                    targetValue = if (showChrome) 72.dp else 16.dp,
                    animationSpec = tween(durationMillis = 240),
                    label = "pip_top_padding"
                )

                // Fullscreen remote video with tap-to-toggle fullscreen controls
                Box(modifier = Modifier.fillMaxSize()) {
                    if (callState.isVideo) {
                        WebRtcVideoView(
                            videoTrack = remoteVideoTrack,
                            eglBase = eglBase,
                            mirror = false,
                            placeholderText = "Connecting remote camera...",
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        AudioOnlyCallBackdrop(peerName = callState.peer.nickname)
                    }

                    if (callState.isVideo) {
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

                // Brief discoverability hint when video call starts
                AnimatedVisibility(
                    visible = showTapHint && showChrome,
                    enter = fadeIn(tween(200)),
                    exit = fadeOut(tween(300)),
                    modifier = Modifier
                        .align(Alignment.Center)
                ) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.52f),
                        shape = CircleShape
                    ) {
                        Text(
                            text = "Tap video for fullscreen",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.9f),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }

                // Local Camera PIP
                if (callState.isVideo && callState.isCameraEnabled && !callState.isBabyFeed) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .statusBarsPadding()
                            .padding(top = pipTopPadding, end = 16.dp)
                            .size(width = 108.dp, height = 156.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .border(1.5.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                    ) {
                        WebRtcVideoView(
                            videoTrack = localVideoTrack,
                            eglBase = eglBase,
                            mirror = callState.isUsingFrontCamera,
                            placeholderText = "Camera",
                            modifier = Modifier.fillMaxSize()
                        )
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
                        if (callState.isBabyFeed) {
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
                                    label = if (callState.isMicMuted) "Muted" else "Mic",
                                    testTag = "call_mute_button"
                                )
                            }

                            if (callState.isVideo && !callState.isBabyFeed) {
                                CallCircleToggle(
                                    checked = callState.isCameraEnabled,
                                    onCheckedChange = { onToggleCamera() },
                                    icon = if (callState.isCameraEnabled) Icons.Default.Videocam else Icons.Default.VideocamOff,
                                    label = "Camera",
                                    testTag = "call_camera_button"
                                )
                                CallCircleAction(
                                    onClick = onSwitchCamera,
                                    icon = Icons.Default.Cameraswitch,
                                    label = "Flip",
                                    testTag = "call_flip_button"
                                )
                            }

                            CallCircleToggle(
                                checked = callState.isSpeakerOn,
                                onCheckedChange = { onToggleSpeaker() },
                                icon = if (callState.isSpeakerOn) Icons.Default.VolumeUp else Icons.Default.PhoneInTalk,
                                label = if (callState.isSpeakerOn) "Speaker" else "Earpiece",
                                testTag = "call_speaker_button"
                            )

                            CallCircleToggle(
                                checked = isTvCasting,
                                onCheckedChange = {
                                    if (!isTvCasting) onStartTvCast()
                                    showTvDialog = true
                                },
                                icon = if (isTvCasting) Icons.Default.CastConnected else Icons.Default.Cast,
                                label = "TV View",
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
                                    Icon(Icons.Default.CallEnd, contentDescription = "End Call")
                                }
                                Spacer(Modifier.height(4.dp))
                                Text("End", style = MaterialTheme.typography.labelMedium, color = Color.White)
                            }
                        }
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
    modifier: Modifier = Modifier
) {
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
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text(
                    text = callState.peer.nickname,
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
                    Text(
                        text = if (callState.isBabyFeed) "Baby Feed • $timerText" else "LAN P2P • $timerText",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }
                AnimatedVisibility(visible = parentTalkingToStation) {
                    Text(
                        text = "Parent Voice Active",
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
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.testTag("bandwidth_selector_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.Speed,
                        contentDescription = "Bandwidth mode",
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
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            color = if (isMicMuted) Color.Black.copy(alpha = 0.68f) else MaterialTheme.colorScheme.primary,
            shape = CircleShape
        ) {
            Text(
                text = if (isMicMuted) "Mic Muted by Default (Nursery Quiet)" else "Speaking to Baby Station",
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
                        contentDescription = "Hold to Talk",
                        tint = if (isPttHolding || isTalkLocked) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        }
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isPttHolding) "Talking..." else "Hold to Talk",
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
                    contentDescription = "Lock mic unmuted"
                )
            }
        }
    }
}

@Composable
private fun AudioOnlyCallBackdrop(peerName: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    listOf(
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                        Color(0xFF0A0D12)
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
                text = "LAN Audio Intercom Active",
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
                Text(if (isIncoming) "Decline" else "Cancel")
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
                    Text("Answer", color = Color.Black)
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
    val qrBitmap = remember(url) { NetworkUtils.generateQrCodeBitmap(url, 420) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Smart TV Video Mirroring") },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Open this local URL in any Smart TV browser on your Wi-Fi. Video plays fullscreen on TV while microphone & audio remain on your phone.",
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
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "QR code for $url",
                        modifier = Modifier
                            .size(180.dp)
                            .clip(RoundedCornerShape(12.dp))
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
                        text = if (tvConnected) "TV Browser Connected" else "Waiting for TV browser...",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Keep Casting")
            }
        },
        dismissButton = {
            TextButton(onClick = onStopCast) {
                Text("Stop TV Cast")
            }
        }
    )
}
