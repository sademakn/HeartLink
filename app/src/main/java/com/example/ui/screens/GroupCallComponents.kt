package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PresentToAll
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.model.CallReactionUi
import com.example.core.model.CallState
import com.example.core.model.DeviceRole
import com.example.core.model.InCallChatBubble
import com.example.core.model.PeerDevice
import com.example.ui.components.LiquidGlassSurface
import com.example.ui.components.PulseStatusDot
import com.example.ui.components.WebRtcVideoView
import com.example.ui.components.liquidSpecularBorder
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.StatusCryAlert
import com.example.ui.theme.StatusOnline
import org.webrtc.EglBase
import org.webrtc.VideoTrack

private data class ParticipantTileModel(
    val id: String,
    val name: String,
    val videoTrack: VideoTrack?,
    val isSelf: Boolean,
    val isConnected: Boolean,
    val isMicMuted: Boolean,
    val isCameraEnabled: Boolean,
    val isScreenSharing: Boolean,
    val isHandRaised: Boolean
)

@Composable
fun GroupCallStage(
    callState: CallState.Active,
    localName: String,
    localVideoTrack: VideoTrack?,
    groupRemoteTracks: Map<String, VideoTrack?>,
    eglBase: EglBase,
    onToggleStageChrome: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    var pinnedId by remember(callState.callId) { mutableStateOf<String?>(null) }

    val tiles = remember(callState, localName, localVideoTrack, groupRemoteTracks) {
        val remoteTiles = callState.participants.map { p ->
            ParticipantTileModel(
                id = p.peerId,
                name = p.name,
                videoTrack = groupRemoteTracks[p.peerId],
                isSelf = false,
                isConnected = p.isConnected,
                isMicMuted = p.isMicMuted,
                isCameraEnabled = p.isCameraEnabled,
                isScreenSharing = p.isScreenSharing,
                isHandRaised = p.isHandRaised
            )
        }
        val selfTile = ParticipantTileModel(
            id = "__self__",
            name = "$localName (You)",
            videoTrack = localVideoTrack,
            isSelf = true,
            isConnected = true,
            isMicMuted = callState.isMicMuted,
            isCameraEnabled = callState.isCameraEnabled || callState.isScreenSharing,
            isScreenSharing = callState.isScreenSharing,
            isHandRaised = callState.isHandRaised
        )
        remoteTiles + selfTile
    }

    val autoSpotlight = remember(tiles, pinnedId) {
        tiles.firstOrNull { it.id == pinnedId }
            ?: tiles.firstOrNull { it.isScreenSharing && !it.isSelf }
            ?: tiles.firstOrNull { it.isScreenSharing }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0A0D12))
            .clickable { onToggleStageChrome() }
            .padding(top = 74.dp, bottom = 156.dp, start = 10.dp, end = 10.dp)
    ) {
        if (autoSpotlight != null && tiles.size > 1) {
            // Spotlight layout (pinned participant or active Screen Share)
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ParticipantVideoTile(
                    tile = autoSpotlight,
                    eglBase = eglBase,
                    isFrontCamera = callState.isUsingFrontCamera,
                    isPinned = pinnedId == autoSpotlight.id,
                    onClick = {
                        pinnedId = if (pinnedId == autoSpotlight.id) null else autoSpotlight.id
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(112.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    tiles.filter { it.id != autoSpotlight.id }.forEach { other ->
                        ParticipantVideoTile(
                            tile = other,
                            eglBase = eglBase,
                            isFrontCamera = callState.isUsingFrontCamera,
                            isPinned = false,
                            onClick = { pinnedId = other.id },
                            modifier = Modifier
                                .width(116.dp)
                                .height(112.dp)
                        )
                    }
                }
            }
        } else {
            // WhatsApp-style symmetric grid
            val rows = remember(tiles) {
                when {
                    tiles.size <= 2 -> tiles.map { listOf(it) }
                    else -> tiles.chunked(2)
                }
            }
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rows.forEach { rowTiles ->
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowTiles.forEach { tile ->
                            ParticipantVideoTile(
                                tile = tile,
                                eglBase = eglBase,
                                isFrontCamera = callState.isUsingFrontCamera,
                                isPinned = pinnedId == tile.id,
                                onClick = {
                                    pinnedId = if (pinnedId == tile.id) null else tile.id
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxSize()
                            )
                        }
                    }
                }
            }
        }

        if (tiles.size > 1 && autoSpotlight == null) {
            Surface(
                color = Color.Black.copy(alpha = 0.55f),
                shape = CircleShape,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 6.dp)
            ) {
                Text(
                    text = strings.pinHint,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.8f),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun ParticipantVideoTile(
    tile: ParticipantTileModel,
    eglBase: EglBase,
    isFrontCamera: Boolean,
    isPinned: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val showVideo = tile.videoTrack != null && (tile.isCameraEnabled || tile.isScreenSharing)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF1A2230), Color(0xFF10151F))
                )
            )
            .border(
                border = liquidSpecularBorder(
                    accentColor = when {
                        tile.isScreenSharing -> MaterialTheme.colorScheme.primary
                        isPinned -> StatusOnline
                        else -> null
                    },
                    isDarkGlass = true,
                    highlighted = tile.isScreenSharing || isPinned
                ),
                shape = RoundedCornerShape(18.dp)
            )
            .clickable(onClick = onClick)
            .testTag("group_tile_${tile.id}")
    ) {
        if (showVideo) {
            WebRtcVideoView(
                videoTrack = tile.videoTrack,
                eglBase = eglBase,
                mirror = tile.isSelf && !tile.isScreenSharing && isFrontCamera,
                fitInside = tile.isScreenSharing,
                placeholderText = tile.name,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f),
                    modifier = Modifier.size(58.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = tile.name.trim().take(2).uppercase(),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                if (!tile.isConnected && !tile.isSelf) {
                    Text(
                        text = strings.ringingLan,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.68f)
                    )
                }
            }
        }

        // Top badges (Pin / Screen Share / Raised Hand)
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (tile.isHandRaised) {
                Surface(color = Color(0xFFF59E0B), shape = CircleShape) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Default.PanTool,
                            contentDescription = strings.handRaisedLabel,
                            tint = Color.Black,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }
            if (tile.isScreenSharing) {
                Surface(color = MaterialTheme.colorScheme.primary, shape = CircleShape) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Default.PresentToAll,
                            contentDescription = strings.screenSharingBadge,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = strings.screenSharingBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
            }
            if (isPinned) {
                Surface(color = Color.Black.copy(alpha = 0.65f), shape = CircleShape) {
                    Icon(
                        Icons.Default.PushPin,
                        contentDescription = null,
                        tint = StatusOnline,
                        modifier = Modifier
                            .padding(5.dp)
                            .size(13.dp)
                    )
                }
            }
        }

        // Bottom Name & Status Pill
        LiquidGlassSurface(
            darkOverlayMode = true,
            shape = CircleShape,
            elevation = 2.dp,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(8.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                PulseStatusDot(
                    isOnline = tile.isConnected,
                    activeColor = StatusOnline,
                    inactiveColor = StatusCryAlert,
                    size = 7.dp
                )
                Text(
                    text = tile.name,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (tile.isMicMuted) {
                    Icon(
                        Icons.Default.MicOff,
                        contentDescription = strings.muteLabel,
                        tint = Color(0xFFF87171),
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun FloatingReactionsOverlay(
    reactions: List<CallReactionUi>,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = reactions.isNotEmpty(),
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.End
        ) {
            reactions.takeLast(4).forEach { r ->
                androidx.compose.runtime.key(r.id) {
                    LiquidGlassSurface(
                        darkOverlayMode = true,
                        shape = RoundedCornerShape(18.dp),
                        elevation = 4.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(text = r.emoji, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = r.senderName,
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InCallChatBottomSheet(
    messages: List<InCallChatBubble>,
    onSendMessage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var draft by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(strings.inCallChatLabel, style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = strings.closeBtn)
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 140.dp, max = 300.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(messages, key = { it.id }) { bubble ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (bubble.isMine) Arrangement.End else Arrangement.Start
                    ) {
                        Surface(
                            color = if (bubble.isMine) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                if (!bubble.isMine) {
                                    Text(
                                        text = bubble.senderName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Text(text = bubble.text, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = { Text(strings.inCallChatPlaceholder) },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("in_call_chat_input")
                )
                IconButton(
                    onClick = {
                        if (draft.isNotBlank()) {
                            onSendMessage(draft)
                            draft = ""
                        }
                    },
                    enabled = draft.isNotBlank(),
                    modifier = Modifier.testTag("in_call_chat_send_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = strings.sendBtn)
                }
            }
        }
    }
}

@Composable
fun AddParticipantToCallDialog(
    availablePeers: List<PeerDevice>,
    onInvitePeer: (PeerDevice) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.addPersonLabel) },
        text = {
            if (availablePeers.isEmpty()) {
                Text(strings.noOnlinePeersHint, style = MaterialTheme.typography.bodyMedium)
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(availablePeers, key = { it.deviceId }) { peer ->
                        OutlinedCard(
                            onClick = {
                                onInvitePeer(peer)
                                onDismiss()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(peer.nickname, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        text = "${peer.ipAddress}:${peer.port}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(
                                    Icons.Default.PersonAdd,
                                    contentDescription = strings.addPersonLabel,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.closeBtn)
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StartGroupCallDialog(
    peers: List<PeerDevice>,
    onStartGroupCall: (selectedPeers: List<PeerDevice>, isVideo: Boolean, groupName: String?) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    val candidates = remember(peers) {
        peers.filter { it.isOnline && it.role != DeviceRole.BABY_STATION }
    }
    var groupName by remember { mutableStateOf("") }
    val selectedIds = remember { mutableStateListOf<String>() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.startGroupCallTitle) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = groupName,
                    onValueChange = { groupName = it },
                    label = { Text(strings.groupNameHint) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("group_call_name_input")
                )
                Text(
                    text = strings.selectMembersPrompt,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (candidates.isEmpty()) {
                    Text(strings.noOnlinePeersHint, style = MaterialTheme.typography.bodySmall)
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(candidates, key = { it.deviceId }) { peer ->
                            val checked = selectedIds.contains(peer.deviceId)
                            Surface(
                                onClick = {
                                    if (checked) selectedIds.remove(peer.deviceId)
                                    else selectedIds.add(peer.deviceId)
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = if (checked) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                                }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = if (checked) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                        contentDescription = null,
                                        tint = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(peer.nickname, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            peer.ipAddress,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val chosen = candidates.filter { selectedIds.contains(it.deviceId) }
                FilledTonalButton(
                    onClick = {
                        onStartGroupCall(chosen, false, groupName.trim().ifBlank { null })
                        onDismiss()
                    },
                    enabled = chosen.isNotEmpty(),
                    modifier = Modifier.testTag("start_group_voice_button")
                ) {
                    Icon(Icons.Default.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = strings.audioBtn,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Button(
                    onClick = {
                        onStartGroupCall(chosen, true, groupName.trim().ifBlank { null })
                        onDismiss()
                    },
                    enabled = chosen.isNotEmpty(),
                    modifier = Modifier.testTag("start_group_video_button")
                ) {
                    Icon(Icons.Default.Videocam, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = strings.videoBtn,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.cancelBtn, maxLines = 1, softWrap = false)
            }
        }
    )
}
