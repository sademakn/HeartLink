package com.example.ui.screens

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Http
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.core.model.ActiveLanCallRoom
import com.example.core.model.AppLanguage
import com.example.core.model.DeviceRole
import com.example.core.model.PeerDevice
import com.example.data.local.DeviceIdentity
import com.example.network.discovery.LocalLanInterface
import com.example.network.discovery.NetworkUtils
import com.example.network.share.HostedLanFile
import com.example.ui.components.HttpFileShareDialog
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.LiquidGlassSurface
import com.example.ui.components.MonogramGlassAvatar
import com.example.ui.components.PermissionStatusBanner
import com.example.ui.components.PulseStatusDot
import com.example.ui.components.WebLinkShareDialog
import com.example.ui.components.copyToClipboard
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.StatusOffline
import com.example.ui.theme.StatusOnline
import kotlinx.coroutines.delay

@Composable
fun IntercomScreen(
    identity: DeviceIdentity,
    localIp: String,
    localInterfaces: List<LocalLanInterface> = emptyList(),
    directConnectLink: String = "",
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
    fileHubUrl: String = "",
    hostedFiles: List<HostedLanFile> = emptyList(),
    buildHostedFileUrl: (HostedLanFile) -> String = { "" },
    onAddHostedFiles: (List<Uri>) -> Unit = {},
    onAddHostedFolder: (Uri) -> Unit = {},
    onRemoveHostedFile: (String) -> Unit = {},
    onClearHostedFiles: () -> Unit = {},
    onSuppressAutoPip: () -> Unit = {},
    bottomContentPadding: Dp = 16.dp,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    var showManualIpDialog by remember { mutableStateOf(false) }
    var showEditNicknameDialog by remember { mutableStateOf(false) }
    var showWebLinkDialog by remember { mutableStateOf(false) }
    var showHttpFileShareDialog by remember { mutableStateOf(false) }
    var showGroupCallDialog by remember { mutableStateOf(false) }
    var showExitDialog by remember { mutableStateOf(false) }
    var peerToRename by remember { mutableStateOf<PeerDevice?>(null) }

    val savedPeers = remember(peers) { peers.filter { it.isSaved } }
    val nearbyPeers = remember(peers) { peers.filter { !it.isSaved } }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 14.dp, end = 16.dp, bottom = bottomContentPadding),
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
                localInterfaces = localInterfaces,
                directConnectLink = directConnectLink,
                signalingPort = signalingPort,
                isBroadcasting = isBroadcasting,
                onEditNickname = { showEditNicknameDialog = true }
            )
        }

        // Quick Actions & LAN Sharing Header
        item(key = "quick_actions_header") {
            SectionHeader(
                title = strings.sectionQuickActions,
                count = 5
            )
        }

        // 2x2 Tactile Action Tiles (Group Call, Web / iOS Link, Manual IP, Scan LAN) + HTTP File Server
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
                LiquidGlassCard(
                    onClick = { showHttpFileShareDialog = true },
                    shape = MaterialTheme.shapes.medium,
                    accentColor = MaterialTheme.colorScheme.primary,
                    highlighted = hostedFiles.isNotEmpty(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .testTag("http_file_share_button")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        MonogramGlassAvatar(
                            name = "HTTP",
                            accentColor = MaterialTheme.colorScheme.primary,
                            secondaryColor = MaterialTheme.colorScheme.secondary,
                            size = 42.dp,
                            shape = RoundedCornerShape(13.dp)
                        ) {
                            Icon(
                                imageVector = if (hostedFiles.isNotEmpty()) Icons.Default.Http else Icons.Default.FolderOpen,
                                contentDescription = strings.httpFileShareBtn,
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.httpFileShareBtn,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (hostedFiles.isNotEmpty()) {
                                    "${hostedFiles.size} ${strings.filesHostedBadge} • HTTP /files"
                                } else {
                                    strings.hostedFilesHubLinkLabel
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (hostedFiles.isNotEmpty()) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (hostedFiles.isNotEmpty()) {
                            Surface(
                                color = MaterialTheme.colorScheme.primary,
                                shape = CircleShape
                            ) {
                                Text(
                                    text = hostedFiles.size.toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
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
                    onDelete = { onDeleteDevice(peer.deviceId) },
                    modifier = Modifier.animateItem()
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
                    onDelete = null,
                    modifier = Modifier.animateItem()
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

    if (showHttpFileShareDialog) {
        HttpFileShareDialog(
            fileHubUrl = fileHubUrl,
            hostedFiles = hostedFiles,
            buildDirectFileUrl = buildHostedFileUrl,
            onAddFiles = onAddHostedFiles,
            onAddFolder = onAddHostedFolder,
            onRemoveFile = onRemoveHostedFile,
            onClearAll = onClearHostedFiles,
            onSuppressAutoPip = onSuppressAutoPip,
            onDismiss = { showHttpFileShareDialog = false }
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
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "HearthLink",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                PulseStatusDot(
                    isOnline = isActive,
                    activeColor = StatusOnline,
                    inactiveColor = StatusOffline,
                    size = 7.dp
                )
                Text(
                    text = lanBadge,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LiquidGlassSurface(
                onClick = onToggleLanguage,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .heightIn(min = 42.dp)
                    .testTag("quick_language_toggle")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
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

            LiquidGlassSurface(
                onClick = onOpenSettings,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .size(42.dp)
                    .testTag("settings_button")
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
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

            LiquidGlassSurface(
                onClick = onExitClick,
                accentColor = MaterialTheme.colorScheme.error,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .size(42.dp)
                    .testTag("exit_app_button")
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DeviceIdentityCard(
    identity: DeviceIdentity,
    localIp: String,
    localInterfaces: List<LocalLanInterface>,
    directConnectLink: String,
    signalingPort: Int,
    isBroadcasting: Boolean,
    onEditNickname: () -> Unit
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val hasHotspot = localInterfaces.any { it.isHotspotOrAp }
    var copiedDirectLink by remember { mutableStateOf(false) }

    androidx.compose.runtime.LaunchedEffect(copiedDirectLink) {
        if (copiedDirectLink) {
            delay(1800)
            copiedDirectLink = false
        }
    }

    LiquidGlassCard(
        shape = MaterialTheme.shapes.large,
        accentColor = MaterialTheme.colorScheme.primary,
        highlighted = isBroadcasting,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MonogramGlassAvatar(
                    name = identity.nickname,
                    accentColor = MaterialTheme.colorScheme.primary,
                    secondaryColor = MaterialTheme.colorScheme.secondary,
                    size = 48.dp,
                    shape = RoundedCornerShape(15.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Wifi,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(23.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = identity.nickname,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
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
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    color = if (isBroadcasting) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    shape = CircleShape
                ) {
                    Text(
                        text = if (isBroadcasting) "mDNS + UDP" else "LAN",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isBroadcasting) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }

                if (hasHotspot) {
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        shape = CircleShape
                    ) {
                        Text(
                            text = strings.hotspotModeBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                if (directConnectLink.isNotBlank()) {
                    Surface(
                        onClick = {
                            copyToClipboard(context, directConnectLink)
                            copiedDirectLink = true
                        },
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        shape = CircleShape,
                        modifier = Modifier.testTag("copy_direct_connect_link_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = if (copiedDirectLink) Icons.Default.Check else Icons.Default.ContentCopy,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = if (copiedDirectLink) strings.connectLinkCopiedToast else strings.copyConnectLinkBtn,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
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
}

@Composable
private fun ActionTile(
    icon: ImageVector,
    label: String,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    LiquidGlassCard(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        accentColor = accentColor,
        modifier = modifier.heightIn(min = 88.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Surface(
                shape = CircleShape,
                color = accentColor.copy(alpha = 0.14f),
                modifier = Modifier.size(38.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = accentColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Spacer(Modifier.height(7.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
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
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
        LiquidGlassSurface(
            shape = CircleShape,
            elevation = 0.dp
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun EmptyDevicesCard(title: String, subtitle: String) {
    LiquidGlassCard(
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PeerDeviceCard(
    peer: PeerDevice,
    onVideoCall: () -> Unit,
    onAudioCall: () -> Unit,
    onChat: () -> Unit,
    onWatchBaby: () -> Unit,
    onSave: (() -> Unit)?,
    onRename: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    var menuExpanded by remember { mutableStateOf(false) }

    LiquidGlassCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("peer_card_${peer.deviceId}"),
        shape = MaterialTheme.shapes.large,
        accentColor = if (peer.isOnline) MaterialTheme.colorScheme.primary else null,
        highlighted = false
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val (c1, c2) = when (peer.role) {
                    DeviceRole.BABY_STATION -> MaterialTheme.colorScheme.secondary to MaterialTheme.colorScheme.tertiary
                    DeviceRole.TV_RECEIVER -> MaterialTheme.colorScheme.tertiary to MaterialTheme.colorScheme.primary
                    DeviceRole.INTERCOM -> MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.secondary
                }
                MonogramGlassAvatar(
                    name = peer.nickname,
                    accentColor = c1,
                    secondaryColor = c2,
                    size = 46.dp,
                    shape = RoundedCornerShape(14.dp),
                    iconContent = if (peer.role != DeviceRole.INTERCOM) {
                        {
                            Icon(
                                imageVector = if (peer.role == DeviceRole.BABY_STATION) Icons.Default.ChildCare else Icons.Default.Tv,
                                contentDescription = peer.role.name,
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    } else null
                )

                Spacer(Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = peer.nickname,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(Modifier.width(6.dp))
                        PulseStatusDot(
                            isOnline = peer.isOnline,
                            activeColor = StatusOnline,
                            inactiveColor = StatusOffline,
                            size = 8.dp
                        )
                    }
                    Text(
                        text = "${peer.ipAddress}:${peer.port} • ${if (peer.isOnline) strings.online else strings.offline}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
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

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (peer.role == DeviceRole.BABY_STATION) {
                    Button(
                        onClick = onWatchBaby,
                        enabled = peer.isOnline,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        modifier = Modifier.widthIn(min = 140.dp)
                    ) {
                        Icon(Icons.Default.ChildCare, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = strings.monitorNurseryBtn,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    Button(
                        onClick = onVideoCall,
                        enabled = peer.isOnline,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        modifier = Modifier.widthIn(min = 108.dp)
                    ) {
                        Icon(Icons.Default.Videocam, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = strings.videoBtn,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    FilledTonalButton(
                        onClick = onAudioCall,
                        enabled = peer.isOnline,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        modifier = Modifier.widthIn(min = 104.dp)
                    ) {
                        Icon(Icons.Default.Call, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = strings.audioBtn,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    FilledTonalIconButton(
                        onClick = onChat,
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("peer_chat_button_${peer.deviceId}")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = strings.tabChats)
                    }
                }

                onSave?.let {
                    AssistChip(
                        onClick = it,
                        label = {
                            Text(
                                text = strings.saveBtn,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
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
    val valid = NetworkUtils.parseConnectInput(ipText) != null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.manualIpTitle) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    strings.manualIpMultiRouterHint,
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedTextField(
                    value = ipText,
                    onValueChange = { ipText = it },
                    label = { Text(strings.ipv4Label) },
                    placeholder = { Text("192.168.43.1 / hearthlink://connect?...") },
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
