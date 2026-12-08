package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.HearthLinkApp
import com.example.babymonitor.AudioTelemetry
import com.example.core.CallCoordinator
import com.example.core.model.ActiveLanCallRoom
import com.example.core.model.AlertEventEntity
import com.example.core.model.AppLanguage
import com.example.core.model.AppThemeMode
import com.example.core.model.BandwidthMode
import com.example.core.model.CallLogEntity
import com.example.core.model.CallReactionUi
import com.example.core.model.CallState
import com.example.core.model.ChatGroupEntity
import com.example.core.model.ChatMessageEntity
import com.example.core.model.DeviceRole
import com.example.core.model.InCallChatBubble
import com.example.core.model.LullabyMode
import com.example.core.model.PeerDevice
import com.example.core.model.VideoFilterMode
import com.example.data.local.BabyMonitorConfig
import com.example.data.local.ChatStorageStats
import com.example.data.local.DeviceIdentity
import com.example.data.local.MediaExportHelper
import com.example.data.repository.ChatActionFeedback
import com.example.network.discovery.LocalLanInterface
import com.example.network.discovery.NetworkUtils
import com.example.network.share.HostedLanFile
import com.example.network.transfer.TransferProgress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.webrtc.EglBase
import org.webrtc.VideoTrack
import java.io.File

enum class CallWindowMode {
    FULLSCREEN,
    HALF_PAGE,
    MINI_PIP,
    HIDDEN
}

class IntercomViewModel(application: Application) : AndroidViewModel(application) {

    val coordinator: CallCoordinator = (application as HearthLinkApp).coordinator
    private val repo = coordinator.repository
    private val chatRepo = coordinator.chatRepository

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
    val localInterfaces: StateFlow<List<LocalLanInterface>> = coordinator.localInterfaces
    val portalToken: StateFlow<String> = coordinator.portalToken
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

    val localVideoTrack: StateFlow<VideoTrack?> = combine(
        coordinator.callState,
        coordinator.webRtcManager.localVideoTrack,
        coordinator.groupWebRtcManager.localVideoTrack
    ) { state, singleTrack, groupTrack ->
        val active = state as? CallState.Active
        if (active?.isGroup == true) groupTrack else singleTrack
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val remoteVideoTrack: StateFlow<VideoTrack?> = coordinator.webRtcManager.remoteVideoTrack
    val groupRemoteVideoTracks: StateFlow<Map<String, VideoTrack?>> = coordinator.groupWebRtcManager.remoteVideoTracks
    val eglBase: EglBase = coordinator.webRtcManager.eglBase

    // Group Calls, Screen Share & WhatsApp/Telegram In-Call features
    val activeLanGroupCalls: StateFlow<List<ActiveLanCallRoom>> = coordinator.activeLanGroupCalls
    val callReactions: StateFlow<List<CallReactionUi>> = coordinator.callReactions
    val inCallChatMessages: StateFlow<List<InCallChatBubble>> = coordinator.inCallChatMessages

    // Direct & Group LAN Chats, Call Logs & 2 GB / 30-Day Storage Guardrails
    val chatGroups: StateFlow<List<ChatGroupEntity>> = chatRepo.groups
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val allChatMessages: StateFlow<List<ChatMessageEntity>> = chatRepo.allMessages
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val recentCallLogs: StateFlow<List<CallLogEntity>> = chatRepo.recentCallLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val chatStorageStats: StateFlow<ChatStorageStats> = chatRepo.storageStats
    val transferProgress: StateFlow<Map<String, TransferProgress>> = chatRepo.transferProgress
    val chatFeedback: SharedFlow<ChatActionFeedback> = chatRepo.feedback

    private val _manualIpStatus = MutableStateFlow<String?>(null)
    val manualIpStatus: StateFlow<String?> = _manualIpStatus.asStateFlow()

    private val _isPingingManualIp = MutableStateFlow(false)
    val isPingingManualIp: StateFlow<Boolean> = _isPingingManualIp.asStateFlow()

    private val _callWindowMode = MutableStateFlow(CallWindowMode.FULLSCREEN)
    val callWindowMode: StateFlow<CallWindowMode> = _callWindowMode.asStateFlow()

    init {
        coordinator.startLanStack()
        viewModelScope.launch {
            var previousIdleOrRinging = true
            coordinator.callState.collect { st ->
                when (st) {
                    is CallState.Idle, is CallState.IncomingRinging, is CallState.OutgoingRinging -> {
                        _callWindowMode.value = CallWindowMode.FULLSCREEN
                        previousIdleOrRinging = true
                    }
                    is CallState.Connecting -> {
                        if (previousIdleOrRinging) {
                            _callWindowMode.value = CallWindowMode.FULLSCREEN
                        }
                        previousIdleOrRinging = false
                    }
                    else -> {
                        previousIdleOrRinging = false
                    }
                }
            }
        }
    }

    fun setCallWindowMode(mode: CallWindowMode) {
        _callWindowMode.value = mode
    }

    fun refreshLanDiscovery() = coordinator.refreshNetwork()

    fun updateNickname(name: String) = coordinator.updateIdentityNickname(name)

    fun setTvModeEnabled(enabled: Boolean) = coordinator.setTvMode(enabled)

    fun setLanguage(language: AppLanguage) = coordinator.setLanguage(language)

    fun setThemeMode(mode: AppThemeMode) = coordinator.setThemeMode(mode)

    fun setDefaultBandwidthMode(mode: BandwidthMode) = coordinator.setDefaultBandwidthMode(mode)

    fun setChatRetentionDays(days: Int) = coordinator.setChatRetentionDays(days)

    fun setNetworkPasscode(passcode: String) = coordinator.setNetworkPasscode(passcode)

    fun rotatePortalToken() = coordinator.rotatePortalToken()

    fun getDirectConnectLink(): String {
        val ip = localIp.value
        if (!NetworkUtils.isValidIpv4(ip)) return ""
        val id = identity.value
        return NetworkUtils.buildShareableHttpConnectLink(
            ip = ip,
            httpPort = activeHttpPort.value,
            signalingPort = activeSignalingPort.value,
            deviceId = id.uuid,
            nickname = id.nickname
        )
    }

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

    fun startGroupCall(
        invitedPeers: List<PeerDevice>,
        isVideo: Boolean,
        groupId: String? = null,
        groupName: String? = null
    ) {
        coordinator.startGroupCall(
            invitedPeers = invitedPeers,
            isVideo = isVideo,
            groupId = groupId,
            groupName = groupName
        )
    }

    fun joinLanGroupCall(room: ActiveLanCallRoom) {
        coordinator.joinLanGroupCall(room)
    }

    fun invitePeerToActiveCall(peer: PeerDevice) {
        coordinator.invitePeerToActiveCall(peer)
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
    fun startScreenShare(permissionData: Intent) = coordinator.startScreenShare(permissionData)
    fun stopScreenShare() = coordinator.stopScreenShare()
    fun toggleRaiseHand() = coordinator.toggleRaiseHand()
    fun sendCallReaction(emoji: String) = coordinator.sendCallReaction(emoji)
    fun sendInCallChat(text: String) = coordinator.sendInCallChat(text)
    fun setBandwidthMode(mode: BandwidthMode) = coordinator.setBandwidthMode(mode)
    fun setVideoFilterMode(mode: VideoFilterMode) = coordinator.setVideoFilterMode(mode)
    fun captureRemoteSnapshot(onResult: (Boolean, String?) -> Unit) = coordinator.captureRemoteSnapshot(onResult)
    fun setLullabyMode(mode: LullabyMode) = coordinator.setLullabyMode(mode)
    fun sendStationCommand(commandType: String, commandValue: String) =
        coordinator.sendStationCommand(commandType, commandValue)

    val hostedFiles: StateFlow<List<HostedLanFile>> = coordinator.tvCastServer.fileShareManager.hostedFiles

    fun startTvCast() = coordinator.startTvCast()
    fun stopTvCast() = coordinator.stopTvCast()
    fun getTvCastUrl(): String =
        coordinator.securityManager.appendTokenToUrl("http://${localIp.value}:${activeHttpPort.value}/tv")
    fun getWebCallUrl(): String =
        coordinator.securityManager.appendTokenToUrl("https://${localIp.value}:${activeHttpsPort.value}/call")
    fun getBabyWebUrl(): String =
        coordinator.securityManager.appendTokenToUrl("https://${localIp.value}:${activeHttpsPort.value}/baby")
    fun getFileHubUrl(): String =
        coordinator.securityManager.appendTokenToUrl("http://${localIp.value}:${activeHttpPort.value}/files")
    fun getHostedFileUrl(file: HostedLanFile): String =
        coordinator.securityManager.appendTokenToUrl("http://${localIp.value}:${activeHttpPort.value}${file.buildPath()}")

    fun addHostedFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            coordinator.tvCastServer.fileShareManager.addFilesFromUris(uris)
        }
    }

    fun addHostedFolder(treeUri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            coordinator.tvCastServer.fileShareManager.addFolderTreeUri(treeUri)
        }
    }

    fun removeHostedFile(fileId: String) {
        coordinator.tvCastServer.fileShareManager.removeFile(fileId)
    }

    fun clearHostedFiles() {
        coordinator.tvCastServer.fileShareManager.clearAll()
    }

    fun armBabyStation() = coordinator.armBabyStation()
    fun disarmBabyStation() = coordinator.disarmBabyStation()
    fun setBlackoutMode(enabled: Boolean) = coordinator.setBlackoutMode(enabled)
    fun setBabyUseFrontCamera(useFront: Boolean) = coordinator.setBabyUseFrontCamera(useFront)
    fun toggleBabyStationCamera() = coordinator.toggleBabyStationCamera()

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

    // --- Direct & Group Chat Actions ---
    fun createChatGroup(name: String, members: List<PeerDevice>, onCreated: (ChatGroupEntity?) -> Unit = {}) {
        viewModelScope.launch {
            val group = chatRepo.createOrUpdateGroup(name = name, members = members)
            onCreated(group)
        }
    }

    fun markThreadRead(threadId: String) {
        viewModelScope.launch { chatRepo.markThreadRead(threadId, peers.value) }
    }

    fun sendChatText(
        threadId: String,
        isGroup: Boolean,
        text: String,
        targetPeers: List<PeerDevice>,
        replyToId: String? = null,
        replyPreview: String? = null
    ) {
        viewModelScope.launch {
            chatRepo.sendTextMessage(
                threadId = threadId,
                isGroup = isGroup,
                text = text,
                targetPeers = targetPeers,
                replyToId = replyToId,
                replyPreview = replyPreview
            )
        }
    }

    fun sendChatMediaUri(
        threadId: String,
        isGroup: Boolean,
        uri: Uri,
        caption: String,
        targetPeers: List<PeerDevice>,
        forcedMediaType: String? = null
    ) {
        viewModelScope.launch {
            chatRepo.sendMediaFromUri(
                threadId = threadId,
                isGroup = isGroup,
                uri = uri,
                caption = caption,
                targetPeers = targetPeers,
                forcedMediaType = forcedMediaType
            )
        }
    }

    fun sendVoiceNote(
        threadId: String,
        isGroup: Boolean,
        audioFile: File,
        targetPeers: List<PeerDevice>
    ) {
        viewModelScope.launch {
            chatRepo.sendVoiceNoteFile(
                threadId = threadId,
                isGroup = isGroup,
                audioFile = audioFile,
                targetPeers = targetPeers
            )
        }
    }

    fun toggleMessageReaction(messageId: String, emoji: String, targetPeers: List<PeerDevice>) {
        viewModelScope.launch { chatRepo.toggleReaction(messageId, emoji, targetPeers) }
    }

    fun removeMessageMedia(messageId: String, notifyPeers: List<PeerDevice> = emptyList()) {
        viewModelScope.launch { chatRepo.removeMediaFromMessage(messageId, notifyPeers) }
    }

    fun saveMessageMediaToGallery(messageId: String) {
        viewModelScope.launch { chatRepo.saveMessageMediaToGallery(messageId) }
    }

    fun saveMessageMediaToUri(messageId: String, destUri: Uri) {
        viewModelScope.launch { chatRepo.saveMessageMediaToSafUri(messageId, destUri) }
    }

    fun downloadRemoteMediaToDownloads(messageId: String) {
        viewModelScope.launch { chatRepo.downloadRemoteMediaToDownloads(messageId, peers.value) }
    }

    fun downloadRemoteMediaToUri(messageId: String, destUri: Uri) {
        viewModelScope.launch { chatRepo.downloadRemoteMediaToUri(messageId, destUri, peers.value) }
    }

    fun cancelMediaDownload(messageId: String) {
        chatRepo.cancelMediaDownload(messageId)
    }

    fun openMessageMedia(pathOrUri: String, mimeType: String?) {
        val ok = MediaExportHelper.openWithSystemViewer(getApplication(), pathOrUri, mimeType)
        if (!ok) {
            chatRepo.emitOpenMediaFailed()
        }
    }

    fun clearThreadMedia(threadId: String) {
        viewModelScope.launch { chatRepo.clearThreadMedia(threadId) }
    }

    fun clearAllChatMedia() {
        viewModelScope.launch { chatRepo.clearAllMediaOnly() }
    }

    fun clearAllChats() {
        viewModelScope.launch { chatRepo.clearAllChats() }
    }

    fun deleteChatGroup(groupId: String) {
        viewModelScope.launch { chatRepo.deleteGroup(groupId) }
    }

    fun clearCallLogs() {
        viewModelScope.launch { chatRepo.clearCallLogs() }
    }

    fun refreshStorageStats() {
        viewModelScope.launch { chatRepo.runRetentionAndCapMaintenance() }
    }

    fun findBabyStations(list: List<PeerDevice>): List<PeerDevice> {
        return list.filter { it.role == DeviceRole.BABY_STATION }
    }

    fun exitApp() {
        coordinator.shutdownApp()
    }
}
