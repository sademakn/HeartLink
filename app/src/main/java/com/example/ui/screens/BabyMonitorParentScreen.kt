package com.example.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Healing
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.core.model.AlertEventEntity
import com.example.core.model.AlertType
import com.example.core.model.DeviceRole
import com.example.core.model.PeerDevice
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.MonogramGlassAvatar
import com.example.ui.components.PulseStatusDot
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.StatusCryAlert
import com.example.ui.theme.StatusOnline
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BabyMonitorParentScreen(
    peers: List<PeerDevice>,
    subscribedStationIds: Set<String>,
    alerts: List<AlertEventEntity>,
    onConnectToStation: (PeerDevice) -> Unit,
    onToggleAlertSubscription: (PeerDevice, Boolean) -> Unit,
    onClearAlerts: () -> Unit,
    bottomContentPadding: Dp = 16.dp,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val stations = remember(peers) {
        peers.filter { it.role == DeviceRole.BABY_STATION }
    }
    val fallbackPeers = remember(peers, stations) {
        if (stations.isNotEmpty()) emptyList() else peers.filter { it.isOnline }
    }
    val dateFormatter = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = bottomContentPadding),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "header_banner") {
            LiquidGlassCard(
                shape = MaterialTheme.shapes.large,
                accentColor = MaterialTheme.colorScheme.secondary,
                highlighted = true,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MonogramGlassAvatar(
                        name = "BM",
                        accentColor = MaterialTheme.colorScheme.secondary,
                        secondaryColor = MaterialTheme.colorScheme.primary,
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
                    Column {
                        Text(
                            text = strings.parentMonitorTitle,
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = strings.parentMonitorSub,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item(key = "nursery_overview_header") {
            Text(
                text = strings.sectionNurseryOverview,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }

        item(key = "nursery_insights") {
            val cryCount = remember(alerts) { alerts.count { it.alertType == AlertType.BABY_CRY.name } }
            val coughOrSoundCount = remember(alerts) {
                alerts.count {
                    it.alertType == AlertType.COUGH_DETECTED.name || it.alertType == AlertType.SOUND_PEAK.name
                }
            }
            val motionCount = remember(alerts) { alerts.count { it.alertType == AlertType.MOTION.name } }

            LiquidGlassCard(
                shape = MaterialTheme.shapes.large,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("nursery_insights_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Insights,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = strings.insightsTitle,
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    if (alerts.isEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PulseStatusDot(
                                isOnline = true,
                                activeColor = StatusOnline,
                                inactiveColor = StatusOnline,
                                size = 9.dp
                            )
                            Text(
                                text = strings.insightsAllQuiet,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            InsightStatPill(
                                label = if (strings.isRtl) "گریه" else "Cry",
                                count = cryCount,
                                isUrgent = cryCount > 0,
                                modifier = Modifier.weight(1f)
                            )
                            InsightStatPill(
                                label = if (strings.isRtl) "صدا / سرفه" else "Audio",
                                count = coughOrSoundCount,
                                isUrgent = false,
                                modifier = Modifier.weight(1f)
                            )
                            InsightStatPill(
                                label = if (strings.isRtl) "حرکت" else "Motion",
                                count = motionCount,
                                isUrgent = false,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        item(key = "stations_title") {
            Text(
                text = strings.availableStationsTitle,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }

        if (stations.isEmpty() && fallbackPeers.isEmpty()) {
            item(key = "no_stations") {
                LiquidGlassCard(
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(strings.noStationsTitle, style = MaterialTheme.typography.titleMedium)
                        Text(
                            strings.noStationsSub,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(stations.ifEmpty { fallbackPeers }, key = { it.deviceId }) { station ->
                val isSubscribed = subscribedStationIds.contains(station.deviceId)
                LiquidGlassCard(
                    shape = MaterialTheme.shapes.large,
                    accentColor = if (isSubscribed) MaterialTheme.colorScheme.primary else null,
                    highlighted = isSubscribed,
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateItem()
                        .testTag("station_card_${station.deviceId}")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.padding(end = 8.dp)) {
                                Text(
                                    text = station.nickname,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (station.role == DeviceRole.BABY_STATION) {
                                        "${strings.armedStationLabel} • ${station.ipAddress}"
                                    } else {
                                        "${strings.lanPeerLabel} • ${station.ipAddress}"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Button(
                                onClick = { onConnectToStation(station) },
                                enabled = station.isOnline,
                                modifier = Modifier.testTag("watch_nursery_button")
                            ) {
                                Icon(Icons.Default.Videocam, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = strings.watchSootheBtn,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = if (isSubscribed) {
                                        Icons.Default.NotificationsActive
                                    } else {
                                        Icons.Default.NotificationsOff
                                    },
                                    contentDescription = null,
                                    tint = if (isSubscribed) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                                Column {
                                    Text(
                                        text = if (isSubscribed) strings.watchAlertsOn else strings.watchAlertsOff,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (isSubscribed) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                    Text(
                                        text = if (isSubscribed) strings.watchAlertsOnSub else strings.watchAlertsOffSub,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = isSubscribed,
                                onCheckedChange = { enabled -> onToggleAlertSubscription(station, enabled) },
                                modifier = Modifier.testTag("watch_alerts_switch_${station.deviceId}")
                            )
                        }
                    }
                }
            }
        }

        item(key = "alerts_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = strings.alertLogTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                if (alerts.isNotEmpty()) {
                    TextButton(onClick = onClearAlerts) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.clearBtn)
                    }
                }
            }
        }

        if (alerts.isEmpty()) {
            item(key = "no_alerts") {
                LiquidGlassCard(
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            strings.noAlertsText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(alerts, key = { it.id }) { event ->
                val isCry = event.alertType == AlertType.BABY_CRY.name
                LiquidGlassCard(
                    shape = MaterialTheme.shapes.large,
                    accentColor = if (isCry) MaterialTheme.colorScheme.error else null,
                    highlighted = isCry,
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateItem()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isCry) {
                                MaterialTheme.colorScheme.errorContainer
                            } else {
                                MaterialTheme.colorScheme.primaryContainer
                            },
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                imageVector = when (event.alertType) {
                                    AlertType.BABY_CRY.name -> Icons.Default.ChildCare
                                    AlertType.COUGH_DETECTED.name -> Icons.Default.Healing
                                    AlertType.MOTION.name -> Icons.AutoMirrored.Filled.DirectionsRun
                                    else -> Icons.Default.GraphicEq
                                },
                                contentDescription = event.alertType,
                                tint = if (isCry) {
                                    MaterialTheme.colorScheme.onErrorContainer
                                } else {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                },
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = event.message,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "${event.stationName} • ${dateFormatter.format(Date(event.timestamp))}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InsightStatPill(
    label: String,
    count: Int,
    isUrgent: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isUrgent) {
            StatusCryAlert.copy(alpha = 0.14f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = if (isUrgent) StatusCryAlert else MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
