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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.example.ui.i18n.AppStrings
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.screens.ActiveCallScreen
import com.example.ui.screens.BabyMonitorParentScreen
import com.example.ui.screens.BabyStationScreen
import com.example.ui.screens.IntercomScreen
import com.example.ui.screens.SettingsSheet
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
        BABY_MONITOR -> strings.tabBabyMonitor
        STATION_SETUP -> strings.tabStationSetup
    }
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
    val manualIpStatus by viewModel.manualIpStatus.collectAsStateWithLifecycle()
    val isPingingManualIp by viewModel.isPingingManualIp.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val strings = LocalAppStrings.current
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showExitConfirmFromSettings by remember { mutableStateOf(false) }

    // Keep NavController hoisted permanently so tab state & bottom bar never unmount or vanish
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: HearthTab.INTERCOM.route

    val triggerExit = {
        viewModel.exitApp()
        context.findHostActivity()?.finishAndRemoveTask()
        Unit
    }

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
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        HearthTab.entries.forEach { tab ->
                            val selected = currentRoute == tab.route
                            val tabTitle = tab.title(strings)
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
                                        contentDescription = tabTitle
                                    )
                                },
                                label = { Text(tabTitle) },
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
                                signalingPort = activeSignalingPort,
                                webCallUrl = "https://$localIp:$activeHttpsPort/call",
                                webConnected = webConnected,
                                isBroadcasting = isBroadcasting,
                                isScanning = isScanning,
                                peers = peers,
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
                                onConnectBabyFeed = viewModel::connectToBabyStation,
                                onExitApp = triggerExit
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
                                babyWebUrl = "https://$localIp:$activeHttpsPort/baby",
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
                                onMotionSensitivityChange = viewModel::updateMotionSensitivity,
                                onSoundThresholdChange = viewModel::updateSoundThresholdDb,
                                onCryDetectionToggle = viewModel::setCryDetectionEnabled,
                                onLowLightToggle = viewModel::setLowLightBoost,
                                onCribRoiToggle = viewModel::setCribRoiFocus,
                                onAutoLullabyToggle = viewModel::setAutoLullabyOnCry,
                                onLullabyModeChange = viewModel::setLullabyMode,
                                onCooldownChange = viewModel::setCooldownSec,
                                onAlarmOverrideToggle = viewModel::setAlarmSoundOverride
                            )
                        }
                    }
                }
            }

            if (!isExpandedWidth && !isBlackout) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    windowInsets = WindowInsets.navigationBars
                ) {
                    HearthTab.entries.forEach { tab ->
                        val selected = currentRoute == tab.route
                        val tabTitle = tab.title(strings)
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
                                    contentDescription = tabTitle
                                )
                            },
                            label = { Text(tabTitle) },
                            modifier = Modifier.testTag(tab.testTag)
                        )
                    }
                }
            }
        }

        if (showSettingsSheet) {
            SettingsSheet(
                identity = identity,
                onDismiss = { showSettingsSheet = false },
                onUpdateNickname = viewModel::updateNickname,
                onSelectLanguage = viewModel::setLanguage,
                onSelectTheme = viewModel::setThemeMode,
                onSelectBandwidth = viewModel::setDefaultBandwidthMode,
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
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180))
        ) {
            TvReceiverScreen(
                identity = identity,
                localIp = localIp,
                signalingPort = activeSignalingPort,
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
                tvCastUrl = "http://$localIp:$activeHttpPort/tv",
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
                onSelectBandwidth = viewModel::setBandwidthMode,
                onSelectVideoFilter = viewModel::setVideoFilterMode,
                onCaptureSnapshot = viewModel::captureRemoteSnapshot,
                onSendStationCommand = viewModel::sendStationCommand,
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
