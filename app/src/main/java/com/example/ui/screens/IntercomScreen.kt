package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.model.ActiveLanCallRoom
import com.example.core.model.AppLanguage
import com.example.core.model.DeviceRole
import com.example.core.model.PeerDevice
import com.example.data.local.DeviceIdentity
import com.example.network.discovery.NetworkUtils
import com.example.ui.components.PermissionStatusBanner
import com.example.ui.components.WebLinkShareDialog
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.StatusOffline
import com.example.ui.theme.StatusOnline

@Composable
fun IntercomScreen(
    identity: DeviceIdentity,
    localIp: String,
    signalingPort: Int,
    webCallUrl: String,
    webConnected: Boolean,
    isBroadcasting: Boolean,
    isScanning: Boolean,
    peers: List<PeerDevice>,
    activeLanGroupCalls: List<ActiveLanCallRoom>,
    manualIpStatus: String?,
    isPingingManualIp: Boolean,
    onRefreshDiscovery: () -> Unit,
    onUpdateNickname: (String) -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit,
    onOpenSettings: () -> Unit,
    onConnectManualIp: (String, String) -> Unit,
    onClearManualIpStatus: () -> Unit,
    onSaveDevice: (PeerDevice, String?) -> Unit,
    onRenameDevice: (String, String) -> Unit,
    onDeleteDevice: (String) -> Unit,
    onStartCall: (PeerDevice, Boolean) -> Unit,
    onStartGroupCall: (List<PeerDevice>, Boolean, String?, String?) -> Unit,
    onJoinLanGroupCall: (ActiveLanCallRoom) -> Unit,
    onOpenChat: (PeerDevice) -> Unit,
    onConnectBabyFeed: (PeerDevice) -> Unit,
    onExitApp: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    var showManualIpDialog by remember { mutableStateOf(false) }
    var showEditNicknameDialog by remember { mutableStateOf(false) }
    var showWebLinkDialog by remember { mutableStateOf(false) }
    var showGroupCallDialog by remember { mutableStateOf(false) }
    var showExitDialog by remember { mutableStateOf(false) }
    var peerToRename by remember { mutableStateOf<PeerDevice?>(null) }

    val savedPeers = remember(peers) { peers.filter { it.isSaved } }
    val nearbyPeers = remember(peers) { peers.filter { !it.isSaved } }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Studio Header Bar
        item(key = "studio_header") {
            StudioTopHeader(
                language = identity.language,
                isActive = isBroadcasting || isScanning,
                lanBadge = strings.lanOnlyBadge,
                onToggleLanguage = {
                    val next = if (identity.language == AppLanguage.EN) AppLanguage.FA else AppLanguage.EN
                    onSelectLanguage(next)
                },
                onOpenSettings = onOpenSettings,
                onExitClick = { showExitDialog = true }
            )
        }

        item(key = "permission_banner") {
            PermissionStatusBanner()
        }

        // Local Device Identity & LAN IP Card
        item(key = "device_identity") {
            DeviceIdentityCard(
                identity = identity,
                localIp = localIp,
                signalingPort = signalingPort,
                isBroadcasting = isBroadcasting,
                onEditNickname = { showEditNicknameDialog = true }
            )
        }

        // 2x2 Tactile Action Tiles (Group Call, Web / iOS Link, Manual IP, Scan LAN)
        item(key = "quick_actions") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ActionTile(
                        icon = Icons.Default.Groups,
                        label = strings.groupCallBtn,
                        accentColor = MaterialTheme.colorScheme.primary,
                        onClick = { showGroupCallDialog = true },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("group_call_button")
                    )
                    ActionTile(
                        icon = Icons.Default.QrCode2,
                        label = strings.webLinkBtn,
                        accentColor = MaterialTheme.colorScheme.secondary,
                        onClick = { showWebLinkDialog = true },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("web_link_button")
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ActionTile(
                        icon = Icons.Default.AddLink,
                        label = strings.manualIpBtn,
                        accentColor = MaterialTheme.colorScheme.tertiary,
                        onClick = { showManualIpDialog = true },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("manual_ip_button")
                    )
                    ActionTile(
                        icon = Icons.Default.Refresh,
                        label = strings.scanLanDesc,
                        accentColor = MaterialTheme.colorScheme.primary,
                        onClick = onRefreshDiscovery,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("refresh_lan_button")
                    )
                }
            }
        }

        if (activeLanGroupCalls.isNotEmpty()) {
            item(key = "live_lan_group_calls") {
                LiveGroupCallsCard(
                    rooms = activeLanGroupCalls,
                    onJoinRoom = onJoinLanGroupCall
                )
            }
        }

        // Saved Family Contacts
        item(key = "saved_header") {
            SectionHeader(
                title = strings.savedDevicesTitle,
                count = savedPeers.size
            )
        }

        if (savedPeers.isEmpty()) {
            item(key = "saved_empty") {
                EmptyDevicesCard(
                    title = strings.noSavedDevicesTitle,
                    subtitle = strings.noSavedDevicesSub
                )
            }
        } else {
            items(savedPeers, key = { it.deviceId }) { peer ->
                PeerDeviceCard(
                    peer = peer,
                    onVideoCall = { onStartCall(peer, true) },
                    onAudioCall = { onStartCall(peer, false) },
                    onChat = { onOpenChat(peer) },
                    onWatchBaby = { onConnectBabyFeed(peer) },
                    onSave = null,
                    onRename = { peerToRename = peer },
                    onDelete = { onDeleteDevice(peer.deviceId) }
                )
            }
        }

        // Nearby Discovered LAN Peers
        item(key = "nearby_header") {
            SectionHeader(
                title = strings.nearbyDevicesTitle,
                count = nearbyPeers.size
            )
        }

        if (nearbyPeers.isEmpty()) {
            item(key = "nearby_empty") {
                EmptyDevicesCard(
                    title = strings.scanningLanTitle,
                    subtitle = strings.scanningLanSub
                )
            }
        } else {
            items(nearbyPeers, key = { it.deviceId }) { peer ->
                PeerDeviceCard(
                    peer = peer,
                    onVideoCall = { onStartCall(peer, true) },
                    onAudioCall = { onStartCall(peer, false) },
                    onChat = { onOpenChat(peer) },
                    onWatchBaby = { onConnectBabyFeed(peer) },
                    onSave = { onSaveDevice(peer, null) },
                    onRename = null,
                    onDelete = null
                )
            }
        }
    }

    if (showGroupCallDialog) {
        StartGroupCallDialog(
            peers = peers,
            onStartGroupCall = { chosen, isVideo, title ->
                onStartGroupCall(chosen, isVideo, null, title)
            },
            onDismiss = { showGroupCallDialog = false }
        )
    }

    if (showWebLinkDialog) {
        WebLinkShareDialog(
            title = strings.webLinkDialogTitle,
            description = strings.webLinkDialogBody,
            url = webCallUrl,
            isGuestConnected = webConnected,
            onDismiss = { showWebLinkDialog = false }
        )
    }

    if (showManualIpDialog) {
        ManualIpDialog(
            statusMessage = manualIpStatus,
            isChecking = isPingingManualIp,
            onDismiss = {
                onClearManualIpStatus()
                showManualIpDialog = false
            },
            onConnect = { ip, label -> onConnectManualIp(ip, label) }
        )
    }

    if (showEditNicknameDialog) {
        EditNameDialog(
            title = strings.editNicknameTitle,
            initialName = identity.nickname,
            onDismiss = { showEditNicknameDialog = false },
            onConfirm = {
                onUpdateNickname(it)
                showEditNicknameDialog = false
            }
        )
    }

    peerToRename?.let { target ->
        EditNameDialog(
            title = strings.renameBtn,
            initialName = target.nickname,
            onDismiss = { peerToRename = null },
            onConfirm = {
                onRenameDevice(target.deviceId, it)
                peerToRename = null
            }
        )
    }

    if (showExitDialog) {
        AlertDialog(
            onDismissRequest = { showExitDialog = false },
            title = { Text(strings.exitConfirmTitle) },
            text = {
                Text(
                    strings.exitConfirmBody,
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showExitDialog = false
                        onExitApp()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier.testTag("confirm_exit_button")
                ) {
                    Text(strings.exitConfirmBtn)
                }
            },
            dismissButton = {
                TextButton(onClick = { showExitDialog = false }) {
                    Text(strings.cancelBtn)
                }
            }
        )
    }
}

@Composable
private fun StudioTopHeader(
    language: AppLanguage,
    isActive: Boolean,
    lanBadge: String,
    onToggleLanguage: () -> Unit,
    onOpenSettings: () -> Unit,
    onExitClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(
                text = "HearthLink",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (isActive) StatusOnline else StatusOffline)
                )
                Text(
                    text = lanBadge,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                onClick = onToggleLanguage,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("quick_language_toggle")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Language,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (language == AppLanguage.EN) "FA" else "EN",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Surface(
                onClick = onOpenSettings,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("settings_button")
            ) {
                Box(
                    modifier = Modifier.padding(8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = "Settings",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Surface(
                onClick = onExitClick,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("exit_app_button")
            ) {
                Box(
                    modifier = Modifier.padding(8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PowerSettingsNew,
                        contentDescription = "Exit",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun DeviceIdentityCard(
    identity: DeviceIdentity,
    localIp: String,
    signalingPort: Int,
    isBroadcasting: Boolean,
    onEditNickname: () -> Unit
) {
    val strings = LocalAppStrings.current
    OutlinedCard(
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(46.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Wifi,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = identity.nickname,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        IconButton(
                            onClick = onEditNickname,
                            modifier = Modifier
                                .size(32.dp)
                                .testTag("edit_nickname_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = strings.editNicknameTitle,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Text(
                        text = "${strings.localIpLabel}: $localIp:$signalingPort",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Surface(
                color = if (isBroadcasting) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                shape = CircleShape
            ) {
                Text(
                    text = if (isBroadcasting) "mDNS" else "LAN",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isBroadcasting) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}

@Composable
private fun ActionTile(
    icon: ImageVector,
    label: String,
    accentColor: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedCard(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        modifier = modifier.height(82.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = accentColor,
                modifier = Modifier.size(24.dp)
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun SectionHeader(title: String, count: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = CircleShape
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
            )
        }
    }
}

@Composable
private fun EmptyDevicesCard(title: String, subtitle: String) {
    OutlinedCard(
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Wifi,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun PeerDeviceCard(
    peer: PeerDevice,
    onVideoCall: () -> Unit,
    onAudioCall: () -> Unit,
    onChat: () -> Unit,
    onWatchBaby: () -> Unit,
    onSave: (() -> Unit)?,
    onRename: (() -> Unit)?,
    onDelete: (() -> Unit)?
) {
    val strings = LocalAppStrings.current
    var menuExpanded by remember { mutableStateOf(false) }

    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("peer_card_${peer.deviceId}"),
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (peer.role == DeviceRole.BABY_STATION) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.primaryContainer
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = when (peer.role) {
                            DeviceRole.BABY_STATION -> Icons.Default.ChildCare
                            DeviceRole.TV_RECEIVER -> Icons.Default.Tv
                            DeviceRole.INTERCOM -> Icons.Default.Videocam
                        },
                        contentDescription = peer.role.name,
                        tint = if (peer.role == DeviceRole.BABY_STATION) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        }
                    )
                }

                Spacer(Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = peer.nickname,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (peer.isOnline) StatusOnline else StatusOffline)
                        )
                    }
                    Text(
                        text = "${peer.ipAddress}:${peer.port} • ${if (peer.isOnline) strings.online else strings.offline}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (onRename != null || onDelete != null) {
                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = null)
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            onRename?.let {
                                DropdownMenuItem(
                                    text = { Text(strings.renameBtn) },
                                    leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        it()
                                    }
                                )
                            }
                            onDelete?.let {
                                DropdownMenuItem(
                                    text = { Text(strings.removeBtn) },
                                    leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        it()
                                    }
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (peer.role == DeviceRole.BABY_STATION) {
                    Button(
                        onClick = onWatchBaby,
                        enabled = peer.isOnline,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.ChildCare, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.monitorNurseryBtn)
                    }
                } else {
                    Button(
                        onClick = onVideoCall,
                        enabled = peer.isOnline,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Videocam, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.videoBtn)
                    }
                    FilledTonalButton(
                        onClick = onAudioCall,
                        enabled = peer.isOnline
                    ) {
                        Icon(Icons.Default.Call, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.audioBtn)
                    }
                    FilledTonalIconButton(
                        onClick = onChat,
                        modifier = Modifier.testTag("peer_chat_button_${peer.deviceId}")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = strings.tabChats)
                    }
                }

                onSave?.let {
                    AssistChip(
                        onClick = it,
                        label = { Text(strings.saveBtn) },
                        leadingIcon = {
                            Icon(
                                Icons.Default.BookmarkAdd,
                                contentDescription = strings.saveBtn,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ManualIpDialog(
    statusMessage: String?,
    isChecking: Boolean,
    onDismiss: () -> Unit,
    onConnect: (String, String) -> Unit
) {
    val strings = LocalAppStrings.current
    var ipText by remember { mutableStateOf("192.168.1.") }
    var nameText by remember { mutableStateOf("") }
    val valid = NetworkUtils.parseIpv4AndPort(ipText) != null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.manualIpTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    strings.manualIpHint,
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedTextField(
                    value = ipText,
                    onValueChange = { ipText = it },
                    label = { Text(strings.ipv4Label) },
                    placeholder = { Text("192.168.1.14") },
                    singleLine = true,
                    isError = ipText.isNotBlank() && !valid,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("manual_ip_input")
                )
                OutlinedTextField(
                    value = nameText,
                    onValueChange = { nameText = it },
                    label = { Text(strings.nicknameOptionalLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (!statusMessage.isNullOrBlank()) {
                    Text(
                        text = statusMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConnect(ipText, nameText) },
                enabled = valid && !isChecking,
                modifier = Modifier.testTag("manual_ip_confirm_button")
            ) {
                Text(if (isChecking) strings.pingingBtn else strings.verifyAddBtn)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.closeBtn)
            }
        }
    )
}

@Composable
private fun EditNameDialog(
    title: String,
    initialName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val strings = LocalAppStrings.current
    var text by remember { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(strings.nicknameLabel) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(text) },
                enabled = text.trim().isNotEmpty()
            ) {
                Text(strings.saveBtn)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.cancelBtn) }
        }
    )
}
