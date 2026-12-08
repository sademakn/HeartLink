package com.example.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import com.example.ui.icons.Chat
import androidx.compose.material.icons.filled.Call
import com.example.ui.icons.ChildCare
import com.example.ui.icons.SettingsInputAntenna
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.core.model.CallState
import com.example.data.repository.ChatActionFeedback
import com.example.ui.components.LiquidAmbientBackdrop
import com.example.ui.components.LiquidGlassSurface
import com.example.ui.i18n.AppStrings
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.screens.ActiveCallScreen
import com.example.ui.screens.ActiveChatThreadSelection
import com.example.ui.screens.BabyMonitorParentScreen
import com.example.ui.screens.BabyStationScreen
import com.example.ui.screens.ChatThreadScreen
import com.example.ui.screens.ChatsScreen
import com.example.ui.screens.DraggableMiniPipCard
import com.example.ui.screens.HalfPageCallPane
import com.example.ui.screens.HiddenCallPill
import com.example.ui.screens.IntercomScreen
import com.example.ui.screens.SettingsSheet
import com.example.ui.screens.SystemPipCallView
import com.example.ui.screens.TvReceiverScreen

private enum class HearthTab(
    val route: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    INTERCOM(
        route = "intercom",
        selectedIcon = Icons.Filled.Call,
        unselectedIcon = Icons.Outlined.Call,
        testTag = "nav_tab_intercom"
    ),
    CHATS(
        route = "chats",
        selectedIcon = Icons.AutoMirrored.Filled.Chat,
        unselectedIcon = Icons.AutoMirrored.Outlined.Chat,
        testTag = "nav_tab_chats"
    ),
    BABY_MONITOR(
        route = "baby_monitor",
        selectedIcon = Icons.Filled.ChildCare,
        unselectedIcon = Icons.Outlined.ChildCare,
        testTag = "nav_tab_baby_monitor"
    ),
    STATION_SETUP(
        route = "station_setup",
        selectedIcon = Icons.Filled.SettingsInputAntenna,
        unselectedIcon = Icons.Outlined.SettingsInputAntenna,
        testTag = "nav_tab_station_setup"
    );

    fun title(strings: AppStrings): String = when (this) {
        INTERCOM -> strings.tabIntercom
        CHATS -> strings.tabChats
        BABY_MONITOR -> strings.tabBabyMonitor
        STATION_SETUP -> strings.tabStationSetup
    }
}

private fun tabIndexForRoute(route: String?): Int =
    HearthTab.entries.indexOfFirst { it.route == route }.takeIf { it >= 0 } ?: 0

@Composable
fun HearthLinkRoot(
    viewModel: IntercomViewModel,
    isExpandedWidth: Boolean,
    isInSystemPip: Boolean = false,
    onSuppressAutoPip: () -> Unit = {},
    onEnterSystemPip: () -> Unit = {}
) {
    val identity by viewModel.identity.collectAsStateWithLifecycle()
    val peers by viewModel.peers.collectAsStateWithLifecycle()
    val recentAlerts by viewModel.recentAlerts.collectAsStateWithLifecycle()
    val callState by viewModel.callState.collectAsStateWithLifecycle()
    val callWindowMode by viewModel.callWindowMode.collectAsStateWithLifecycle()
    val isArmed by viewModel.isBabyStationArmed.collectAsStateWithLifecycle()
    val isBlackout by viewModel.isBlackoutMode.collectAsStateWithLifecycle()
    val isTvCasting by viewModel.isTvCasting.collectAsStateWithLifecycle()
    val tvConnected by viewModel.tvConnected.collectAsStateWithLifecycle()
    val webConnected by viewModel.webConnected.collectAsStateWithLifecycle()
    val parentTalking by viewModel.parentTalkingToStation.collectAsStateWithLifecycle()
    val localIp by viewModel.localIp.collectAsStateWithLifecycle()
    val activeSignalingPort by viewModel.activeSignalingPort.collectAsStateWithLifecycle()
    val activeHttpPort by viewModel.activeHttpPort.collectAsStateWithLifecycle()
    val activeHttpsPort by viewModel.activeHttpsPort.collectAsStateWithLifecycle()
    val subscribedStationIds by viewModel.subscribedStationIds.collectAsStateWithLifecycle()
    val subscribedWatchers by viewModel.subscribedWatchers.collectAsStateWithLifecycle()
    val isBroadcasting by viewModel.isBroadcasting.collectAsStateWithLifecycle()
    val isScanning by viewModel.isScanning.collectAsStateWithLifecycle()
    val babyConfig by viewModel.babyConfig.collectAsStateWithLifecycle()
    val audioTelemetry by viewModel.audioTelemetry.collectAsStateWithLifecycle()
    val motionLevel by viewModel.motionLevel.collectAsStateWithLifecycle()
    val motionHeatmap by viewModel.motionHeatmap.collectAsStateWithLifecycle()
    val ambientBrightness by viewModel.ambientBrightness.collectAsStateWithLifecycle()
    val lullabyMode by viewModel.lullabyMode.collectAsStateWithLifecycle()
    val videoFilterMode by viewModel.videoFilterMode.collectAsStateWithLifecycle()
    val localVideoTrack by viewModel.localVideoTrack.collectAsStateWithLifecycle()
    val remoteVideoTrack by viewModel.remoteVideoTrack.collectAsStateWithLifecycle()
    val groupRemoteTracks by viewModel.groupRemoteVideoTracks.collectAsStateWithLifecycle()
    val activeLanGroupCalls by viewModel.activeLanGroupCalls.collectAsStateWithLifecycle()
    val callReactions by viewModel.callReactions.collectAsStateWithLifecycle()
    val inCallChatMessages by viewModel.inCallChatMessages.collectAsStateWithLifecycle()
    val chatGroups by viewModel.chatGroups.collectAsStateWithLifecycle()
    val allChatMessages by viewModel.allChatMessages.collectAsStateWithLifecycle()
    val recentCallLogs by viewModel.recentCallLogs.collectAsStateWithLifecycle()
    val chatStorageStats by viewModel.chatStorageStats.collectAsStateWithLifecycle()
    val transferProgress by viewModel.transferProgress.collectAsStateWithLifecycle()
    val manualIpStatus by viewModel.manualIpStatus.collectAsStateWithLifecycle()
    val isPingingManualIp by viewModel.isPingingManualIp.collectAsStateWithLifecycle()
    val portalToken by viewModel.portalToken.collectAsStateWithLifecycle()
    val localInterfaces by viewModel.localInterfaces.collectAsStateWithLifecycle()
    val hostedFiles by viewModel.hostedFiles.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showExitConfirmFromSettings by remember { mutableStateOf(false) }
    var activeChatThread by remember { mutableStateOf<ActiveChatThreadSelection?>(null) }

    val webCallUrl = remember(localIp, activeHttpsPort, portalToken) {
        viewModel.getWebCallUrl()
    }
    val babyWebUrl = remember(localIp, activeHttpsPort, portalToken) {
        viewModel.getBabyWebUrl()
    }
    val tvCastUrl = remember(localIp, activeHttpPort, portalToken) {
        viewModel.getTvCastUrl()
    }
    val fileHubUrl = remember(localIp, activeHttpPort, portalToken) {
        viewModel.getFileHubUrl()
    }
    val directConnectLink = remember(localIp, activeSignalingPort, identity.uuid, identity.nickname, localInterfaces) {
        viewModel.getDirectConnectLink()
    }

    val unreadChatsCount = remember(allChatMessages, identity.uuid) {
        allChatMessages.count { !it.isRead && it.senderId != identity.uuid }
    }

    val keepScreenAwake = !isBlackout && when (val st = callState) {
        is CallState.OutgoingRinging,
        is CallState.IncomingRinging,
        is CallState.Connecting -> true
        is CallState.Active -> st.isVideo || st.isScreenSharing || st.isRemoteScreenSharing || st.isBabyFeed || st.isGroup || remoteVideoTrack != null
        else -> false
    }
    DisposableEffect(context, keepScreenAwake) {
        val window = context.findHostActivity()?.window
        if (keepScreenAwake) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    LaunchedEffect(strings) {
        viewModel.chatFeedback.collect { feedback ->
            val msg = when (feedback) {
                is ChatActionFeedback.StorageLimitBlocked -> strings.mediaStorageLimitBlocked
                is ChatActionFeedback.MediaRemoved -> strings.mediaRemovedNotice
                is ChatActionFeedback.RetentionCleaned -> strings.chatRetentionCleanedToast
                is ChatActionFeedback.MediaSavedToGallery -> "${strings.savedToGalleryToast}: ${feedback.fileName}"
                is ChatActionFeedback.MediaSavedToFiles -> "${strings.savedToFilesToast}: ${feedback.fileName}"
                is ChatActionFeedback.MediaSaveFailed -> strings.saveMediaFailedToast
                is ChatActionFeedback.OpenMediaFailed -> strings.openMediaFailedToast
            }
            snackbarHostState.showSnackbar(msg)
        }
    }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: HearthTab.INTERCOM.route
    val showFloatingBottomBar = !isExpandedWidth && !isBlackout
    val bottomScrollClearance = 16.dp

    val triggerExit = {
        viewModel.exitApp()
        context.findHostActivity()?.finishAndRemoveTask()
        Unit
    }

    if (isInSystemPip && callState !is CallState.Idle) {
        SystemPipCallView(
            callState = callState,
            remoteVideoTrack = remoteVideoTrack,
            groupRemoteTracks = groupRemoteTracks,
            eglBase = viewModel.eglBase
        )
        return
    }

    LiquidAmbientBackdrop {
        Box(modifier = Modifier.fillMaxSize()) {
            // Main 4-Tab Shell (+ optional animated Half-Page or Hidden Call Pane at top)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
                    )
            ) {
                val activeCall = callState as? CallState.Active
                AnimatedVisibility(
                    visible = activeCall != null && callWindowMode == CallWindowMode.HALF_PAGE,
                    enter = expandVertically(
                        animationSpec = spring(dampingRatio = 0.84f, stiffness = Spring.StiffnessMediumLow)
                    ) + fadeIn(tween(180)),
                    exit = shrinkVertically(animationSpec = tween(180)) + fadeOut(tween(150))
                ) {
                    if (activeCall != null) {
                        HalfPageCallPane(
                            callState = activeCall,
                            localVideoTrack = localVideoTrack,
                            remoteVideoTrack = remoteVideoTrack,
                            groupRemoteTracks = groupRemoteTracks,
                            eglBase = viewModel.eglBase,
                            onToggleMic = viewModel::toggleMicMute,
                            onSwitchMode = viewModel::setCallWindowMode,
                            onEndCall = viewModel::endCall
                        )
                    }
                }

                AnimatedVisibility(
                    visible = activeCall != null && callWindowMode == CallWindowMode.HIDDEN,
                    enter = expandVertically(
                        animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMedium)
                    ) + fadeIn(tween(180)),
                    exit = shrinkVertically(animationSpec = tween(160)) + fadeOut(tween(140))
                ) {
                    if (activeCall != null) {
                        HiddenCallPill(
                            callState = activeCall,
                            onToggleMic = viewModel::toggleMicMute,
                            onSwitchMode = viewModel::setCallWindowMode,
                            onEndCall = viewModel::endCall
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    if (isExpandedWidth && !isBlackout) {
                        LiquidGlassSurface(
                            shape = RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp),
                            elevation = 2.dp,
                            modifier = Modifier
                                .fillMaxHeight()
                                .padding(vertical = 8.dp, horizontal = 8.dp)
                        ) {
                            NavigationRail(
                                containerColor = Color.Transparent
                            ) {
                                HearthTab.entries.forEach { tab ->
                                    val selected = currentRoute == tab.route && activeChatThread == null
                                    val tabTitle = tab.title(strings)
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = {
                                            activeChatThread = null
                                            if (currentRoute != tab.route) {
                                                navController.navigate(tab.route) {
                                                    popUpTo(navController.graph.findStartDestination().id) {
                                                        saveState = true
                                                    }
                                                    launchSingleTop = true
                                                    restoreState = true
                                                }
                                            }
                                        },
                                        icon = {
                                            TabIconWithBadge(
                                                tab = tab,
                                                selected = selected,
                                                unreadCount = if (tab == HearthTab.CHATS) unreadChatsCount else 0,
                                                contentDescription = tabTitle
                                            )
                                        },
                                        label = {
                                            Text(
                                                text = tabTitle,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        modifier = Modifier.testTag(tab.testTag)
                                    )
                                }
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        val contentModifier = if (isBlackout) {
                            Modifier.fillMaxSize()
                        } else {
                            Modifier
                                .fillMaxHeight()
                                .widthIn(max = 760.dp)
                        }

                        NavHost(
                            navController = navController,
                            startDestination = HearthTab.INTERCOM.route,
                            enterTransition = {
                                val fromIdx = tabIndexForRoute(initialState.destination.route)
                                val toIdx = tabIndexForRoute(targetState.destination.route)
                                val direction = if (toIdx >= fromIdx) 1 else -1
                                slideInHorizontally(
                                    animationSpec = spring(
                                        dampingRatio = 0.88f,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                ) { width -> (width * 0.16f * direction).toInt() } +
                                    fadeIn(animationSpec = tween(200))
                            },
                            exitTransition = {
                                val fromIdx = tabIndexForRoute(initialState.destination.route)
                                val toIdx = tabIndexForRoute(targetState.destination.route)
                                val direction = if (toIdx >= fromIdx) -1 else 1
                                slideOutHorizontally(
                                    animationSpec = tween(180)
                                ) { width -> (width * 0.10f * direction).toInt() } +
                                    fadeOut(animationSpec = tween(160))
                            },
                            modifier = contentModifier
                        ) {
                            composable(HearthTab.INTERCOM.route) {
                                IntercomScreen(
                                    identity = identity,
                                    localIp = localIp,
                                    localInterfaces = localInterfaces,
                                    directConnectLink = directConnectLink,
                                    signalingPort = activeSignalingPort,
                                    webCallUrl = webCallUrl,
                                    webConnected = webConnected,
                                    isBroadcasting = isBroadcasting,
                                    isScanning = isScanning,
                                    peers = peers,
                                    activeLanGroupCalls = activeLanGroupCalls,
                                    manualIpStatus = manualIpStatus,
                                    isPingingManualIp = isPingingManualIp,
                                    onRefreshDiscovery = viewModel::refreshLanDiscovery,
                                    onUpdateNickname = viewModel::updateNickname,
                                    onSelectLanguage = viewModel::setLanguage,
                                    onOpenSettings = { showSettingsSheet = true },
                                    onConnectManualIp = viewModel::connectManualIp,
                                    onClearManualIpStatus = viewModel::clearManualIpStatus,
                                    onSaveDevice = viewModel::saveDevice,
                                    onRenameDevice = viewModel::renameSavedDevice,
                                    onDeleteDevice = viewModel::deleteSavedDevice,
                                    onStartCall = viewModel::startIntercomCall,
                                    onStartGroupCall = viewModel::startGroupCall,
                                    onJoinLanGroupCall = viewModel::joinLanGroupCall,
                                    onOpenChat = { peer ->
                                        activeChatThread = ActiveChatThreadSelection(
                                            threadId = peer.deviceId,
                                            title = peer.nickname,
                                            isGroup = false
                                        )
                                    },
                                    onConnectBabyFeed = viewModel::connectToBabyStation,
                                    onExitApp = triggerExit,
                                    fileHubUrl = fileHubUrl,
                                    hostedFiles = hostedFiles,
                                    buildHostedFileUrl = viewModel::getHostedFileUrl,
                                    onAddHostedFiles = viewModel::addHostedFiles,
                                    onAddHostedFolder = viewModel::addHostedFolder,
                                    onRemoveHostedFile = viewModel::removeHostedFile,
                                    onClearHostedFiles = viewModel::clearHostedFiles,
                                    onSuppressAutoPip = onSuppressAutoPip,
                                    bottomContentPadding = bottomScrollClearance
                                )
                            }

                            composable(HearthTab.CHATS.route) {
                                ChatsScreen(
                                    myDeviceId = identity.uuid,
                                    peers = peers,
                                    groups = chatGroups,
                                    allMessages = allChatMessages,
                                    callLogs = recentCallLogs,
                                    activeLanGroupCalls = activeLanGroupCalls,
                                    storageStats = chatStorageStats,
                                    retentionDays = identity.chatRetentionDays,
                                    onOpenThread = { sel -> activeChatThread = sel },
                                    onCreateGroup = { name, members ->
                                        viewModel.createChatGroup(name, members) { created ->
                                            if (created != null) {
                                                activeChatThread = ActiveChatThreadSelection(
                                                    threadId = created.groupId,
                                                    title = created.name,
                                                    isGroup = true
                                                )
                                            }
                                        }
                                    },
                                    onStartDirectCall = viewModel::startIntercomCall,
                                    onStartGroupCall = viewModel::startGroupCall,
                                    onJoinLanGroupCall = viewModel::joinLanGroupCall,
                                    onClearAllMedia = viewModel::clearAllChatMedia,
                                    onClearAllChats = viewModel::clearAllChats,
                                    onChangeRetentionDays = viewModel::setChatRetentionDays,
                                    onClearCallLogs = viewModel::clearCallLogs,
                                    bottomContentPadding = bottomScrollClearance
                                )
                            }

                            composable(HearthTab.BABY_MONITOR.route) {
                                BabyMonitorParentScreen(
                                    peers = peers,
                                    subscribedStationIds = subscribedStationIds,
                                    alerts = recentAlerts,
                                    onConnectToStation = viewModel::connectToBabyStation,
                                    onToggleAlertSubscription = viewModel::toggleStationAlertSubscription,
                                    onClearAlerts = viewModel::clearAlerts,
                                    bottomContentPadding = bottomScrollClearance
                                )
                            }

                            composable(HearthTab.STATION_SETUP.route) {
                                BabyStationScreen(
                                    isArmed = isArmed,
                                    isBlackoutMode = isBlackout,
                                    subscribedWatchersCount = subscribedWatchers.size,
                                    babyWebUrl = babyWebUrl,
                                    webConnected = webConnected,
                                    callState = callState,
                                    config = babyConfig,
                                    audioTelemetry = audioTelemetry,
                                    motionLevel = motionLevel,
                                    motionHeatmap = motionHeatmap,
                                    ambientBrightness = ambientBrightness,
                                    lullabyMode = lullabyMode,
                                    motionAnalyzer = viewModel.coordinator.motionAnalyzer,
                                    onArmStation = viewModel::armBabyStation,
                                    onDisarmStation = viewModel::disarmBabyStation,
                                    onSetBlackout = viewModel::setBlackoutMode,
                                    onUseFrontCameraChange = viewModel::setBabyUseFrontCamera,
                                    onMotionSensitivityChange = viewModel::updateMotionSensitivity,
                                    onSoundThresholdChange = viewModel::updateSoundThresholdDb,
                                    onCryDetectionToggle = viewModel::setCryDetectionEnabled,
                                    onLowLightToggle = viewModel::setLowLightBoost,
                                    onCribRoiToggle = viewModel::setCribRoiFocus,
                                    onAutoLullabyToggle = viewModel::setAutoLullabyOnCry,
                                    onLullabyModeChange = viewModel::setLullabyMode,
                                    onCooldownChange = viewModel::setCooldownSec,
                                    onAlarmOverrideToggle = viewModel::setAlarmSoundOverride,
                                    bottomContentPadding = bottomScrollClearance
                                )
                            }
                        }
                    }
                }

                // Floating Apple Liquid Glass Navigation Pill docked cleanly below page content (zero overlap)
                AnimatedVisibility(
                    visible = showFloatingBottomBar,
                    enter = expandVertically(
                        expandFrom = Alignment.Bottom,
                        animationSpec = spring(dampingRatio = 0.84f, stiffness = Spring.StiffnessMediumLow)
                    ) + fadeIn(tween(180)),
                    exit = shrinkVertically(
                        shrinkTowards = Alignment.Bottom,
                        animationSpec = tween(160)
                    ) + fadeOut(tween(140))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.navigationBars)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        FloatingLiquidBottomBar(
                            currentRoute = currentRoute,
                            hasOpenThread = activeChatThread != null,
                            unreadChatsCount = unreadChatsCount,
                            strings = strings,
                            onSelectTab = { tab ->
                                activeChatThread = null
                                if (currentRoute != tab.route) {
                                    navController.navigate(tab.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            }
                        )
                    }
                }
            }

            // Telegram 2026 Slide-Over Direct or Group Chat Thread Overlay
            AnimatedContent(
                targetState = activeChatThread,
                transitionSpec = {
                    if (targetState != null && initialState == null) {
                        (slideInHorizontally(
                            animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)
                        ) { it / 2 } + fadeIn(tween(220))) togetherWith fadeOut(tween(120))
                    } else if (targetState == null && initialState != null) {
                        fadeIn(tween(140)) togetherWith
                            (slideOutHorizontally(animationSpec = tween(220)) { it / 2 } + fadeOut(tween(180)))
                    } else {
                        fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                    }
                },
                label = "chat_thread_overlay"
            ) { thread ->
                if (thread != null) {
                    val threadMessages = remember(allChatMessages, thread.threadId) {
                        allChatMessages.filter { it.threadId == thread.threadId }.sortedBy { it.timestamp }
                    }
                    val group = remember(chatGroups, thread.threadId) {
                        if (thread.isGroup) chatGroups.firstOrNull { it.groupId == thread.threadId } else null
                    }
                    ChatThreadScreen(
                        thread = thread,
                        myDeviceId = identity.uuid,
                        messages = threadMessages,
                        group = group,
                        peers = peers,
                        transferProgress = transferProgress,
                        onBack = { activeChatThread = null },
                        onMarkRead = { viewModel.markThreadRead(thread.threadId) },
                        onSendText = { text, targets, replyId, replyPrev ->
                            viewModel.sendChatText(
                                threadId = thread.threadId,
                                isGroup = thread.isGroup,
                                text = text,
                                targetPeers = targets,
                                replyToId = replyId,
                                replyPreview = replyPrev
                            )
                        },
                        onSendMediaUri = { uri, caption, targets ->
                            viewModel.sendChatMediaUri(
                                threadId = thread.threadId,
                                isGroup = thread.isGroup,
                                uri = uri,
                                caption = caption,
                                targetPeers = targets
                            )
                        },
                        onSendVoiceNote = { audioFile, targets ->
                            viewModel.sendVoiceNote(
                                threadId = thread.threadId,
                                isGroup = thread.isGroup,
                                audioFile = audioFile,
                                targetPeers = targets
                            )
                        },
                        onToggleReaction = { msgId, emoji, targets ->
                            viewModel.toggleMessageReaction(msgId, emoji, targets)
                        },
                        onRemoveMessageMedia = { msgId, targets ->
                            viewModel.removeMessageMedia(msgId, targets)
                        },
                        onSaveToGallery = viewModel::saveMessageMediaToGallery,
                        onSaveToUri = viewModel::saveMessageMediaToUri,
                        onDownloadRemote = viewModel::downloadRemoteMediaToDownloads,
                        onDownloadRemoteToUri = viewModel::downloadRemoteMediaToUri,
                        onCancelDownload = viewModel::cancelMediaDownload,
                        onOpenMedia = viewModel::openMessageMedia,
                        onClearThreadMedia = { viewModel.clearThreadMedia(thread.threadId) },
                        onDeleteGroup = { viewModel.deleteChatGroup(thread.threadId) },
                        onStartVideoCall = { targets ->
                            if (thread.isGroup) {
                                viewModel.startGroupCall(targets, true, thread.threadId, thread.title)
                            } else {
                                targets.firstOrNull()?.let { viewModel.startIntercomCall(it, true) }
                            }
                        },
                        onStartVoiceCall = { targets ->
                            if (thread.isGroup) {
                                viewModel.startGroupCall(targets, false, thread.threadId, thread.title)
                            } else {
                                targets.firstOrNull()?.let { viewModel.startIntercomCall(it, false) }
                            }
                        },
                        onSuppressAutoPip = onSuppressAutoPip,
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {}
                            )
                    )
                }
            }

            if (showSettingsSheet) {
                SettingsSheet(
                    identity = identity,
                    storageStats = chatStorageStats,
                    onDismiss = { showSettingsSheet = false },
                    onUpdateNickname = viewModel::updateNickname,
                    onSelectLanguage = viewModel::setLanguage,
                    onSelectTheme = viewModel::setThemeMode,
                    onSelectBandwidth = viewModel::setDefaultBandwidthMode,
                    onSelectChatRetentionDays = viewModel::setChatRetentionDays,
                    onClearAllChatMedia = viewModel::clearAllChatMedia,
                    onClearAllChats = viewModel::clearAllChats,
                    onSetNetworkPasscode = viewModel::setNetworkPasscode,
                    onRotatePortalToken = viewModel::rotatePortalToken,
                    onToggleTvMode = viewModel::setTvModeEnabled,
                    onRequestExit = { showExitConfirmFromSettings = true }
                )
            }

            if (showExitConfirmFromSettings) {
                AlertDialog(
                    onDismissRequest = { showExitConfirmFromSettings = false },
                    title = { Text(strings.exitConfirmTitle) },
                    text = { Text(strings.exitConfirmBody, style = MaterialTheme.typography.bodyMedium) },
                    confirmButton = {
                        Button(
                            onClick = {
                                showExitConfirmFromSettings = false
                                triggerExit()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                        ) {
                            Text(strings.exitConfirmBtn)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showExitConfirmFromSettings = false }) {
                            Text(strings.cancelBtn)
                        }
                    }
                )
            }

            // Dedicated Android TV Receiver Mode overlay
            AnimatedVisibility(
                visible = identity.tvModeEnabled && callState is CallState.Idle,
                enter = fadeIn(tween(200)) + scaleIn(initialScale = 0.96f),
                exit = fadeOut(tween(180)) + scaleOut(targetScale = 0.96f)
            ) {
                TvReceiverScreen(
                    identity = identity,
                    localIp = localIp,
                    signalingPort = activeSignalingPort,
                    isBroadcasting = isBroadcasting,
                    onExitTvMode = { viewModel.setTvModeEnabled(false) }
                )
            }

            // In-App Draggable Floating Mini PiP with Spring Scale Transition
            val miniPipCall = callState as? CallState.Active
            AnimatedVisibility(
                visible = miniPipCall != null && callWindowMode == CallWindowMode.MINI_PIP,
                enter = scaleIn(
                    initialScale = 0.78f,
                    animationSpec = spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium)
                ) + fadeIn(tween(180)),
                exit = scaleOut(targetScale = 0.78f, animationSpec = tween(150)) + fadeOut(tween(150))
            ) {
                if (miniPipCall != null) {
                    DraggableMiniPipCard(
                        callState = miniPipCall,
                        remoteVideoTrack = remoteVideoTrack,
                        groupRemoteTracks = groupRemoteTracks,
                        eglBase = viewModel.eglBase,
                        onSwitchMode = viewModel::setCallWindowMode,
                        onEndCall = viewModel::endCall
                    )
                }
            }

            // Fullscreen Active/Incoming/Outgoing Call overlay
            val showFullscreenCall = callState !is CallState.Idle &&
                (callState !is CallState.Active || callWindowMode == CallWindowMode.FULLSCREEN)
            AnimatedVisibility(
                visible = showFullscreenCall,
                enter = fadeIn(tween(220)) + scaleIn(
                    initialScale = 0.94f,
                    animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)
                ),
                exit = fadeOut(tween(180)) + scaleOut(targetScale = 0.94f, animationSpec = tween(160))
            ) {
                ActiveCallScreen(
                    callState = callState,
                    localName = identity.nickname,
                    localVideoTrack = localVideoTrack,
                    remoteVideoTrack = remoteVideoTrack,
                    groupRemoteTracks = groupRemoteTracks,
                    availablePeers = peers,
                    callReactions = callReactions,
                    inCallChatMessages = inCallChatMessages,
                    eglBase = viewModel.eglBase,
                    isTvCasting = isTvCasting,
                    tvConnected = tvConnected,
                    tvCastUrl = tvCastUrl,
                    parentTalkingToStation = parentTalking,
                    videoFilterMode = videoFilterMode,
                    onAccept = viewModel::acceptIncomingCall,
                    onReject = viewModel::rejectIncomingCall,
                    onEndCall = viewModel::endCall,
                    onToggleMic = viewModel::toggleMicMute,
                    onSetPttHolding = viewModel::setPushToTalkHolding,
                    onToggleTalkLock = viewModel::toggleTalkLock,
                    onToggleCamera = viewModel::toggleCamera,
                    onSwitchCamera = viewModel::switchCamera,
                    onToggleSpeaker = viewModel::toggleSpeakerphone,
                    onStartScreenShare = viewModel::startScreenShare,
                    onStopScreenShare = viewModel::stopScreenShare,
                    onToggleRaiseHand = viewModel::toggleRaiseHand,
                    onSendReaction = viewModel::sendCallReaction,
                    onSendInCallChat = viewModel::sendInCallChat,
                    onInvitePeerToCall = viewModel::invitePeerToActiveCall,
                    onSelectBandwidth = viewModel::setBandwidthMode,
                    onSelectVideoFilter = viewModel::setVideoFilterMode,
                    onCaptureSnapshot = viewModel::captureRemoteSnapshot,
                    onSendStationCommand = viewModel::sendStationCommand,
                    onStartTvCast = viewModel::startTvCast,
                    onStopTvCast = viewModel::stopTvCast,
                    onMinimizeToPip = { viewModel.setCallWindowMode(CallWindowMode.MINI_PIP) },
                    onSwitchToHalfPage = { viewModel.setCallWindowMode(CallWindowMode.HALF_PAGE) },
                    onHideCallWindow = { viewModel.setCallWindowMode(CallWindowMode.HIDDEN) },
                    onEnterSystemPip = onEnterSystemPip,
                    onSuppressAutoPip = onSuppressAutoPip
                )
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(bottom = if (showFloatingBottomBar) 104.dp else 20.dp)
            )
        }
    }
}

@Composable
private fun FloatingLiquidBottomBar(
    currentRoute: String,
    hasOpenThread: Boolean,
    unreadChatsCount: Int,
    strings: AppStrings,
    onSelectTab: (HearthTab) -> Unit
) {
    LiquidGlassSurface(
        shape = RoundedCornerShape(30.dp),
        elevation = 8.dp,
        modifier = Modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HearthTab.entries.forEach { tab ->
                val selected = currentRoute == tab.route && !hasOpenThread
                val tabTitle = tab.title(strings)
                val pillColor by animateColorAsState(
                    targetValue = if (selected) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f)
                    } else {
                        Color.Transparent
                    },
                    animationSpec = tween(200),
                    label = "tab_pill_color_${tab.name}"
                )
                val contentTint by animateColorAsState(
                    targetValue = if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    animationSpec = tween(200),
                    label = "tab_tint_${tab.name}"
                )
                val iconScale by animateFloatAsState(
                    targetValue = if (selected) 1.12f else 1.0f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMedium
                    ),
                    label = "tab_icon_scale_${tab.name}"
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(pillColor)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = androidx.compose.material3.ripple(),
                            role = Role.Tab,
                            onClick = { onSelectTab(tab) }
                        )
                        .testTag(tab.testTag)
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Box(
                            modifier = Modifier.graphicsLayer {
                                scaleX = iconScale
                                scaleY = iconScale
                            }
                        ) {
                            TabIconWithBadge(
                                tab = tab,
                                selected = selected,
                                unreadCount = if (tab == HearthTab.CHATS) unreadChatsCount else 0,
                                contentDescription = tabTitle,
                                tint = contentTint
                            )
                        }
                        Text(
                            text = tabTitle,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = contentTint,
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
private fun TabIconWithBadge(
    tab: HearthTab,
    selected: Boolean,
    unreadCount: Int,
    contentDescription: String,
    tint: Color = Color.Unspecified
) {
    val iconVector = if (selected) tab.selectedIcon else tab.unselectedIcon
    val effectiveTint = if (tint == Color.Unspecified) {
        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        tint
    }
    if (unreadCount > 0) {
        BadgedBox(
            badge = {
                Badge {
                    Text(if (unreadCount > 99) "99+" else unreadCount.toString())
                }
            }
        ) {
            Icon(imageVector = iconVector, contentDescription = contentDescription, tint = effectiveTint)
        }
    } else {
        Icon(imageVector = iconVector, contentDescription = contentDescription, tint = effectiveTint)
    }
}

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}
