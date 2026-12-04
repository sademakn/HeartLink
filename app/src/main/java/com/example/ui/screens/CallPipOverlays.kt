package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.VerticalSplit
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.core.model.CallState
import com.example.ui.CallWindowMode
import com.example.ui.components.LiquidGlassSurface
import com.example.ui.components.PulseStatusDot
import com.example.ui.components.WebRtcVideoView
import com.example.ui.components.liquidSpecularBorder
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.StatusOnline
import kotlinx.coroutines.delay
import org.webrtc.EglBase
import org.webrtc.VideoTrack
import kotlin.math.roundToInt

private fun resolveOtherParticipantTrack(
    callState: CallState,
    remoteVideoTrack: VideoTrack?,
    groupRemoteTracks: Map<String, VideoTrack?>
): VideoTrack? {
    val active = callState as? CallState.Active
    if (active?.isGroup == true) {
        val screenParticipant = active.participants.firstOrNull {
            it.isScreenSharing && groupRemoteTracks[it.peerId] != null
        }
        if (screenParticipant != null) return groupRemoteTracks[screenParticipant.peerId]
        val firstConnected = active.participants.firstOrNull {
            groupRemoteTracks[it.peerId] != null
        }
        return firstConnected?.let { groupRemoteTracks[it.peerId] }
            ?: groupRemoteTracks.values.firstOrNull { it != null }
    }
    return remoteVideoTrack
}

private fun resolveCallPeerTitle(callState: CallState): String = when (callState) {
    is CallState.Active -> callState.groupName ?: callState.peer.nickname
    is CallState.OutgoingRinging -> callState.groupName ?: callState.peer.nickname
    is CallState.IncomingRinging -> callState.groupName ?: callState.peerName
    is CallState.Connecting -> callState.groupName ?: callState.peer.nickname
    is CallState.Ended -> callState.reason
    CallState.Idle -> ""
}

@Composable
private fun rememberCallTimerText(startedAt: Long): String {
    var elapsedSec by remember(startedAt) { mutableLongStateOf(0L) }
    LaunchedEffect(startedAt) {
        while (true) {
            elapsedSec = ((System.currentTimeMillis() - startedAt) / 1000L).coerceAtLeast(0L)
            delay(1000L)
        }
    }
    return "%02d:%02d".format(elapsedSec / 60, elapsedSec % 60)
}

/**
 * Full-bleed compact view displayed when Android OS enters System Picture-in-Picture.
 */
@Composable
fun SystemPipCallView(
    callState: CallState,
    remoteVideoTrack: VideoTrack?,
    groupRemoteTracks: Map<String, VideoTrack?>,
    eglBase: EglBase,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val peerTitle = resolveCallPeerTitle(callState)
    val otherTrack = resolveOtherParticipantTrack(callState, remoteVideoTrack, groupRemoteTracks)
    val active = callState as? CallState.Active
    val showVideo = otherTrack != null && (
        active == null || active.isVideo || active.isRemoteScreenSharing || active.isGroup
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0B0D11))
            .testTag("system_pip_call_view")
    ) {
        if (showVideo) {
            WebRtcVideoView(
                videoTrack = otherTrack,
                eglBase = eglBase,
                mirror = false,
                fitInside = active?.isRemoteScreenSharing == true,
                placeholderText = peerTitle,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            listOf(
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
                                Color(0xFF0B0D11)
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(8.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(46.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.PhoneInTalk,
                                contentDescription = strings.callActivePillPrefix,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Text(
                        text = peerTitle,
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        LiquidGlassSurface(
            shape = CircleShape,
            darkOverlayMode = true,
            elevation = 2.dp,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                PulseStatusDot(
                    isOnline = true,
                    activeColor = StatusOnline,
                    inactiveColor = StatusOnline,
                    size = 7.dp
                )
                Text(
                    text = peerTitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (active?.isMicMuted == true) {
                    Icon(
                        imageVector = Icons.Default.MicOff,
                        contentDescription = strings.muteLabel,
                        tint = Color(0xFFF87171),
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }
    }
}

/**
 * Resizable Half-Page Split Call Pane pinned above the home navigation shell.
 */
@Composable
fun HalfPageCallPane(
    callState: CallState.Active,
    localVideoTrack: VideoTrack?,
    remoteVideoTrack: VideoTrack?,
    groupRemoteTracks: Map<String, VideoTrack?>,
    eglBase: EglBase,
    onToggleMic: () -> Unit,
    onSwitchMode: (CallWindowMode) -> Unit,
    onEndCall: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val peerTitle = resolveCallPeerTitle(callState)
    val timerText = rememberCallTimerText(callState.startedAt)
    val otherTrack = resolveOtherParticipantTrack(callState, remoteVideoTrack, groupRemoteTracks)
    val showRemote = otherTrack != null && (callState.isVideo || callState.isRemoteScreenSharing || callState.isGroup)

    Surface(
        color = Color(0xFF0C0F14),
        shape = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp),
        border = liquidSpecularBorder(isDarkGlass = true, highlighted = false),
        shadowElevation = 8.dp,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 210.dp, max = 330.dp)
            .testTag("half_page_call_pane")
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (showRemote) {
                WebRtcVideoView(
                    videoTrack = otherTrack,
                    eglBase = eglBase,
                    mirror = false,
                    fitInside = callState.isRemoteScreenSharing,
                    placeholderText = peerTitle,
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable { onSwitchMode(CallWindowMode.FULLSCREEN) }
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f),
                                    Color(0xFF0C0F14)
                                )
                            )
                        )
                        .clickable { onSwitchMode(CallWindowMode.FULLSCREEN) },
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(64.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = peerTitle.trim().take(2).uppercase(),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                        Text(
                            text = peerTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (!callState.isBabyFeed && ((callState.isVideo && callState.isCameraEnabled) || callState.isScreenSharing)) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .size(width = 68.dp, height = 96.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .border(liquidSpecularBorder(isDarkGlass = true, highlighted = false), RoundedCornerShape(14.dp))
                ) {
                    WebRtcVideoView(
                        videoTrack = localVideoTrack,
                        eglBase = eglBase,
                        mirror = !callState.isScreenSharing && callState.isUsingFrontCamera,
                        fitInside = callState.isScreenSharing,
                        placeholderText = "",
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            LiquidGlassSurface(
                shape = CircleShape,
                darkOverlayMode = true,
                elevation = 2.dp,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    PulseStatusDot(
                        isOnline = true,
                        activeColor = StatusOnline,
                        inactiveColor = StatusOnline,
                        size = 7.dp
                    )
                    Text(
                        text = "$peerTitle • $timerText",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            LiquidGlassSurface(
                shape = CircleShape,
                darkOverlayMode = true,
                elevation = 4.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!callState.isBabyFeed) {
                        IconButton(
                            onClick = onToggleMic,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("half_pip_mute_button")
                        ) {
                            Icon(
                                imageVector = if (callState.isMicMuted) Icons.Default.MicOff else Icons.Default.Mic,
                                contentDescription = if (callState.isMicMuted) strings.muteLabel else strings.micLabel,
                                tint = if (callState.isMicMuted) Color(0xFFF87171) else Color.White
                            )
                        }
                    }

                    IconButton(
                        onClick = { onSwitchMode(CallWindowMode.FULLSCREEN) },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("half_pip_fullscreen_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Fullscreen,
                            contentDescription = strings.fullscreenModeLabel,
                            tint = Color.White
                        )
                    }

                    IconButton(
                        onClick = { onSwitchMode(CallWindowMode.MINI_PIP) },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("half_pip_mini_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PictureInPictureAlt,
                            contentDescription = strings.miniPipModeLabel,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }

                    IconButton(
                        onClick = { onSwitchMode(CallWindowMode.HIDDEN) },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("half_pip_hide_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.VisibilityOff,
                            contentDescription = strings.hideCallViewLabel,
                            tint = Color.White
                        )
                    }

                    IconButton(
                        onClick = onEndCall,
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("half_pip_end_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.CallEnd,
                            contentDescription = strings.endLabel
                        )
                    }
                }
            }
        }
    }
}

/**
 * Draggable Floating Mini PiP Card showing the other participant while using Home / Chats / Tools.
 */
@Composable
fun DraggableMiniPipCard(
    callState: CallState.Active,
    remoteVideoTrack: VideoTrack?,
    groupRemoteTracks: Map<String, VideoTrack?>,
    eglBase: EglBase,
    onSwitchMode: (CallWindowMode) -> Unit,
    onEndCall: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val peerTitle = resolveCallPeerTitle(callState)
    val otherTrack = resolveOtherParticipantTrack(callState, remoteVideoTrack, groupRemoteTracks)
    val showRemote = otherTrack != null && (callState.isVideo || callState.isRemoteScreenSharing || callState.isGroup)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        val density = LocalDensity.current
        val maxWidthPx = with(density) { maxWidth.toPx() }
        val maxHeightPx = with(density) { maxHeight.toPx() }
        val cardWidthDp = minOf(168.dp, maxWidth * 0.46f)
        val cardHeightDp = minOf(232.dp, maxHeight * 0.35f)
        val cardWidthPx = with(density) { cardWidthDp.toPx() }
        val cardHeightPx = with(density) { cardHeightDp.toPx() }
        val marginPx = with(density) { 12.dp.toPx() }

        var offsetX by remember(maxWidthPx, cardWidthPx) {
            mutableFloatStateOf((maxWidthPx - cardWidthPx - marginPx).coerceAtLeast(marginPx))
        }
        var offsetY by remember(maxHeightPx, cardHeightPx) {
            mutableFloatStateOf(marginPx)
        }

        Surface(
            shape = RoundedCornerShape(22.dp),
            color = Color(0xFF0E1117),
            border = liquidSpecularBorder(
                accentColor = MaterialTheme.colorScheme.primary,
                isDarkGlass = true,
                highlighted = true
            ),
            shadowElevation = 12.dp,
            modifier = Modifier
                .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
                .size(width = cardWidthDp, height = cardHeightDp)
                .pointerInput(maxWidthPx, maxHeightPx, cardWidthPx, cardHeightPx) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        val maxX = (maxWidthPx - cardWidthPx - marginPx).coerceAtLeast(marginPx)
                        val maxY = (maxHeightPx - cardHeightPx - marginPx).coerceAtLeast(marginPx)
                        offsetX = (offsetX + dragAmount.x).coerceIn(marginPx, maxX)
                        offsetY = (offsetY + dragAmount.y).coerceIn(marginPx, maxY)
                    }
                }
                .testTag("draggable_mini_pip_card")
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable { onSwitchMode(CallWindowMode.FULLSCREEN) }
                ) {
                    if (showRemote) {
                        WebRtcVideoView(
                            videoTrack = otherTrack,
                            eglBase = eglBase,
                            mirror = false,
                            fitInside = callState.isRemoteScreenSharing,
                            placeholderText = peerTitle,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color(0xFF1A2230), Color(0xFF0D1118))
                                    )
                                )
                                .padding(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = peerTitle.trim().take(2).uppercase(),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = peerTitle,
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                            )
                        )
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        PulseStatusDot(
                            isOnline = true,
                            activeColor = StatusOnline,
                            inactiveColor = StatusOnline,
                            size = 6.dp
                        )
                        Text(
                            text = peerTitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.Default.Fullscreen,
                        contentDescription = strings.fullscreenModeLabel,
                        tint = Color.White,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable { onSwitchMode(CallWindowMode.FULLSCREEN) }
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                            )
                        )
                        .padding(horizontal = 2.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { onSwitchMode(CallWindowMode.HALF_PAGE) },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("mini_pip_half_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.VerticalSplit,
                            contentDescription = strings.halfPageModeLabel,
                            tint = Color.White,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    IconButton(
                        onClick = { onSwitchMode(CallWindowMode.HIDDEN) },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("mini_pip_hide_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.VisibilityOff,
                            contentDescription = strings.hideCallViewLabel,
                            tint = Color.White,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    IconButton(
                        onClick = onEndCall,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("mini_pip_end_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.CallEnd,
                            contentDescription = strings.endLabel,
                            tint = Color(0xFFF87171),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Unobtrusive floating Liquid Glass active-call capsule when user hides the in-app video card.
 */
@Composable
fun HiddenCallPill(
    callState: CallState.Active,
    onToggleMic: () -> Unit,
    onSwitchMode: (CallWindowMode) -> Unit,
    onEndCall: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val peerTitle = resolveCallPeerTitle(callState)
    val timerText = rememberCallTimerText(callState.startedAt)

    LiquidGlassSurface(
        shape = CircleShape,
        accentColor = StatusOnline,
        highlighted = true,
        elevation = 4.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .testTag("hidden_call_pill")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clickable { onSwitchMode(CallWindowMode.FULLSCREEN) }
            ) {
                PulseStatusDot(
                    isOnline = true,
                    activeColor = StatusOnline,
                    inactiveColor = StatusOnline,
                    size = 8.dp
                )
                Text(
                    text = "${strings.callActivePillPrefix} • $peerTitle • $timerText",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!callState.isBabyFeed) {
                IconButton(
                    onClick = onToggleMic,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("hidden_pill_mute_button")
                ) {
                    Icon(
                        imageVector = if (callState.isMicMuted) Icons.Default.MicOff else Icons.Default.Mic,
                        contentDescription = if (callState.isMicMuted) strings.muteLabel else strings.micLabel,
                        tint = if (callState.isMicMuted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            IconButton(
                onClick = { onSwitchMode(CallWindowMode.MINI_PIP) },
                modifier = Modifier
                    .size(48.dp)
                    .testTag("hidden_pill_show_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Visibility,
                    contentDescription = strings.showCallViewLabel
                )
            }

            IconButton(
                onClick = onEndCall,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("hidden_pill_end_button")
            ) {
                Icon(
                    imageVector = Icons.Default.CallEnd,
                    contentDescription = strings.endLabel,
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}
