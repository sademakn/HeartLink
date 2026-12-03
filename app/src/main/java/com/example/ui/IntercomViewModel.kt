package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.HearthLinkApp
import com.example.babymonitor.AudioTelemetry
import com.example.core.CallCoordinator
import com.example.core.model.AlertEventEntity
import com.example.core.model.AppLanguage
import com.example.core.model.AppThemeMode
import com.example.core.model.BandwidthMode
import com.example.core.model.CallState
import com.example.core.model.DeviceRole
import com.example.core.model.LullabyMode
import com.example.core.model.PeerDevice
import com.example.core.model.VideoFilterMode
import com.example.data.local.BabyMonitorConfig
import com.example.data.local.DeviceIdentity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.webrtc.EglBase
import org.webrtc.VideoTrack

class IntercomViewModel(application: Application) : AndroidViewModel(application) {

    val coordinator: CallCoordinator = (application as HearthLinkApp).coordinator
    private val repo = coordinator.repository

    val identity: StateFlow<DeviceIdentity> = coordinator.identity
    val peers: StateFlow<List<PeerDevice>> = repo.peers
    val recentAlerts: StateFlow<List<AlertEventEntity>> = repo.recentAlerts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val callState: StateFlow<CallState> = coordinator.callState
    val isBabyStationArmed: StateFlow<Boolean> = coordinator.isBabyStationArmed
    val isBlackoutMode: StateFlow<Boolean> = coordinator.isBlackoutMode
    val isTvCasting: StateFlow<Boolean> = coordinator.isTvCasting
    val tvConnected: StateFlow<Boolean> = coordinator.tvCastServer.tvConnected
    val webConnected: StateFlow<Boolean> = coordinator.tvCastServer.webConnected
    val parentTalkingToStation: StateFlow<Boolean> = coordinator.parentTalkingToStation
    val localIp: StateFlow<String> = coordinator.localIp
    val activeSignalingPort: StateFlow<Int> = repo.signalingEngine.activePort
    val activeHttpPort: StateFlow<Int> = coordinator.tvCastServer.activeHttpPort
    val activeHttpsPort: StateFlow<Int> = coordinator.tvCastServer.activeHttpsPort
    val subscribedStationIds: StateFlow<Set<String>> = coordinator.subscribedStationIds
    val subscribedWatchers: StateFlow<Set<String>> = coordinator.subscribedWatchers
    val isBroadcasting: StateFlow<Boolean> = repo.nsdDiscovery.isBroadcasting
    val isScanning: StateFlow<Boolean> = repo.nsdDiscovery.isScanning

    val babyConfig: StateFlow<BabyMonitorConfig> = coordinator.babyConfig
    val audioTelemetry: StateFlow<AudioTelemetry> = coordinator.cryDetector.telemetry
    val motionLevel: StateFlow<Float> = coordinator.motionAnalyzer.motionLevel
    val motionHeatmap: StateFlow<List<Float>> = coordinator.motionAnalyzer.motionHeatmap
    val ambientBrightness: StateFlow<Float> = coordinator.motionAnalyzer.ambientBrightness
    val lullabyMode: StateFlow<LullabyMode> = coordinator.soothingAudio.mode
    val videoFilterMode: StateFlow<VideoFilterMode> = coordinator.webRtcManager.videoFilterMode

    val localVideoTrack: StateFlow<VideoTrack?> = coordinator.webRtcManager.localVideoTrack
    val remoteVideoTrack: StateFlow<VideoTrack?> = coordinator.webRtcManager.remoteVideoTrack
    val eglBase: EglBase = coordinator.webRtcManager.eglBase

    private val _manualIpStatus = MutableStateFlow<String?>(null)
    val manualIpStatus: StateFlow<String?> = _manualIpStatus.asStateFlow()

    private val _isPingingManualIp = MutableStateFlow(false)
    val isPingingManualIp: StateFlow<Boolean> = _isPingingManualIp.asStateFlow()

    init {
        coordinator.startLanStack()
    }

    fun refreshLanDiscovery() = coordinator.refreshNetwork()

    fun updateNickname(name: String) = coordinator.updateIdentityNickname(name)

    fun setTvModeEnabled(enabled: Boolean) = coordinator.setTvMode(enabled)

    fun setLanguage(language: AppLanguage) = coordinator.setLanguage(language)

    fun setThemeMode(mode: AppThemeMode) = coordinator.setThemeMode(mode)

    fun setDefaultBandwidthMode(mode: BandwidthMode) = coordinator.setDefaultBandwidthMode(mode)

    fun saveDevice(peer: PeerDevice, customName: String? = null) {
        viewModelScope.launch { repo.saveDevice(peer, customName) }
    }

    fun renameSavedDevice(deviceId: String, newName: String) {
        viewModelScope.launch { repo.renameSavedDevice(deviceId, newName) }
    }

    fun deleteSavedDevice(deviceId: String) {
        viewModelScope.launch { repo.deleteSavedDevice(deviceId) }
    }

    fun connectManualIp(ip: String, nickname: String) {
        viewModelScope.launch {
            _isPingingManualIp.value = true
            _manualIpStatus.value = null
            val ok = repo.addOrVerifyManualIp(ip, nickname)
            _isPingingManualIp.value = false
            _manualIpStatus.value = if (ok) {
                "Connected to $ip on LAN"
            } else {
                "Added $ip (device offline or unreachable on LAN)"
            }
        }
    }

    fun clearManualIpStatus() {
        _manualIpStatus.value = null
    }

    fun startIntercomCall(peer: PeerDevice, isVideo: Boolean) {
        coordinator.startCall(peer, isVideo = isVideo, isBabyFeed = false)
    }

    fun connectToBabyStation(station: PeerDevice) {
        coordinator.startCall(station, isVideo = true, isBabyFeed = true)
    }

    fun toggleStationAlertSubscription(station: PeerDevice, enabled: Boolean) {
        coordinator.setStationAlertSubscription(station, enabled)
    }

    fun acceptIncomingCall() = coordinator.acceptIncomingCall()
    fun rejectIncomingCall() = coordinator.rejectIncomingCall()
    fun endCall() = coordinator.endCall()

    fun toggleMicMute() = coordinator.toggleMicMute()
    fun setPushToTalkHolding(holding: Boolean) = coordinator.setPushToTalkHolding(holding)
    fun toggleTalkLock() = coordinator.toggleTalkLock()
    fun toggleCamera() = coordinator.toggleCamera()
    fun switchCamera() = coordinator.switchCamera()
    fun toggleSpeakerphone() = coordinator.toggleSpeakerphone()
    fun setBandwidthMode(mode: BandwidthMode) = coordinator.setBandwidthMode(mode)
    fun setVideoFilterMode(mode: VideoFilterMode) = coordinator.setVideoFilterMode(mode)
    fun captureRemoteSnapshot(onResult: (Boolean, String?) -> Unit) = coordinator.captureRemoteSnapshot(onResult)
    fun setLullabyMode(mode: LullabyMode) = coordinator.setLullabyMode(mode)
    fun sendStationCommand(commandType: String, commandValue: String) =
        coordinator.sendStationCommand(commandType, commandValue)

    fun startTvCast() = coordinator.startTvCast()
    fun stopTvCast() = coordinator.stopTvCast()
    fun getTvCastUrl(): String = "http://${localIp.value}:${activeHttpPort.value}/tv"
    fun getWebCallUrl(): String = "https://${localIp.value}:${activeHttpsPort.value}/call"
    fun getBabyWebUrl(): String = "https://${localIp.value}:${activeHttpsPort.value}/baby"

    fun armBabyStation() = coordinator.armBabyStation()
    fun disarmBabyStation() = coordinator.disarmBabyStation()
    fun setBlackoutMode(enabled: Boolean) = coordinator.setBlackoutMode(enabled)

    fun updateMotionSensitivity(value: Float) {
        viewModelScope.launch {
            repo.preferences.updateBabyConfig { it.copy(motionSensitivity = value) }
        }
    }

    fun updateSoundThresholdDb(value: Float) {
        viewModelScope.launch {
            repo.preferences.updateBabyConfig { it.copy(soundThresholdDb = value) }
        }
    }

    fun setCryDetectionEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repo.preferences.updateBabyConfig { it.copy(cryDetectionEnabled = enabled) }
        }
    }

    fun setLowLightBoost(enabled: Boolean) {
        viewModelScope.launch {
            repo.preferences.updateBabyConfig { it.copy(lowLightBoost = enabled) }
        }
    }

    fun setCooldownSec(seconds: Int) {
        viewModelScope.launch {
            repo.preferences.updateBabyConfig { it.copy(alertCooldownSec = seconds) }
        }
    }

    fun setAlarmSoundOverride(enabled: Boolean) {
        viewModelScope.launch {
            repo.preferences.updateBabyConfig { it.copy(alarmSoundOverride = enabled) }
        }
    }

    fun setCribRoiFocus(enabled: Boolean) {
        viewModelScope.launch {
            repo.preferences.updateBabyConfig { it.copy(cribRoiFocus = enabled) }
        }
    }

    fun setAutoLullabyOnCry(enabled: Boolean) {
        viewModelScope.launch {
            repo.preferences.updateBabyConfig { it.copy(autoLullabyOnCry = enabled) }
        }
    }

    fun clearAlerts() {
        viewModelScope.launch { repo.clearAlerts() }
    }

    fun findBabyStations(list: List<PeerDevice>): List<PeerDevice> {
        return list.filter { it.role == DeviceRole.BABY_STATION }
    }

    fun exitApp() {
        coordinator.shutdownApp()
    }
}
