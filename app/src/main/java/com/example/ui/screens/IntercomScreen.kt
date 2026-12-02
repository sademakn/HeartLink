package com.example.ui.screens

import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.model.DeviceRole
import com.example.core.model.PeerDevice
import com.example.data.local.DeviceIdentity
import com.example.network.discovery.NetworkUtils
import com.example.ui.components.PermissionStatusBanner
import com.example.ui.theme.StatusOffline
import com.example.ui.theme.StatusOnline

@Composable
fun IntercomScreen(
    identity: DeviceIdentity,
    localIp: String,
    isBroadcasting: Boolean,
    isScanning: Boolean,
    peers: List<PeerDevice>,
    manualIpStatus: String?,
    isPingingManualIp: Boolean,
    onRefreshDiscovery: () -> Unit,
    onUpdateNickname: (String) -> Unit,
    onEnableTvMode: () -> Unit,
    onConnectManualIp: (String, String) -> Unit,
    onClearManualIpStatus: () -> Unit,
    onSaveDevice: (PeerDevice, String?) -> Unit,
    onRenameDevice: (String, String) -> Unit,
    onDeleteDevice: (String) -> Unit,
    onStartCall: (PeerDevice, Boolean) -> Unit,
    onConnectBabyFeed: (PeerDevice) -> Unit,
    onExitApp: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showManualIpDialog by remember { mutableStateOf(false) }
    var showEditNicknameDialog by remember { mutableStateOf(false) }
    var showExitDialog by remember { mutableStateOf(false) }
    var peerToRename by remember { mutableStateOf<PeerDevice?>(null) }

    val savedPeers = remember(peers) { peers.filter { it.isSaved } }
    val nearbyPeers = remember(peers) { peers.filter { !it.isSaved } }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            PermissionStatusBanner()
        }

        // Hero Home Identity & LAN Mesh Card
        item {
            HomeMeshHeroCard(
                identity = identity,
                localIp = localIp,
                isBroadcasting = isBroadcasting,
                isScanning = isScanning,
                onEditNickname = { showEditNicknameDialog = true },
                onRefresh = onRefreshDiscovery,
                onManualIp = { showManualIpDialog = true },
                onEnableTvMode = onEnableTvMode,
                onExitClick = { showExitDialog = true }
            )
        }

        // Saved Family Contacts
        item {
            SectionHeader(
                title = "Saved Family Devices",
                count = savedPeers.size
            )
        }

        if (savedPeers.isEmpty()) {
            item {
                EmptyDevicesCard(
                    title = "No saved devices yet",
                    subtitle = "Nearby phones on your Wi-Fi will appear below. Tap Save Device or add a device by IP."
                )
            }
        } else {
            items(savedPeers, key = { it.deviceId }) { peer ->
                PeerDeviceCard(
                    peer = peer,
                    onVideoCall = { onStartCall(peer, true) },
                    onAudioCall = { onStartCall(peer, false) },
                    onWatchBaby = { onConnectBabyFeed(peer) },
                    onSave = null,
                    onRename = { peerToRename = peer },
                    onDelete = { onDeleteDevice(peer.deviceId) }
                )
            }
        }

        // Nearby Discovered LAN Peers
        item {
            SectionHeader(
                title = "Nearby on Home Wi-Fi",
                count = nearbyPeers.size
            )
        }

        if (nearbyPeers.isEmpty()) {
            item {
                EmptyDevicesCard(
                    title = "Scanning _homeintercom._tcp. on LAN",
                    subtitle = "Open HearthLink on another phone or Android TV on the same Wi-Fi, or use Manual IP if your router blocks mDNS."
                )
            }
        } else {
            items(nearbyPeers, key = { it.deviceId }) { peer ->
                PeerDeviceCard(
                    peer = peer,
                    onVideoCall = { onStartCall(peer, true) },
                    onAudioCall = { onStartCall(peer, false) },
                    onWatchBaby = { onConnectBabyFeed(peer) },
                    onSave = { onSaveDevice(peer, null) },
                    onRename = null,
                    onDelete = null
                )
            }
        }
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
            title = "Your Device Nickname",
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
            title = "Rename Saved Device",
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
            title = { Text("Exit HearthLink?") },
            text = {
                Text(
                    "This closes the app completely and stops all background LAN discovery, baby monitoring, and incoming call services.",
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
                    Text("Exit App")
                }
            },
            dismissButton = {
                TextButton(onClick = { showExitDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun HomeMeshHeroCard(
    identity: DeviceIdentity,
    localIp: String,
    isBroadcasting: Boolean,
    isScanning: Boolean,
    onEditNickname: () -> Unit,
    onRefresh: () -> Unit,
    onManualIp: () -> Unit,
    onEnableTvMode: () -> Unit,
    onExitClick: () -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.large,
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(144.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_home_mesh_banner_1796242279631),
                    contentDescription = "Local Wi-Fi home intercom mesh",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = 0.15f),
                                    Color.Black.copy(alpha = 0.72f)
                                )
                            )
                        )
                )
                Surface(
                    onClick = onExitClick,
                    color = Color.Black.copy(alpha = 0.62f),
                    shape = CircleShape,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp)
                        .testTag("exit_app_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.PowerSettingsNew,
                            contentDescription = "Exit App",
                            tint = Color(0xFFFF7B7B),
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "Exit",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.55f),
                        shape = CircleShape
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (isBroadcasting || isScanning) StatusOnline else StatusOffline)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "LAN ONLY • NO CLOUD",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                        }
                    }
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = identity.nickname,
                            style = MaterialTheme.typography.headlineSmall,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                        IconButton(
                            onClick = onEditNickname,
                            modifier = Modifier.testTag("edit_nickname_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = "Edit device nickname",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Text(
                        text = "Local IP: $localIp:8989",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = onManualIp,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("manual_ip_button")
                ) {
                    Icon(Icons.Default.AddLink, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Manual IP")
                }
                OutlinedButton(
                    onClick = onEnableTvMode,
                    modifier = Modifier.testTag("tv_mode_button")
                ) {
                    Icon(Icons.Default.Tv, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("TV Mode")
                }
                FilledTonalIconButton(
                    onClick = onRefresh,
                    modifier = Modifier.testTag("refresh_lan_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Scan LAN")
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, count: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground
        )
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = CircleShape
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun EmptyDevicesCard(title: String, subtitle: String) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Wifi,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
    onWatchBaby: () -> Unit,
    onSave: (() -> Unit)?,
    onRename: (() -> Unit)?,
    onDelete: (() -> Unit)?
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("peer_card_${peer.deviceId}"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
        )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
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
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(if (peer.isOnline) StatusOnline else StatusOffline)
                        )
                    }
                    Text(
                        text = "${peer.ipAddress}:${peer.port} • ${if (peer.isOnline) "Online" else "Offline"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (onRename != null || onDelete != null) {
                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "Device options")
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            onRename?.let {
                                DropdownMenuItem(
                                    text = { Text("Rename") },
                                    leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        it()
                                    }
                                )
                            }
                            onDelete?.let {
                                DropdownMenuItem(
                                    text = { Text("Remove") },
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
                        Text("Monitor Nursery")
                    }
                } else {
                    Button(
                        onClick = onVideoCall,
                        enabled = peer.isOnline,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Videocam, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Video")
                    }
                    FilledTonalButton(
                        onClick = onAudioCall,
                        enabled = peer.isOnline
                    ) {
                        Icon(Icons.Default.Call, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Audio")
                    }
                }

                onSave?.let {
                    AssistChip(
                        onClick = it,
                        label = { Text("Save") },
                        leadingIcon = {
                            Icon(
                                Icons.Default.BookmarkAdd,
                                contentDescription = "Save Device",
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        colors = AssistChipDefaults.assistChipColors()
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
    var ipText by remember { mutableStateOf("192.168.1.") }
    var nameText by remember { mutableStateOf("") }
    val valid = NetworkUtils.isValidIpv4(ipText)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Manual LAN IP Connect") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Use this if your Wi-Fi router blocks mDNS discovery.",
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedTextField(
                    value = ipText,
                    onValueChange = { ipText = it },
                    label = { Text("Device IPv4 Address") },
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
                    label = { Text("Nickname (Optional)") },
                    placeholder = { Text("Living Room") },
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
                Text(if (isChecking) "Pinging..." else "Verify & Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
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
    var text by remember { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Nickname") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(text) },
                enabled = text.trim().isNotEmpty()
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
