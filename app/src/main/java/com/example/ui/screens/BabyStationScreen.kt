package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import com.example.ui.icons.BatteryChargingFull
import com.example.ui.icons.Brightness2
import com.example.ui.icons.Cameraswitch
import com.example.ui.icons.CenterFocusStrong
import androidx.compose.material.icons.filled.Check
import com.example.ui.icons.ChildCare
import com.example.ui.icons.ContentCopy
import com.example.ui.icons.DarkMode
import com.example.ui.icons.GraphicEq
import com.example.ui.icons.Language
import com.example.ui.icons.MusicNote
import com.example.ui.icons.QrCode2
import com.example.ui.icons.Shield
import com.example.ui.icons.Videocam
import com.example.ui.icons.VisibilityOff
import com.example.ui.icons.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.babymonitor.AudioTelemetry
import com.example.babymonitor.MotionDetectorAnalyzer
import com.example.core.model.CallState
import com.example.core.model.LullabyMode
import com.example.data.local.BabyMonitorConfig
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.MonogramGlassAvatar
import com.example.ui.components.PermissionHelper
import com.example.ui.components.PermissionStatusBanner
import com.example.ui.components.PulseStatusDot
import com.example.ui.components.WebLinkShareDialog
import com.example.ui.components.copyToClipboard
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.StatusCryAlert
import com.example.ui.theme.StatusOnline
import kotlinx.coroutines.delay
import java.util.concurrent.Executors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BabyStationScreen(
    isArmed: Boolean,
    isBlackoutMode: Boolean,
    subscribedWatchersCount: Int,
    babyWebUrl: String,
    webConnected: Boolean,
    callState: CallState,
    config: BabyMonitorConfig,
    audioTelemetry: AudioTelemetry,
    motionLevel: Float,
    motionHeatmap: List<Float>,
    ambientBrightness: Float,
    lullabyMode: LullabyMode,
    motionAnalyzer: MotionDetectorAnalyzer,
    onArmStation: () -> Unit,
    onDisarmStation: () -> Unit,
    onSetBlackout: (Boolean) -> Unit,
    onUseFrontCameraChange: (Boolean) -> Unit,
    onMotionSensitivityChange: (Float) -> Unit,
    onSoundThresholdChange: (Float) -> Unit,
    onCryDetectionToggle: (Boolean) -> Unit,
    onLowLightToggle: (Boolean) -> Unit,
    onCribRoiToggle: (Boolean) -> Unit,
    onAutoLullabyToggle: (Boolean) -> Unit,
    onLullabyModeChange: (LullabyMode) -> Unit,
    onCooldownChange: (Int) -> Unit,
    onAlarmOverrideToggle: (Boolean) -> Unit,
    bottomContentPadding: Dp = 16.dp,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val strings = LocalAppStrings.current
    val hasMediaPermissions = PermissionHelper.hasCoreMediaPermissions(context)
    var isTestingCamera by remember { mutableStateOf(false) }
    LaunchedEffect(hasMediaPermissions, isArmed) {
        if (!hasMediaPermissions || isArmed) {
            isTestingCamera = false
        }
    }
    val shouldBindCameraX = (isArmed || isTestingCamera) && callState is CallState.Idle && hasMediaPermissions

    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var showBabyWebDialog by remember { mutableStateOf(false) }
    var copiedBabyUrl by remember { mutableStateOf(false) }
    val previewView = remember { PreviewView(context) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }

    LaunchedEffect(copiedBabyUrl) {
        if (copiedBabyUrl) {
            delay(1800)
            copiedBabyUrl = false
        }
    }

    DisposableEffect(Unit) {
        onDispose { analysisExecutor.shutdown() }
    }

    // Bind CameraX Preview + Motion Analysis while armed or testing cameras (when not in active WebRTC stream)
    DisposableEffect(shouldBindCameraX, config.useFrontCamera) {
        if (!shouldBindCameraX) {
            boundCamera = null
            onDispose { }
        } else {
            val providerFuture = ProcessCameraProvider.getInstance(context)
            val mainExecutor = ContextCompat.getMainExecutor(context)
            var cameraProvider: ProcessCameraProvider? = null

            providerFuture.addListener({
                runCatching {
                    val provider = providerFuture.get()
                    cameraProvider = provider
                    provider.unbindAll()

                    val preview = Preview.Builder().build().apply {
                        setSurfaceProvider(previewView.surfaceProvider)
                    }
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .apply {
                            setAnalyzer(analysisExecutor, motionAnalyzer)
                        }

                    val preferred = if (config.useFrontCamera) {
                        CameraSelector.DEFAULT_FRONT_CAMERA
                    } else {
                        CameraSelector.DEFAULT_BACK_CAMERA
                    }
                    val fallback = if (config.useFrontCamera) {
                        CameraSelector.DEFAULT_BACK_CAMERA
                    } else {
                        CameraSelector.DEFAULT_FRONT_CAMERA
                    }
                    val selector = when {
                        runCatching { provider.hasCamera(preferred) }.getOrDefault(false) -> preferred
                        runCatching { provider.hasCamera(fallback) }.getOrDefault(false) -> fallback
                        else -> CameraSelector.DEFAULT_BACK_CAMERA
                    }
                    val cam = provider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
                    boundCamera = cam
                }
            }, mainExecutor)

            onDispose {
                boundCamera = null
                runCatching { cameraProvider?.unbindAll() }
            }
        }
    }

    // Low-Light Exposure Compensation Boost (no harsh flash)
    LaunchedEffect(boundCamera, config.lowLightBoost) {
        val cam = boundCamera ?: return@LaunchedEffect
        val range = cam.cameraInfo.exposureState.exposureCompensationRange
        val targetIndex = if (config.lowLightBoost && range.upper > 0) {
            (range.upper * 0.65f).toInt().coerceIn(range.lower, range.upper)
        } else {
            0.coerceIn(range.lower, range.upper)
        }
        runCatching { cam.cameraControl.setExposureCompensationIndex(targetIndex) }
    }

    Box(
        modifier = modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = bottomContentPadding),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "perm") {
                PermissionStatusBanner()
            }

            item(key = "station_arm_card") {
                LiquidGlassCard(
                    accentColor = MaterialTheme.colorScheme.secondary,
                    highlighted = isArmed,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            MonogramGlassAvatar(
                                name = "BS",
                                accentColor = if (isArmed) {
                                    MaterialTheme.colorScheme.secondary
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                secondaryColor = MaterialTheme.colorScheme.tertiary,
                                size = 46.dp,
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ChildCare,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = if (isArmed) strings.stationArmedTitle else strings.stationSetupTitle,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    PulseStatusDot(
                                        isOnline = isArmed,
                                        activeColor = StatusOnline,
                                        inactiveColor = MaterialTheme.colorScheme.outlineVariant
                                    )
                                }
                                Text(
                                    text = if (isArmed) {
                                        "($subscribedWatchersCount) • ${strings.watchAlertsOn}"
                                    } else {
                                        strings.stationSetupSub
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (shouldBindCameraX) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(205.dp)
                                    .clip(RoundedCornerShape(14.dp))
                            ) {
                                AndroidView(
                                    factory = { previewView },
                                    modifier = Modifier.fillMaxSize()
                                )

                                // 4x4 Vision Motion Radar + Optional Crib-Center ROI Overlay
                                val radarColor = MaterialTheme.colorScheme.primary
                                val roiColor = MaterialTheme.colorScheme.secondary
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val cellW = size.width / 4f
                                    val cellH = size.height / 4f
                                    for (r in 0 until 4) {
                                        for (c in 0 until 4) {
                                            val v = motionHeatmap.getOrElse(r * 4 + c) { 0f }
                                            if (v > 0.08f) {
                                                drawRect(
                                                    color = radarColor.copy(alpha = (v * 0.45f).coerceIn(0.05f, 0.48f)),
                                                    topLeft = Offset(c * cellW + 2f, r * cellH + 2f),
                                                    size = Size(cellW - 4f, cellH - 4f)
                                                )
                                            }
                                            drawRect(
                                                color = Color.White.copy(alpha = 0.09f),
                                                topLeft = Offset(c * cellW, r * cellH),
                                                size = Size(cellW, cellH),
                                                style = Stroke(width = 1f)
                                            )
                                        }
                                    }
                                    if (config.cribRoiFocus) {
                                        drawRoundRect(
                                            color = roiColor.copy(alpha = 0.85f),
                                            topLeft = Offset(cellW, cellH),
                                            size = Size(cellW * 2f, cellH * 2f),
                                            cornerRadius = CornerRadius(12f, 12f),
                                            style = Stroke(width = 3f)
                                        )
                                    }
                                }

                                // Top overlays: Ambient Room Light badge + Radar badge
                                val lightText = when {
                                    ambientBrightness < 0.24f -> strings.ambientDark
                                    ambientBrightness < 0.48f -> strings.ambientDim
                                    else -> strings.ambientLit
                                }
                                Surface(
                                    color = Color.Black.copy(alpha = 0.62f),
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(10.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (ambientBrightness < 0.28f) Icons.Default.Brightness2 else Icons.Default.WbSunny,
                                            contentDescription = null,
                                            tint = if (ambientBrightness < 0.28f) MaterialTheme.colorScheme.primary else Color(0xFFFFD56B),
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "${strings.roomLightLabel}: $lightText",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White
                                        )
                                    }
                                }

                                Surface(
                                    color = Color.Black.copy(alpha = 0.56f),
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(10.dp)
                                ) {
                                    Text(
                                        text = strings.visionRadarTitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.88f),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }

                                Surface(
                                    color = Color.Black.copy(alpha = 0.62f),
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(10.dp)
                                ) {
                                    Text(
                                        text = if (config.useFrontCamera) strings.babyFrontCameraLabel else strings.babyBackCameraLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }

                                FilledTonalIconButton(
                                    onClick = { onUseFrontCameraChange(!config.useFrontCamera) },
                                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                                        containerColor = Color.Black.copy(alpha = 0.62f),
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(8.dp)
                                        .testTag("baby_preview_flip_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Cameraswitch,
                                        contentDescription = strings.switchCameraBtn
                                    )
                                }
                            }
                        }

                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = !config.useFrontCamera,
                                onClick = { onUseFrontCameraChange(false) },
                                label = { Text(strings.babyBackCameraLabel, maxLines = 1, softWrap = false) },
                                modifier = Modifier.testTag("baby_cam_back_chip")
                            )
                            FilterChip(
                                selected = config.useFrontCamera,
                                onClick = { onUseFrontCameraChange(true) },
                                label = { Text(strings.babyFrontCameraLabel, maxLines = 1, softWrap = false) },
                                modifier = Modifier.testTag("baby_cam_front_chip")
                            )
                            if (!isArmed && callState is CallState.Idle) {
                                OutlinedButton(
                                    onClick = { isTestingCamera = !isTestingCamera },
                                    enabled = hasMediaPermissions,
                                    modifier = Modifier.testTag("baby_test_camera_button")
                                ) {
                                    Icon(Icons.Default.Videocam, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = if (isTestingCamera) strings.stopCameraTestBtn else strings.testCameraBtn,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { if (isArmed) onDisarmStation() else onArmStation() },
                                enabled = hasMediaPermissions,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isArmed) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    }
                                ),
                                modifier = Modifier.testTag("arm_station_button")
                            ) {
                                Icon(Icons.Default.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (isArmed) strings.disarmStationBtn else strings.armStationBtn,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            if (isArmed) {
                                OutlinedButton(
                                    onClick = { onSetBlackout(true) },
                                    modifier = Modifier.testTag("blackout_mode_button")
                                ) {
                                    Icon(Icons.Default.DarkMode, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = strings.blackoutBtn,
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

            // Shareable Web Monitor Link Card (shown when armed so non-Android devices can watch/soothe)
            if (isArmed) {
                item(key = "baby_web_link") {
                    LiquidGlassCard(
                        accentColor = MaterialTheme.colorScheme.primary,
                        highlighted = webConnected,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("baby_web_link_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Language,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = strings.babyWebLinkTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                PulseStatusDot(
                                    isOnline = webConnected,
                                    activeColor = StatusOnline,
                                    inactiveColor = MaterialTheme.colorScheme.outlineVariant
                                )
                            }
                            Text(
                                text = strings.babyWebLinkSub,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = babyWebUrl,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = {
                                        copyToClipboard(context, babyWebUrl)
                                        copiedBabyUrl = true
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("copy_baby_link_button")
                                ) {
                                    Icon(
                                        imageVector = if (copiedBabyUrl) Icons.Default.Check else Icons.Default.ContentCopy,
                                        contentDescription = null,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (copiedBabyUrl) strings.copiedToast else strings.copyLinkBtn)
                                }
                                OutlinedButton(
                                    onClick = { showBabyWebDialog = true },
                                    modifier = Modifier.testTag("qr_baby_link_button")
                                ) {
                                    Icon(Icons.Default.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("QR")
                                }
                            }
                        }
                    }
                }

                // Live Telemetry Card when Armed
                item(key = "telemetry") {
                    val animMotion by animateFloatAsState(
                        targetValue = motionLevel.coerceIn(0f, 1f),
                        animationSpec = tween(220),
                        label = "motion_bar"
                    )
                    val animDb by animateFloatAsState(
                        targetValue = ((audioTelemetry.decibelsDb + 60f) / 60f).coerceIn(0f, 1f),
                        animationSpec = tween(220),
                        label = "db_bar"
                    )
                    LiquidGlassCard(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(strings.telemetryTitle, style = MaterialTheme.typography.titleMedium)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(strings.motionActivityLabel, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "${(motionLevel * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                            LinearProgressIndicator(
                                progress = { animMotion },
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
                                    text = audioTelemetry.topLabel,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    text = "${audioTelemetry.decibelsDb.toInt()} dBFS • ${(audioTelemetry.cryConfidence * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                            LinearProgressIndicator(
                                progress = { animDb },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(CircleShape)
                            )

                            Spacer(Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = strings.acousticSpectrumLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (audioTelemetry.coughConfidence >= 0.2f) {
                                    Surface(
                                        color = StatusCryAlert.copy(alpha = 0.16f),
                                        shape = CircleShape
                                    ) {
                                        Text(
                                            text = "${if (strings.isRtl) "سرفه" else "Cough"} ${(audioTelemetry.coughConfidence * 100).toInt()}%",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = StatusCryAlert,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }

                            val barActiveColor = if (audioTelemetry.cryConfidence >= 0.24f || audioTelemetry.coughConfidence >= 0.24f) {
                                StatusCryAlert
                            } else {
                                MaterialTheme.colorScheme.secondary
                            }
                            val barTrackColor = MaterialTheme.colorScheme.surfaceVariant
                            Canvas(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(34.dp)
                            ) {
                                val bands = audioTelemetry.spectrumBands
                                val count = bands.size.coerceAtLeast(1)
                                val gap = 8.dp.toPx()
                                val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(4f)
                                bands.forEachIndexed { idx, level ->
                                    val x = idx * (barWidth + gap)
                                    val barHeight = (size.height * level.coerceIn(0.08f, 1f))
                                    drawRoundRect(
                                        color = barTrackColor,
                                        topLeft = Offset(x, 0f),
                                        size = Size(barWidth, size.height),
                                        cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                                    )
                                    drawRoundRect(
                                        color = barActiveColor,
                                        topLeft = Offset(x, size.height - barHeight),
                                        size = Size(barWidth, barHeight),
                                        cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Offline DSP Soothing Sound Synthesizer
            item(key = "lullaby_card") {
                LiquidGlassCard(
                    accentColor = MaterialTheme.colorScheme.secondary,
                    highlighted = lullabyMode != LullabyMode.OFF,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.MusicNote,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary
                            )
                            Text(
                                text = strings.lullabyTitle,
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LullabyMode.entries.forEach { mode ->
                                val label = when (mode) {
                                    LullabyMode.OFF -> strings.lullabyOff
                                    LullabyMode.PINK_NOISE -> strings.lullabyPinkNoise
                                    LullabyMode.HEARTBEAT_HUM -> strings.lullabyHeartbeat
                                }
                                FilterChip(
                                    selected = lullabyMode == mode,
                                    onClick = { onLullabyModeChange(mode) },
                                    label = { Text(label, maxLines = 1, softWrap = false) },
                                    modifier = Modifier.testTag("lullaby_chip_${mode.name.lowercase()}")
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(strings.autoLullabyTitle, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    strings.autoLullabySub,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = config.autoLullabyOnCry,
                                onCheckedChange = onAutoLullabyToggle,
                                modifier = Modifier.testTag("auto_lullaby_switch")
                            )
                        }
                    }
                }
            }

            // Detection Sensitivity & AI Controls
            item(key = "detection_settings") {
                LiquidGlassCard(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(strings.detectionSettingsTitle, style = MaterialTheme.typography.titleLarge)

                        Column {
                            val sensLabel = when {
                                config.motionSensitivity < 0.38f -> strings.sensLow
                                config.motionSensitivity < 0.72f -> strings.sensMedium
                                else -> strings.sensHigh
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(strings.motionSensitivityLabel, style = MaterialTheme.typography.titleMedium)
                                Text(sensLabel, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            }
                            Slider(
                                value = config.motionSensitivity,
                                onValueChange = onMotionSensitivityChange,
                                valueRange = 0.15f..1.0f,
                                modifier = Modifier.testTag("motion_sensitivity_slider")
                            )
                        }

                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(strings.soundTriggerLabel, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${config.soundThresholdDb.toInt()} dBFS",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Slider(
                                value = config.soundThresholdDb,
                                onValueChange = onSoundThresholdChange,
                                valueRange = -45f..-12f,
                                modifier = Modifier.testTag("sound_threshold_slider")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                                Column {
                                    Text(strings.cryAiTitle, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        strings.cryAiSub,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = config.cryDetectionEnabled,
                                onCheckedChange = onCryDetectionToggle,
                                modifier = Modifier.testTag("cry_ai_switch")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Brightness2, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Column {
                                    Text(strings.lowLightTitle, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        strings.lowLightSub,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = config.lowLightBoost,
                                onCheckedChange = onLowLightToggle,
                                modifier = Modifier.testTag("low_light_switch")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.CenterFocusStrong, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                                Column {
                                    Text(strings.cribRoiTitle, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        strings.cribRoiSub,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = config.cribRoiFocus,
                                onCheckedChange = onCribRoiToggle,
                                modifier = Modifier.testTag("crib_roi_switch")
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(strings.cooldownLabel, style = MaterialTheme.typography.titleMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(5, 15, 30).forEach { sec ->
                                    FilterChip(
                                        selected = config.alertCooldownSec == sec,
                                        onClick = { onCooldownChange(sec) },
                                        label = { Text("${sec}s") }
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(strings.alarmOverrideTitle, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    strings.alarmOverrideSub,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = config.alarmSoundOverride,
                                onCheckedChange = onAlarmOverrideToggle
                            )
                        }
                    }
                }
            }

            if (!PermissionHelper.isIgnoringBatteryOptimizations(context)) {
                item(key = "battery_prompt") {
                    LiquidGlassCard(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.BatteryChargingFull, contentDescription = null)
                                Column {
                                    Text(strings.batteryTitle, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        strings.batterySub,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            OutlinedButton(
                                onClick = { PermissionHelper.openBatteryOptimizationSettings(context) }
                            ) {
                                Text(strings.allowBtn)
                            }
                        }
                    }
                }
            }
        }

        if (showBabyWebDialog) {
            WebLinkShareDialog(
                title = strings.babyWebLinkTitle,
                description = strings.babyWebLinkSub,
                url = babyWebUrl,
                isGuestConnected = webConnected,
                onDismiss = { showBabyWebDialog = false }
            )
        }

        // Pure OLED Blackout Screen Overlay
        if (isBlackoutMode) {
            BackHandler { onSetBlackout(false) }
            BlackoutOverlay(
                onWake = { onSetBlackout(false) }
            )
        }
    }
}

@Composable
private fun BlackoutOverlay(onWake: () -> Unit) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    DisposableEffect(Unit) {
        val activity = context.findActivity()
        val originalBrightness = activity?.window?.attributes?.screenBrightness ?: -1f
        activity?.window?.let { win ->
            val lp = win.attributes
            lp.screenBrightness = 0.01f
            win.attributes = lp
        }
        onDispose {
            activity?.window?.let { win ->
                val lp = win.attributes
                lp.screenBrightness = originalBrightness
                win.attributes = lp
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(onLongPress = { onWake() })
            }
            .testTag("blackout_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(32.dp)
        ) {
            Icon(
                imageVector = Icons.Default.VisibilityOff,
                contentDescription = strings.blackoutTitle,
                tint = Color.White.copy(alpha = 0.16f),
                modifier = Modifier.size(44.dp)
            )
            Text(
                text = strings.blackoutTitle,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White.copy(alpha = 0.22f),
                textAlign = TextAlign.Center
            )
            Text(
                text = strings.blackoutHint,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.16f),
                textAlign = TextAlign.Center
            )
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
