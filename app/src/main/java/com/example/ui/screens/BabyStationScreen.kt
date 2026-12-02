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
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Brightness2
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.babymonitor.AudioTelemetry
import com.example.babymonitor.MotionDetectorAnalyzer
import com.example.core.model.CallState
import com.example.data.local.BabyMonitorConfig
import com.example.ui.components.PermissionHelper
import com.example.ui.components.PermissionStatusBanner
import java.util.concurrent.Executors

@Composable
fun BabyStationScreen(
    isArmed: Boolean,
    isBlackoutMode: Boolean,
    subscribedWatchersCount: Int,
    callState: CallState,
    config: BabyMonitorConfig,
    audioTelemetry: AudioTelemetry,
    motionLevel: Float,
    motionAnalyzer: MotionDetectorAnalyzer,
    onArmStation: () -> Unit,
    onDisarmStation: () -> Unit,
    onSetBlackout: (Boolean) -> Unit,
    onMotionSensitivityChange: (Float) -> Unit,
    onSoundThresholdChange: (Float) -> Unit,
    onCryDetectionToggle: (Boolean) -> Unit,
    onLowLightToggle: (Boolean) -> Unit,
    onCooldownChange: (Int) -> Unit,
    onAlarmOverrideToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val hasMediaPermissions = PermissionHelper.hasCoreMediaPermissions(context)
    val shouldBindCameraX = isArmed && callState is CallState.Idle && hasMediaPermissions

    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    val previewView = remember { PreviewView(context) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }

    DisposableEffect(Unit) {
        onDispose { analysisExecutor.shutdown() }
    }

    // Bind CameraX Preview + Motion Analysis only while armed & not in active WebRTC stream
    DisposableEffect(shouldBindCameraX) {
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

                    val selector = CameraSelector.DEFAULT_BACK_CAMERA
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

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                PermissionStatusBanner()
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (isArmed) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        }
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ChildCare,
                                contentDescription = null,
                                modifier = Modifier.size(30.dp)
                            )
                            Column {
                                Text(
                                    text = if (isArmed) "Baby Station Armed" else "Setup This Phone as Baby Station",
                                    style = MaterialTheme.typography.titleLarge
                                )
                                Text(
                                    text = if (isArmed) {
                                        "Monitoring active • $subscribedWatchersCount parent phone(s) subscribed for alerts."
                                    } else {
                                        "Place near the crib plugged in. Alerts fire only to opted-in parent phones."
                                    },
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }

                        if (shouldBindCameraX) {
                            AndroidView(
                                factory = { previewView },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(190.dp)
                                    .clip(RoundedCornerShape(16.dp))
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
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
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("arm_station_button")
                            ) {
                                Icon(Icons.Default.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (isArmed) "Disarm" else "Arm Station")
                            }

                            if (isArmed) {
                                OutlinedButton(
                                    onClick = { onSetBlackout(true) },
                                    modifier = Modifier.testTag("blackout_mode_button")
                                ) {
                                    Icon(Icons.Default.DarkMode, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Blackout")
                                }
                            }
                        }
                    }
                }
            }

            // Live Telemetry Card when Armed
            if (isArmed) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("Live Nursery Telemetry", style = MaterialTheme.typography.titleMedium)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Motion Activity", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "${(motionLevel * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                            LinearProgressIndicator(
                                progress = { motionLevel.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth()
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Audio: ${audioTelemetry.topLabel}",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    text = "${audioTelemetry.decibelsDb.toInt()} dBFS • Cry ${(audioTelemetry.cryConfidence * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                            LinearProgressIndicator(
                                progress = { ((audioTelemetry.decibelsDb + 60f) / 60f).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            // Detection Sensitivity & AI Controls
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Detection & Night Settings", style = MaterialTheme.typography.titleLarge)

                        Column {
                            val sensLabel = when {
                                config.motionSensitivity < 0.38f -> "Low"
                                config.motionSensitivity < 0.72f -> "Medium"
                                else -> "High"
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Motion Sensitivity", style = MaterialTheme.typography.titleMedium)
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
                                Text("Sound Trigger Level", style = MaterialTheme.typography.titleMedium)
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
                                Icon(Icons.Default.GraphicEq, contentDescription = null)
                                Column {
                                    Text("On-Device Baby Cry AI", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Offline YAMNet model classifies infant crying",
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
                                Icon(Icons.Default.Brightness2, contentDescription = null)
                                Column {
                                    Text("Low-Light Camera Boost", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Raises exposure gently without flash",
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

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Alert Cooldown", style = MaterialTheme.typography.titleMedium)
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
                                Text("Urgent Alarm Override", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Wake parent screen on cry alerts",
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

            // Battery Optimization Exemption Prompt
            if (!PermissionHelper.isIgnoringBatteryOptimizations(context)) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        ),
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
                                    Text("Keep Station Awake Overnight", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Exempt HearthLink from battery Doze on older phones.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            OutlinedButton(
                                onClick = { PermissionHelper.openBatteryOptimizationSettings(context) }
                            ) {
                                Text("Allow")
                            }
                        }
                    }
                }
            }
        }

        // Pure OLED Blackout Screen Overlay (Zero Light Emission in Nursery)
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
                contentDescription = "Blackout active",
                tint = Color.White.copy(alpha = 0.16f),
                modifier = Modifier.size(44.dp)
            )
            Text(
                text = "Baby Station Armed • Blackout Active",
                style = MaterialTheme.typography.titleMedium,
                color = Color.White.copy(alpha = 0.22f),
                textAlign = TextAlign.Center
            )
            Text(
                text = "Long-press anywhere (or press Back) to wake screen",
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
