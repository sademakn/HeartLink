package com.example.service

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.HearthLinkApp
import com.example.MainActivity
import com.example.core.model.AppThemeMode
import com.example.core.model.DeviceRole
import com.example.core.model.PeerDevice
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.i18n.stringsFor
import com.example.ui.theme.HearthLinkTheme

class IncomingCallActivity : ComponentActivity() {

    companion object {
        const val EXTRA_MODE = "extra_mode"
        const val MODE_CALL = "mode_call"
        const val MODE_ALARM = "mode_alarm"
        const val EXTRA_CALL_ID = "extra_call_id"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_SUBTITLE = "extra_subtitle"
        const val EXTRA_STATION_ID = "extra_station_id"
        const val EXTRA_STATION_NAME = "extra_station_name"
        const val EXTRA_STATION_IP = "extra_station_ip"
        const val EXTRA_STATION_PORT = "extra_station_port"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }

        val mode = intent.getStringExtra(EXTRA_MODE) ?: MODE_CALL
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "HearthLink"
        val subtitle = intent.getStringExtra(EXTRA_SUBTITLE) ?: ""
        val coordinator = (application as HearthLinkApp).coordinator

        setContent {
            val identity by coordinator.identity.collectAsStateWithLifecycle()
            val strings = remember(identity.language) { stringsFor(identity.language) }
            val dir = if (strings.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
            CompositionLocalProvider(
                LocalAppStrings provides strings,
                LocalLayoutDirection provides dir
            ) {
                HearthLinkTheme(themeMode = AppThemeMode.DARK) {
                    IncomingAlertScreen(
                        isAlarm = mode == MODE_ALARM,
                        title = title,
                        subtitle = subtitle,
                    onAccept = {
                        if (mode == MODE_ALARM) {
                            val stationIp = intent.getStringExtra(EXTRA_STATION_IP).orEmpty()
                            val stationId = intent.getStringExtra(EXTRA_STATION_ID).orEmpty()
                            val stationName = intent.getStringExtra(EXTRA_STATION_NAME) ?: "Baby Station"
                            val stationPort = intent.getIntExtra(EXTRA_STATION_PORT, 8989)
                            if (stationIp.isNotBlank()) {
                                coordinator.startCall(
                                    PeerDevice(
                                        deviceId = stationId,
                                        nickname = stationName,
                                        ipAddress = stationIp,
                                        port = stationPort,
                                        role = DeviceRole.BABY_STATION,
                                        isOnline = true
                                    ),
                                    isVideo = true,
                                    isBabyFeed = true
                                )
                            }
                        } else {
                            coordinator.acceptIncomingCall()
                        }
                        startActivity(Intent(this, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        })
                        finish()
                    },
                    onDecline = {
                        if (mode == MODE_CALL) {
                            coordinator.rejectIncomingCall()
                        }
                        finish()
                    }
                    )
                }
            }
        }
    }
}

@Composable
private fun IncomingAlertScreen(
    isAlarm: Boolean,
    title: String,
    subtitle: String,
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    val strings = LocalAppStrings.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        MaterialTheme.colorScheme.background
                    )
                )
            )
            .systemBarsPadding()
            .padding(28.dp)
    ) {
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = CircleShape,
                color = if (isAlarm) {
                    MaterialTheme.colorScheme.errorContainer
                } else {
                    MaterialTheme.colorScheme.primaryContainer
                },
                modifier = Modifier.size(104.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isAlarm) Icons.Default.ChildCare else Icons.Default.Videocam,
                        contentDescription = title,
                        tint = if (isAlarm) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        },
                        modifier = Modifier.size(52.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(28.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Button(
                onClick = onDecline,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(58.dp)
                    .testTag("incoming_decline_button")
            ) {
                Icon(Icons.Default.CallEnd, contentDescription = null)
                Spacer(Modifier.size(8.dp))
                Text(strings.declineBtn)
            }

            Button(
                onClick = onAccept,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(58.dp)
                    .testTag("incoming_accept_button")
            ) {
                Icon(Icons.Default.Call, contentDescription = null)
                Spacer(Modifier.size(8.dp))
                Text(if (isAlarm) strings.watchSootheBtn else strings.answerBtn)
            }
        }
    }
}
