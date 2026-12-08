package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import com.example.ui.icons.DeleteForever
import com.example.ui.icons.DeleteSweep
import com.example.ui.icons.Key
import com.example.ui.icons.Language
import androidx.compose.material.icons.filled.Lock
import com.example.ui.icons.Palette
import com.example.ui.icons.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import com.example.ui.icons.Shield
import com.example.ui.icons.Speed
import com.example.ui.icons.Storage
import com.example.ui.icons.Tv
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import kotlinx.coroutines.delay
import com.example.core.model.AppLanguage
import com.example.core.model.AppThemeMode
import com.example.core.model.BandwidthMode
import com.example.data.local.ChatStorageStats
import com.example.data.local.DeviceIdentity
import com.example.ui.components.PermissionHelper
import com.example.ui.i18n.LocalAppStrings

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsSheet(
    identity: DeviceIdentity,
    storageStats: ChatStorageStats,
    onDismiss: () -> Unit,
    onUpdateNickname: (String) -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit,
    onSelectTheme: (AppThemeMode) -> Unit,
    onSelectBandwidth: (BandwidthMode) -> Unit,
    onSelectChatRetentionDays: (Int) -> Unit,
    onClearAllChatMedia: () -> Unit,
    onClearAllChats: () -> Unit,
    onSetNetworkPasscode: (String) -> Unit,
    onRotatePortalToken: () -> Unit,
    onToggleTvMode: (Boolean) -> Unit,
    onRequestExit: () -> Unit
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val isXiaomi = remember { PermissionHelper.isXiaomiOrHyperOsDevice() }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var nicknameDraft by remember(identity.nickname) { mutableStateOf(identity.nickname) }
    var passcodeDraft by remember(identity.networkPasscode) { mutableStateOf(identity.networkPasscode) }
    var showTokenRotatedNotice by remember { mutableStateOf(false) }

    LaunchedEffect(showTokenRotatedNotice) {
        if (showTokenRotatedNotice) {
            delay(2600)
            showTokenRotatedNotice = false
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = strings.settingsTitle,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            // Category 1: Identity & Appearance
            SettingsCategoryCard(title = strings.sectionIdentityAppearance) {
                Text(
                    text = strings.deviceIdentityLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = nicknameDraft,
                        onValueChange = { nicknameDraft = it },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_nickname_input")
                    )
                    IconButton(
                        onClick = {
                            if (nicknameDraft.trim().isNotEmpty()) {
                                onUpdateNickname(nicknameDraft.trim())
                            }
                        },
                        modifier = Modifier.testTag("settings_save_nickname_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = strings.saveBtn,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Language,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = strings.languageLabel,
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AppLanguage.entries.forEach { lang ->
                        FilterChip(
                            selected = identity.language == lang,
                            onClick = { onSelectLanguage(lang) },
                            label = { Text(lang.nativeLabel, maxLines = 1, softWrap = false) },
                            modifier = Modifier.testTag("language_chip_${lang.code}")
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Palette,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = strings.themeLabel,
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AppThemeMode.entries.forEach { mode ->
                        val label = if (identity.language == AppLanguage.FA) mode.labelFa else mode.labelEn
                        FilterChip(
                            selected = identity.themeMode == mode,
                            onClick = { onSelectTheme(mode) },
                            label = { Text(label, maxLines = 1, softWrap = false) },
                            modifier = Modifier.testTag("theme_chip_${mode.name.lowercase()}")
                        )
                    }
                }
            }

            // Category 2: Call Quality & TV Mode
            SettingsCategoryCard(title = strings.sectionCallAndTv) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Speed,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = strings.defaultQualityLabel,
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BandwidthMode.entries.forEach { bw ->
                        FilterChip(
                            selected = identity.bandwidthMode == bw,
                            onClick = { onSelectBandwidth(bw) },
                            label = { Text(bw.label) },
                            modifier = Modifier.testTag("quality_chip_${bw.name.lowercase()}")
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tv,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary
                        )
                        Text(
                            text = strings.tvModeBtn,
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    Switch(
                        checked = identity.tvModeEnabled,
                        onCheckedChange = onToggleTvMode,
                        modifier = Modifier.testTag("settings_tv_mode_switch")
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))

                Text(
                    text = strings.callReliabilityTitle,
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = strings.callReliabilityBody,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { PermissionHelper.openBatteryOptimizationSettings(context) },
                        modifier = Modifier.testTag("settings_battery_unrestricted_button")
                    ) {
                        Text(strings.allowBatteryUnrestrictedBtn)
                    }
                    OutlinedButton(
                        onClick = { PermissionHelper.openFullScreenIntentSettings(context) },
                        modifier = Modifier.testTag("settings_fullscreen_intent_button")
                    ) {
                        Text(strings.allowFullScreenCallBtn)
                    }
                    if (isXiaomi) {
                        OutlinedButton(
                            onClick = { PermissionHelper.openXiaomiAutostartSettings(context) },
                            modifier = Modifier.testTag("settings_xiaomi_autostart_button")
                        ) {
                            Text(strings.xiaomiAutostartBtn)
                        }
                        OutlinedButton(
                            onClick = { PermissionHelper.openXiaomiOtherPermissions(context) },
                            modifier = Modifier.testTag("settings_xiaomi_popups_button")
                        ) {
                            Text(strings.xiaomiPopupsBtn)
                        }
                    }
                }
            }

            // Category 3: Local Chat Storage & Auto-Clean
            SettingsCategoryCard(title = strings.sectionLocalStorage) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Storage,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = strings.storageManagerTitle,
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                Text(
                    text = strings.storageWarningBody,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LinearProgressIndicator(
                    progress = { storageStats.usageFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(CircleShape)
                )
                Text(
                    text = "${strings.storageUsedLabel}: ${formatBytesCompact(storageStats.usedBytes)} / 2.00 GB",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = strings.autoDeleteLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(7, 14, 30).forEach { days ->
                        FilterChip(
                            selected = identity.chatRetentionDays == days,
                            onClick = { onSelectChatRetentionDays(days) },
                            label = { Text("${days}d") },
                            modifier = Modifier.testTag("retention_chip_${days}d")
                        )
                    }
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onClearAllChatMedia,
                        modifier = Modifier.testTag("settings_clear_media_button")
                    ) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            strings.clearAllMediaBtn,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = onClearAllChats,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.testTag("settings_clear_history_button")
                    ) {
                        Icon(Icons.Default.DeleteForever, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            strings.clearChatHistoryBtn,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Category 4: LAN Security & Access Token
            SettingsCategoryCard(title = strings.sectionLanSecurity) {
                val hasPin = identity.networkPasscode.isNotEmpty()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (hasPin) Icons.Default.Lock else Icons.Default.Shield,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = strings.securityTitle,
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                Surface(
                    color = if (hasPin) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                    },
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Key,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (hasPin) strings.securityPinProtectedStatus else strings.securityOpenModeStatus,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Text(
                    text = strings.securityPasscodeHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = passcodeDraft,
                        onValueChange = { passcodeDraft = it },
                        label = {
                            Text(
                                strings.securityPasscodeLabel,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_passcode_input")
                    )
                    IconButton(
                        onClick = { onSetNetworkPasscode(passcodeDraft.trim()) },
                        modifier = Modifier.testTag("settings_save_passcode_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = strings.saveBtn,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                OutlinedButton(
                    onClick = {
                        onRotatePortalToken()
                        showTokenRotatedNotice = true
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_rotate_token_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        strings.rotateWebTokenBtn,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (showTokenRotatedNotice) {
                    Text(
                        text = strings.tokenRotatedToast,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            OutlinedButton(
                onClick = {
                    onDismiss()
                    onRequestExit()
                },
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.error
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_exit_button")
            ) {
                Icon(Icons.Default.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(strings.exitConfirmBtn)
            }
        }
    }
}

@Composable
private fun SettingsCategoryCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.34f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            content()
        }
    }
}
