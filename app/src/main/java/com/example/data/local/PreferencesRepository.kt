package com.example.data.local

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.model.AppLanguage
import com.example.core.model.AppThemeMode
import com.example.core.model.BandwidthMode
import com.example.core.model.DeviceRole
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "hearthlink_prefs")

data class DeviceIdentity(
    val uuid: String,
    val nickname: String,
    val role: DeviceRole,
    val tvModeEnabled: Boolean,
    val bandwidthMode: BandwidthMode,
    val language: AppLanguage = AppLanguage.EN,
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val chatRetentionDays: Int = 30,
    val networkPasscode: String = ""
)

data class BabyMonitorConfig(
    val motionSensitivity: Float = 0.55f,     // 0.0 (Low) .. 1.0 (High)
    val soundThresholdDb: Float = -26f,       // -45 dBFS .. -10 dBFS
    val cryDetectionEnabled: Boolean = true,
    val lowLightBoost: Boolean = false,
    val alertCooldownSec: Int = 15,
    val alarmSoundOverride: Boolean = true,
    val cribRoiFocus: Boolean = false,
    val autoLullabyOnCry: Boolean = false,
    val useFrontCamera: Boolean = false
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val DEVICE_UUID = stringPreferencesKey("device_uuid")
        val NICKNAME = stringPreferencesKey("device_nickname")
        val ROLE = stringPreferencesKey("device_role")
        val TV_MODE = booleanPreferencesKey("tv_mode_enabled")
        val BANDWIDTH_MODE = stringPreferencesKey("bandwidth_mode")

        val MOTION_SENSITIVITY = floatPreferencesKey("motion_sensitivity")
        val SOUND_THRESHOLD_DB = floatPreferencesKey("sound_threshold_db")
        val CRY_DETECTION = booleanPreferencesKey("cry_detection_enabled")
        val LOW_LIGHT_BOOST = booleanPreferencesKey("low_light_boost")
        val ALERT_COOLDOWN_SEC = intPreferencesKey("alert_cooldown_sec")
        val ALARM_SOUND_OVERRIDE = booleanPreferencesKey("alarm_sound_override")
        val CRIB_ROI_FOCUS = booleanPreferencesKey("crib_roi_focus")
        val AUTO_LULLABY_ON_CRY = booleanPreferencesKey("auto_lullaby_on_cry")
        val BABY_USE_FRONT_CAMERA = booleanPreferencesKey("baby_use_front_camera")
        val SUBSCRIBED_STATION_IDS = stringSetPreferencesKey("subscribed_station_ids")
        val APP_LANGUAGE = stringPreferencesKey("app_language")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val CHAT_RETENTION_DAYS = intPreferencesKey("chat_retention_days")
        val NETWORK_PASSCODE = stringPreferencesKey("network_passcode")
    }

    val subscribedStationIdsFlow: Flow<Set<String>> = context.dataStore.data.map { prefs ->
        prefs[Keys.SUBSCRIBED_STATION_IDS] ?: emptySet()
    }

    val identityFlow: Flow<DeviceIdentity> = context.dataStore.data.map { prefs ->
        val uuid = prefs[Keys.DEVICE_UUID] ?: ""
        val defaultName = Build.MODEL?.takeIf { it.isNotBlank() } ?: "Family Phone"
        val nickname = prefs[Keys.NICKNAME] ?: defaultName
        val roleName = prefs[Keys.ROLE] ?: DeviceRole.INTERCOM.name
        val role = runCatching { DeviceRole.valueOf(roleName) }.getOrDefault(DeviceRole.INTERCOM)
        val tvMode = prefs[Keys.TV_MODE] ?: false
        val bwName = prefs[Keys.BANDWIDTH_MODE] ?: BandwidthMode.BALANCED_480P.name
        val bw = runCatching { BandwidthMode.valueOf(bwName) }.getOrDefault(BandwidthMode.BALANCED_480P)
        val langCode = prefs[Keys.APP_LANGUAGE] ?: AppLanguage.EN.code
        val lang = AppLanguage.entries.firstOrNull { it.code == langCode } ?: AppLanguage.EN
        val themeStr = prefs[Keys.THEME_MODE] ?: AppThemeMode.SYSTEM.name
        val theme = runCatching { AppThemeMode.valueOf(themeStr) }.getOrDefault(AppThemeMode.SYSTEM)
        val retentionDays = (prefs[Keys.CHAT_RETENTION_DAYS] ?: 30).coerceIn(1, 30)
        val passcode = prefs[Keys.NETWORK_PASSCODE] ?: ""
        DeviceIdentity(
            uuid = uuid,
            nickname = nickname,
            role = role,
            tvModeEnabled = tvMode,
            bandwidthMode = bw,
            language = lang,
            themeMode = theme,
            chatRetentionDays = retentionDays,
            networkPasscode = passcode
        )
    }

    val babyConfigFlow: Flow<BabyMonitorConfig> = context.dataStore.data.map { prefs ->
        BabyMonitorConfig(
            motionSensitivity = prefs[Keys.MOTION_SENSITIVITY] ?: 0.55f,
            soundThresholdDb = prefs[Keys.SOUND_THRESHOLD_DB] ?: -26f,
            cryDetectionEnabled = prefs[Keys.CRY_DETECTION] ?: true,
            lowLightBoost = prefs[Keys.LOW_LIGHT_BOOST] ?: false,
            alertCooldownSec = prefs[Keys.ALERT_COOLDOWN_SEC] ?: 15,
            alarmSoundOverride = prefs[Keys.ALARM_SOUND_OVERRIDE] ?: true,
            cribRoiFocus = prefs[Keys.CRIB_ROI_FOCUS] ?: false,
            autoLullabyOnCry = prefs[Keys.AUTO_LULLABY_ON_CRY] ?: false,
            useFrontCamera = prefs[Keys.BABY_USE_FRONT_CAMERA] ?: false
        )
    }

    suspend fun ensureDeviceIdentity(): DeviceIdentity {
        val current = context.dataStore.data.first()
        if (current[Keys.DEVICE_UUID].isNullOrBlank()) {
            val generatedUuid = UUID.randomUUID().toString()
            val defaultName = Build.MODEL?.takeIf { it.isNotBlank() } ?: "Family Phone"
            context.dataStore.edit { prefs ->
                prefs[Keys.DEVICE_UUID] = generatedUuid
                if (prefs[Keys.NICKNAME].isNullOrBlank()) {
                    prefs[Keys.NICKNAME] = defaultName
                }
            }
        }
        return identityFlow.first()
    }

    suspend fun updateNickname(nickname: String) {
        val clean = nickname.trim().take(28)
        if (clean.isEmpty()) return
        context.dataStore.edit { it[Keys.NICKNAME] = clean }
    }

    suspend fun updateRole(role: DeviceRole) {
        context.dataStore.edit { it[Keys.ROLE] = role.name }
    }

    suspend fun setTvModeEnabled(enabled: Boolean) {
        context.dataStore.edit {
            it[Keys.TV_MODE] = enabled
            if (enabled) {
                it[Keys.ROLE] = DeviceRole.TV_RECEIVER.name
            } else if (it[Keys.ROLE] == DeviceRole.TV_RECEIVER.name) {
                it[Keys.ROLE] = DeviceRole.INTERCOM.name
            }
        }
    }

    suspend fun setBandwidthMode(mode: BandwidthMode) {
        context.dataStore.edit { it[Keys.BANDWIDTH_MODE] = mode.name }
    }

    suspend fun updateBabyConfig(transform: (BabyMonitorConfig) -> BabyMonitorConfig) {
        val current = babyConfigFlow.first()
        val updated = transform(current)
        context.dataStore.edit { prefs ->
            prefs[Keys.MOTION_SENSITIVITY] = updated.motionSensitivity.coerceIn(0.1f, 1.0f)
            prefs[Keys.SOUND_THRESHOLD_DB] = updated.soundThresholdDb.coerceIn(-45f, -10f)
            prefs[Keys.CRY_DETECTION] = updated.cryDetectionEnabled
            prefs[Keys.LOW_LIGHT_BOOST] = updated.lowLightBoost
            prefs[Keys.ALERT_COOLDOWN_SEC] = updated.alertCooldownSec.coerceIn(5, 60)
            prefs[Keys.ALARM_SOUND_OVERRIDE] = updated.alarmSoundOverride
            prefs[Keys.CRIB_ROI_FOCUS] = updated.cribRoiFocus
            prefs[Keys.AUTO_LULLABY_ON_CRY] = updated.autoLullabyOnCry
            prefs[Keys.BABY_USE_FRONT_CAMERA] = updated.useFrontCamera
        }
    }

    suspend fun setStationSubscribed(stationId: String, subscribed: Boolean) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.SUBSCRIBED_STATION_IDS] ?: emptySet()
            prefs[Keys.SUBSCRIBED_STATION_IDS] = if (subscribed) {
                current + stationId
            } else {
                current - stationId
            }
        }
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.dataStore.edit { it[Keys.APP_LANGUAGE] = language.code }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setChatRetentionDays(days: Int) {
        context.dataStore.edit { it[Keys.CHAT_RETENTION_DAYS] = days.coerceIn(1, 30) }
    }

    suspend fun setNetworkPasscode(passcode: String) {
        context.dataStore.edit { it[Keys.NETWORK_PASSCODE] = passcode.trim().take(32) }
    }
}
