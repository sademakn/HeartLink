package com.example.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.SettingsInputAntenna
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.ChildCare
import androidx.compose.material.icons.outlined.SettingsInputAntenna
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.core.model.CallState
import com.example.ui.screens.ActiveCallScreen
import com.example.ui.screens.BabyMonitorParentScreen
import com.example.ui.screens.BabyStationScreen
import com.example.ui.screens.IntercomScreen
import com.example.ui.screens.TvReceiverScreen

private enum class HearthTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    INTERCOM(
        route = "intercom",
        label = "Intercom",
        selectedIcon = Icons.Filled.Call,
        unselectedIcon = Icons.Outlined.Call,
        testTag = "nav_tab_intercom"
    ),
    BABY_MONITOR(
        route = "baby_monitor",
        label = "Baby Monitor",
        selectedIcon = Icons.Filled.ChildCare,
        unselectedIcon = Icons.Outlined.ChildCare,
        testTag = "nav_tab_baby_monitor"
    ),
    STATION_SETUP(
        route = "station_setup",
        label = "Station Setup",
        selectedIcon = Icons.Filled.SettingsInputAntenna,
        unselectedIcon = Icons.Outlined.SettingsInputAntenna,
        testTag = "nav_tab_station_setup"
    )
}

@Composable
fun HearthLinkRoot(
    viewModel: IntercomViewModel,
    isExpandedWidth: Boolean
) {
    val identity by viewModel.identity.collectAsStateWithLifecycle()
    val peers by viewModel.peers.collectAsStateWithLifecycle()
    val recentAlerts by viewModel.recentAlerts.collectAsStateWithLifecycle()
    val callState by viewModel.callState.collectAsStateWithLifecycle()
    val isArmed by viewModel.isBabyStationArmed.collectAsStateWithLifecycle()
    val isBlackout by viewModel.isBlackoutMode.collectAsStateWithLifecycle()
    val isTvCasting by viewModel.isTvCasting.collectAsStateWithLifecycle()
    val tvConnected by viewModel.tvConnected.collectAsStateWithLifecycle()
    val parentTalking by viewModel.parentTalkingToStation.collectAsStateWithLifecycle()
    val localIp by viewModel.localIp.collectAsStateWithLifecycle()
    val subscribedStationIds by viewModel.subscribedStationIds.collectAsStateWithLifecycle()
    val subscribedWatchers by viewModel.subscribedWatchers.collectAsStateWithLifecycle()
    val isBroadcasting by viewModel.isBroadcasting.collectAsStateWithLifecycle()
    val isScanning by viewModel.isScanning.collectAsStateWithLifecycle()
    val babyConfig by viewModel.babyConfig.collectAsStateWithLifecycle()
    val audioTelemetry by viewModel.audioTelemetry.collectAsStateWithLifecycle()
    val motionLevel by viewModel.motionLevel.collectAsStateWithLifecycle()
    val localVideoTrack by viewModel.localVideoTrack.collectAsStateWithLifecycle()
    val remoteVideoTrack by viewModel.remoteVideoTrack.collectAsStateWithLifecycle()
    val manualIpStatus by viewModel.manualIpStatus.collectAsStateWithLifecycle()
    val isPingingManualIp by viewModel.isPingingManualIp.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // Keep NavController hoisted permanently so tab state & bottom bar never unmount or vanish
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: HearthTab.INTERCOM.route

    Box(modifier = Modifier.fillMaxSize()) {
        // Main 3-Tab Shell (always pinned with weight(1f) + NavigationBar below)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
                )
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (isExpandedWidth && !isBlackout) {
                    NavigationRail {
                        HearthTab.entries.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    if (!selected) {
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
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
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
                        enterTransition = { fadeIn(animationSpec = tween(140)) },
                        exitTransition = { fadeOut(animationSpec = tween(140)) },
                        modifier = contentModifier
                    ) {
                        composable(HearthTab.INTERCOM.route) {
                            IntercomScreen(
                                identity = identity,
                                localIp = localIp,
                                isBroadcasting = isBroadcasting,
                                isScanning = isScanning,
                                peers = peers,
                                manualIpStatus = manualIpStatus,
                                isPingingManualIp = isPingingManualIp,
                                onRefreshDiscovery = viewModel::refreshLanDiscovery,
                                onUpdateNickname = viewModel::updateNickname,
                                onEnableTvMode = { viewModel.setTvModeEnabled(true) },
                                onConnectManualIp = viewModel::connectManualIp,
                                onClearManualIpStatus = viewModel::clearManualIpStatus,
                                onSaveDevice = viewModel::saveDevice,
                                onRenameDevice = viewModel::renameSavedDevice,
                                onDeleteDevice = viewModel::deleteSavedDevice,
                                onStartCall = viewModel::startIntercomCall,
                                onConnectBabyFeed = viewModel::connectToBabyStation,
                                onExitApp = {
                                    viewModel.exitApp()
                                    context.findHostActivity()?.finishAndRemoveTask()
                                }
                            )
                        }

                        composable(HearthTab.BABY_MONITOR.route) {
                            BabyMonitorParentScreen(
                                peers = peers,
                                subscribedStationIds = subscribedStationIds,
                                alerts = recentAlerts,
                                onConnectToStation = viewModel::connectToBabyStation,
                                onToggleAlertSubscription = viewModel::toggleStationAlertSubscription,
                                onClearAlerts = viewModel::clearAlerts
                            )
                        }

                        composable(HearthTab.STATION_SETUP.route) {
                            BabyStationScreen(
                                isArmed = isArmed,
                                isBlackoutMode = isBlackout,
                                subscribedWatchersCount = subscribedWatchers.size,
                                callState = callState,
                                config = babyConfig,
                                audioTelemetry = audioTelemetry,
                                motionLevel = motionLevel,
                                motionAnalyzer = viewModel.coordinator.motionAnalyzer,
                                onArmStation = viewModel::armBabyStation,
                                onDisarmStation = viewModel::disarmBabyStation,
                                onSetBlackout = viewModel::setBlackoutMode,
                                onMotionSensitivityChange = viewModel::updateMotionSensitivity,
                                onSoundThresholdChange = viewModel::updateSoundThresholdDb,
                                onCryDetectionToggle = viewModel::setCryDetectionEnabled,
                                onLowLightToggle = viewModel::setLowLightBoost,
                                onCooldownChange = viewModel::setCooldownSec,
                                onAlarmOverrideToggle = viewModel::setAlarmSoundOverride
                            )
                        }
                    }
                }
            }

            if (!isExpandedWidth && !isBlackout) {
                NavigationBar(
                    windowInsets = WindowInsets.navigationBars
                ) {
                    HearthTab.entries.forEach { tab ->
                        val selected = currentRoute == tab.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                if (!selected) {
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
                                Icon(
                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                    contentDescription = tab.label
                                )
                            },
                            label = { Text(tab.label) },
                            modifier = Modifier.testTag(tab.testTag)
                        )
                    }
                }
            }
        }

        // Dedicated Android TV Receiver Mode overlay
        AnimatedVisibility(
            visible = identity.tvModeEnabled && callState is CallState.Idle,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180))
        ) {
            TvReceiverScreen(
                identity = identity,
                localIp = localIp,
                isBroadcasting = isBroadcasting,
                onExitTvMode = { viewModel.setTvModeEnabled(false) }
            )
        }

        // Fullscreen Active/Incoming/Outgoing Call overlay
        AnimatedVisibility(
            visible = callState !is CallState.Idle,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180))
        ) {
            ActiveCallScreen(
                callState = callState,
                localVideoTrack = localVideoTrack,
                remoteVideoTrack = remoteVideoTrack,
                eglBase = viewModel.eglBase,
                isTvCasting = isTvCasting,
                tvConnected = tvConnected,
                tvCastUrl = viewModel.getTvCastUrl(),
                parentTalkingToStation = parentTalking,
                onAccept = viewModel::acceptIncomingCall,
                onReject = viewModel::rejectIncomingCall,
                onEndCall = viewModel::endCall,
                onToggleMic = viewModel::toggleMicMute,
                onSetPttHolding = viewModel::setPushToTalkHolding,
                onToggleTalkLock = viewModel::toggleTalkLock,
                onToggleCamera = viewModel::toggleCamera,
                onSwitchCamera = viewModel::switchCamera,
                onToggleSpeaker = viewModel::toggleSpeakerphone,
                onSelectBandwidth = viewModel::setBandwidthMode,
                onStartTvCast = viewModel::startTvCast,
                onStopTvCast = viewModel::stopTvCast
            )
        }
    }
}

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}
