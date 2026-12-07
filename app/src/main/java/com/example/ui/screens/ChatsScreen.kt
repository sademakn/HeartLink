package com.example.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.core.model.ActiveLanCallRoom
import com.example.core.model.CallLogEntity
import com.example.core.model.ChatGroupEntity
import com.example.core.model.ChatMessageEntity
import com.example.core.model.DeviceRole
import com.example.core.model.PeerDevice
import com.example.data.local.ChatStorageStats
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.LiquidGlassSurface
import com.example.ui.components.LiquidSegmentedTabs
import com.example.ui.components.MonogramGlassAvatar
import com.example.ui.components.PulseStatusDot
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.StatusOffline
import com.example.ui.theme.StatusOnline
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ActiveChatThreadSelection(
    val threadId: String,
    val title: String,
    val isGroup: Boolean
)

private data class ConversationRowItem(
    val threadId: String,
    val title: String,
    val subtitle: String,
    val isGroup: Boolean,
    val isOnline: Boolean,
    val unreadCount: Int,
    val lastTimestamp: Long,
    val peer: PeerDevice?,
    val group: ChatGroupEntity?
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChatsScreen(
    myDeviceId: String,
    peers: List<PeerDevice>,
    groups: List<ChatGroupEntity>,
    allMessages: List<ChatMessageEntity>,
    callLogs: List<CallLogEntity>,
    activeLanGroupCalls: List<ActiveLanCallRoom>,
    storageStats: ChatStorageStats,
    retentionDays: Int,
    onOpenThread: (ActiveChatThreadSelection) -> Unit,
    onCreateGroup: (String, List<PeerDevice>) -> Unit,
    onStartDirectCall: (PeerDevice, Boolean) -> Unit,
    onStartGroupCall: (List<PeerDevice>, Boolean, String?, String?) -> Unit,
    onJoinLanGroupCall: (ActiveLanCallRoom) -> Unit,
    onClearAllMedia: () -> Unit,
    onClearAllChats: () -> Unit,
    onChangeRetentionDays: (Int) -> Unit,
    onClearCallLogs: () -> Unit,
    bottomContentPadding: Dp = 16.dp,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    var subTab by remember { mutableIntStateOf(0) } // 0 = Messages, 1 = Call Logs
    var showCreateGroupDialog by remember { mutableStateOf(false) }
    var showStorageDialog by remember { mutableStateOf(false) }
    var showStartGroupCallDialog by remember { mutableStateOf(false) }

    val conversations = remember(peers, groups, allMessages, myDeviceId) {
        val groupedByThread = allMessages.groupBy { it.threadId }
        val peerById = peers.associateBy { it.deviceId }
        val rows = mutableListOf<ConversationRowItem>()

        // 1. Groups
        groups.forEach { group ->
            val msgs = groupedByThread[group.groupId].orEmpty()
            val last = msgs.maxByOrNull { it.timestamp }
            val unread = msgs.count { !it.isRead && it.senderId != myDeviceId }
            val memberCount = group.memberIdsCsv.split(",").count { it.isNotBlank() }
            val preview = when {
                last == null -> "$memberCount ${strings.participantsLabel}"
                last.mediaType != "NONE" && last.text.isBlank() -> "${last.senderName}: [${last.mediaType}]"
                else -> "${last.senderName}: ${last.text}"
            }
            rows += ConversationRowItem(
                threadId = group.groupId,
                title = group.name,
                subtitle = preview,
                isGroup = true,
                isOnline = true,
                unreadCount = unread,
                lastTimestamp = last?.timestamp ?: group.updatedAt,
                peer = null,
                group = group
            )
        }

        // 2. Direct threads (existing messages + discovered peers)
        val directPeerIds = (
            peers.filter { it.role != DeviceRole.BABY_STATION }.map { it.deviceId } +
                allMessages.filter { !it.isGroup }.map { it.threadId }
            ).distinct()

        directPeerIds.forEach { peerId ->
            val peer = peerById[peerId]
            val msgs = groupedByThread[peerId].orEmpty()
            val last = msgs.maxByOrNull { it.timestamp }
            val unread = msgs.count { !it.isRead && it.senderId != myDeviceId }
            val title = peer?.nickname
                ?: msgs.firstOrNull { it.senderId == peerId }?.senderName
                ?: peerId.take(8)
            val preview = when {
                last == null -> peer?.ipAddress ?: strings.offline
                last.mediaType != "NONE" && last.text.isBlank() -> "[${last.mediaType}]"
                else -> last.text
            }
            rows += ConversationRowItem(
                threadId = peerId,
                title = title,
                subtitle = preview,
                isGroup = false,
                isOnline = peer?.isOnline == true,
                unreadCount = unread,
                lastTimestamp = last?.timestamp ?: (peer?.lastSeenAt ?: 0L),
                peer = peer,
                group = null
            )
        }

        rows.sortedByDescending { it.lastTimestamp }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 14.dp, end = 16.dp, bottom = bottomContentPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header Row (wraps cleanly on narrow screens / large font scales)
        item(key = "chats_header") {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = strings.tabChats,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    LiquidGlassSurface(
                        onClick = { showStorageDialog = true },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.testTag("chat_storage_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Default.Storage,
                                contentDescription = strings.storageManagerTitle,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "${formatBytesCompact(storageStats.usedBytes)} / 2 GB",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    FilledTonalButton(
                        onClick = { showCreateGroupDialog = true },
                        modifier = Modifier.testTag("new_chat_group_button")
                    ) {
                        Icon(Icons.Default.GroupAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = strings.newGroupBtn,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Prominent Temporary Media & 30-day / 2 GB Storage Guardrail Notice
        item(key = "storage_warning_banner") {
            val animatedStorageProgress by animateFloatAsState(
                targetValue = storageStats.usageFraction.coerceIn(0f, 1f),
                animationSpec = tween(450),
                label = "chat_storage_progress"
            )
            LiquidGlassCard(
                shape = MaterialTheme.shapes.large,
                accentColor = MaterialTheme.colorScheme.secondary,
                highlighted = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("chat_storage_warning_card")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = strings.storageWarningTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = { showStorageDialog = true },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(strings.removeMediaBtn, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    Text(
                        text = strings.storageWarningBody,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LinearProgressIndicator(
                        progress = { animatedStorageProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${strings.storageUsedLabel}: ${formatBytesCompact(storageStats.usedBytes)} / 2.00 GB",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "${retentionDays}d max",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        // Live Joinable LAN Group Calls
        if (activeLanGroupCalls.isNotEmpty()) {
            item(key = "live_group_calls") {
                LiveGroupCallsCard(
                    rooms = activeLanGroupCalls,
                    onJoinRoom = onJoinLanGroupCall
                )
            }
        }

        // Telegram 2026 Floating Segmented Switcher: Messages vs Call History + Group Call action
        item(key = "chat_sub_tabs") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LiquidSegmentedTabs(
                    tabs = listOf(strings.chatsTabConversations, strings.chatsTabCalls),
                    selectedIndex = subTab,
                    onSelect = { subTab = it },
                    testTags = listOf("chats_filter_messages", "chats_filter_calls"),
                    modifier = Modifier.weight(1f)
                )

                LiquidGlassSurface(
                    onClick = { showStartGroupCallDialog = true },
                    accentColor = MaterialTheme.colorScheme.primary,
                    shape = CircleShape,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("chats_start_group_call_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            Icons.Default.Videocam,
                            contentDescription = strings.groupCallBtn,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = strings.groupCallBtn,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (subTab == 0) {
            if (conversations.isEmpty()) {
                item(key = "chats_empty") {
                    LiquidGlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(strings.noChatsTitle, style = MaterialTheme.typography.titleMedium)
                            Text(
                                strings.noChatsSub,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                val groupConversations = conversations.filter { it.isGroup }
                val directConversations = conversations.filter { !it.isGroup }

                if (groupConversations.isNotEmpty()) {
                    item(key = "group_chats_header") {
                        ChatSectionHeader(
                            title = strings.sectionGroupChats,
                            count = groupConversations.size
                        )
                    }
                    items(groupConversations, key = { it.threadId }) { row ->
                        ConversationRowCard(
                            row = row,
                            peers = peers,
                            onOpenThread = onOpenThread,
                            onStartDirectCall = onStartDirectCall,
                            onStartGroupCall = onStartGroupCall,
                            modifier = Modifier.animateItem()
                        )
                    }
                }

                if (directConversations.isNotEmpty()) {
                    item(key = "direct_chats_header") {
                        ChatSectionHeader(
                            title = strings.sectionDirectChats,
                            count = directConversations.size
                        )
                    }
                    items(directConversations, key = { it.threadId }) { row ->
                        ConversationRowCard(
                            row = row,
                            peers = peers,
                            onOpenThread = onOpenThread,
                            onStartDirectCall = onStartDirectCall,
                            onStartGroupCall = onStartGroupCall,
                            modifier = Modifier.animateItem()
                        )
                    }
                }
            }
        } else {
            item(key = "call_logs_header") {
                if (callLogs.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = onClearCallLogs) {
                            Text(strings.clearBtn)
                        }
                    }
                }
            }
            if (callLogs.isEmpty()) {
                item(key = "call_logs_empty") {
                    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = strings.noCallLogsText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(callLogs, key = { it.id }) { log ->
                    CallLogRowCard(log = log, modifier = Modifier.animateItem())
                }
            }
        }
    }

    if (showCreateGroupDialog) {
        CreateChatGroupDialog(
            peers = peers.filter { it.role != DeviceRole.BABY_STATION },
            onCreate = { name, members ->
                onCreateGroup(name, members)
                showCreateGroupDialog = false
            },
            onDismiss = { showCreateGroupDialog = false }
        )
    }

    if (showStartGroupCallDialog) {
        StartGroupCallDialog(
            peers = peers,
            onStartGroupCall = { chosen, isVideo, title ->
                onStartGroupCall(chosen, isVideo, null, title)
            },
            onDismiss = { showStartGroupCallDialog = false }
        )
    }

    if (showStorageDialog) {
        ChatStorageManagerDialog(
            stats = storageStats,
            retentionDays = retentionDays,
            onChangeRetentionDays = onChangeRetentionDays,
            onClearAllMedia = onClearAllMedia,
            onClearAllChats = onClearAllChats,
            onDismiss = { showStorageDialog = false }
        )
    }
}

@Composable
private fun ChatSectionHeader(
    title: String,
    count: Int
) {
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
private fun ConversationRowCard(
    row: ConversationRowItem,
    peers: List<PeerDevice>,
    onOpenThread: (ActiveChatThreadSelection) -> Unit,
    onStartDirectCall: (PeerDevice, Boolean) -> Unit,
    onStartGroupCall: (List<PeerDevice>, Boolean, String?, String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    LiquidGlassCard(
        onClick = {
            onOpenThread(
                ActiveChatThreadSelection(
                    threadId = row.threadId,
                    title = row.title,
                    isGroup = row.isGroup
                )
            )
        },
        shape = MaterialTheme.shapes.large,
        accentColor = if (row.unreadCount > 0) MaterialTheme.colorScheme.primary else null,
        highlighted = row.unreadCount > 0,
        modifier = modifier
            .fillMaxWidth()
            .testTag("chat_thread_card_${row.threadId}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MonogramGlassAvatar(
                name = row.title,
                accentColor = if (row.isGroup) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                secondaryColor = if (row.isGroup) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary,
                size = 48.dp,
                shape = CircleShape,
                iconContent = if (row.isGroup) {
                    {
                        Icon(
                            imageVector = Icons.Default.Groups,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                } else null
            )

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = row.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                        shape = CircleShape
                    ) {
                        Text(
                            text = if (row.isGroup) strings.groupChatBadge else strings.directChatBadge,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                    if (!row.isGroup) {
                        PulseStatusDot(
                            isOnline = row.isOnline,
                            activeColor = StatusOnline,
                            inactiveColor = StatusOffline,
                            size = 7.dp
                        )
                    }
                }
                Text(
                    text = row.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (row.unreadCount > 0) {
                Surface(
                    color = MaterialTheme.colorScheme.primary,
                    shape = CircleShape
                ) {
                    Text(
                        text = row.unreadCount.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            if (row.peer != null && row.peer.isOnline) {
                IconButton(
                    onClick = { onStartDirectCall(row.peer, true) }
                ) {
                    Icon(
                        Icons.Default.Videocam,
                        contentDescription = strings.videoBtn,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            } else if (row.group != null) {
                val groupMemberIds = row.group.memberIdsCsv.split(",").toSet()
                val groupOnlinePeers = peers.filter {
                    it.isOnline && groupMemberIds.contains(it.deviceId)
                }
                IconButton(
                    onClick = {
                        onStartGroupCall(groupOnlinePeers, true, row.group.groupId, row.group.name)
                    }
                ) {
                    Icon(
                        Icons.Default.Videocam,
                        contentDescription = strings.groupCallBtn,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
fun LiveGroupCallsCard(
    rooms: List<ActiveLanCallRoom>,
    onJoinRoom: (ActiveLanCallRoom) -> Unit
) {
    val strings = LocalAppStrings.current
    LiquidGlassCard(
        shape = MaterialTheme.shapes.large,
        accentColor = StatusOnline,
        highlighted = true,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("live_lan_group_calls_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PulseStatusDot(
                    isOnline = true,
                    activeColor = StatusOnline,
                    inactiveColor = StatusOnline,
                    size = 8.dp
                )
                Text(
                    text = strings.liveGroupCallsTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            rooms.forEach { room ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = room.title,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${room.hostName} • ${room.participantCount} ${strings.participantsLabel} • " +
                                if (room.isVideo) strings.callTypeVideo else strings.callTypeVoice,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Button(
                        onClick = { onJoinRoom(room) },
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("join_group_call_${room.callId}")
                    ) {
                        Text(
                            text = strings.joinCallBtn,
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

@Composable
private fun CallLogRowCard(
    log: CallLogEntity,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val dirIcon = when (log.direction) {
        "MISSED" -> Icons.AutoMirrored.Filled.CallMissed
        "INCOMING" -> Icons.AutoMirrored.Filled.CallReceived
        else -> Icons.AutoMirrored.Filled.CallMade
    }
    val dirLabel = when (log.direction) {
        "MISSED" -> strings.missedCallLabel
        "INCOMING" -> strings.incomingCallLabel
        else -> strings.outgoingCallLabel
    }
    val durText = if (log.durationSec > 0L) {
        "%02d:%02d".format(log.durationSec / 60, log.durationSec % 60)
    } else {
        "--"
    }
    val timeText = remember(log.timestamp) {
        SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(log.timestamp))
    }

    LiquidGlassCard(
        shape = MaterialTheme.shapes.medium,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = dirIcon,
                contentDescription = dirLabel,
                tint = if (log.direction == "MISSED") {
                    MaterialTheme.colorScheme.error
                } else {
                    StatusOnline
                }
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(log.title, style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "$dirLabel • ${if (log.isGroup) strings.groupChatBadge else strings.directChatBadge} • $durText",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Icon(
                    imageVector = if (log.isVideo) Icons.Default.Videocam else Icons.Default.Call,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun CreateChatGroupDialog(
    peers: List<PeerDevice>,
    onCreate: (String, List<PeerDevice>) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    var name by remember { mutableStateOf("") }
    val selectedIds = remember { mutableStateListOf<String>() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.createGroupTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(strings.groupNameHint) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_group_name_input")
                )
                if (peers.isEmpty()) {
                    Text(strings.noOnlinePeersHint, style = MaterialTheme.typography.bodySmall)
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(peers, key = { it.deviceId }) { peer ->
                            val checked = selectedIds.contains(peer.deviceId)
                            Surface(
                                onClick = {
                                    if (checked) selectedIds.remove(peer.deviceId)
                                    else selectedIds.add(peer.deviceId)
                                },
                                shape = RoundedCornerShape(10.dp),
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
                                    Text(peer.nickname, style = MaterialTheme.typography.titleSmall)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val chosen = peers.filter { selectedIds.contains(it.deviceId) }
                    onCreate(name, chosen)
                },
                enabled = name.trim().isNotEmpty(),
                modifier = Modifier.testTag("confirm_create_group_button")
            ) {
                Text(strings.saveBtn)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.cancelBtn) }
        }
    )
}

@Composable
fun ChatStorageManagerDialog(
    stats: ChatStorageStats,
    retentionDays: Int,
    onChangeRetentionDays: (Int) -> Unit,
    onClearAllMedia: () -> Unit,
    onClearAllChats: () -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.storageManagerTitle) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = strings.storageWarningBody,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                LinearProgressIndicator(
                    progress = { stats.usageFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(CircleShape)
                )
                Text(
                    text = "${formatBytesCompact(stats.usedBytes)} / 2.00 GB (${stats.mediaCount} files, ${stats.messageCount} msgs)",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )

                Text(strings.autoDeleteLabel, style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(7, 14, 30).forEach { days ->
                        FilterChip(
                            selected = retentionDays == days,
                            onClick = { onChangeRetentionDays(days) },
                            label = { Text("${days}d", maxLines = 1, softWrap = false) }
                        )
                    }
                }

                OutlinedButton(
                    onClick = onClearAllMedia,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_clear_all_media_button")
                ) {
                    Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = strings.clearAllMediaBtn,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onClearAllChats,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_clear_all_history_button")
                ) {
                    Icon(Icons.Default.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = strings.clearChatHistoryBtn,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text(strings.closeBtn)
            }
        }
    )
}

fun formatBytesCompact(bytes: Long): String {
    if (bytes <= 0L) return "0 KB"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
        mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
        else -> String.format(Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
    }
}
