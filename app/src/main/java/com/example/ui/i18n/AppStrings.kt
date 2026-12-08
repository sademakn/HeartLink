package com.example.ui.i18n

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import com.example.core.model.AppLanguage

@Immutable
interface AppStrings {
    val isRtl: Boolean
    val appName: String
    val tabIntercom: String
    val tabBabyMonitor: String
    val tabStationSetup: String
    val lanOnlyBadge: String
    val localIpLabel: String
    val webLinkBtn: String
    val manualIpBtn: String
    val tvModeBtn: String
    val scanLanDesc: String
    val settingsTitle: String
    val exitBtn: String
    val savedDevicesTitle: String
    val nearbyDevicesTitle: String
    val noSavedDevicesTitle: String
    val noSavedDevicesSub: String
    val scanningLanTitle: String
    val scanningLanSub: String
    val online: String
    val offline: String
    val videoBtn: String
    val audioBtn: String
    val monitorNurseryBtn: String
    val saveBtn: String
    val renameBtn: String
    val removeBtn: String
    val cancelBtn: String
    val closeBtn: String
    val permissionsTitle: String
    val permissionsBody: String
    val grantPermissionsBtn: String
    val manualIpTitle: String
    val manualIpHint: String
    val ipv4Label: String
    val nicknameOptionalLabel: String
    val verifyAddBtn: String
    val pingingBtn: String
    val editNicknameTitle: String
    val nicknameLabel: String
    val exitConfirmTitle: String
    val exitConfirmBody: String
    val exitConfirmBtn: String
    val webLinkDialogTitle: String
    val webLinkDialogBody: String
    val copyLinkBtn: String
    val copiedToast: String
    val browserConnected: String
    val waitingForBrowser: String
    val parentMonitorTitle: String
    val parentMonitorSub: String
    val availableStationsTitle: String
    val noStationsTitle: String
    val noStationsSub: String
    val armedStationLabel: String
    val lanPeerLabel: String
    val watchSootheBtn: String
    val watchAlertsOn: String
    val watchAlertsOff: String
    val watchAlertsOnSub: String
    val watchAlertsOffSub: String
    val alertLogTitle: String
    val clearBtn: String
    val noAlertsText: String
    val stationArmedTitle: String
    val stationSetupTitle: String
    val stationSetupSub: String
    val armStationBtn: String
    val disarmStationBtn: String
    val blackoutBtn: String
    val babyWebLinkTitle: String
    val babyWebLinkSub: String
    val telemetryTitle: String
    val motionActivityLabel: String
    val detectionSettingsTitle: String
    val motionSensitivityLabel: String
    val sensLow: String
    val sensMedium: String
    val sensHigh: String
    val soundTriggerLabel: String
    val cryAiTitle: String
    val cryAiSub: String
    val lowLightTitle: String
    val lowLightSub: String
    val cooldownLabel: String
    val alarmOverrideTitle: String
    val alarmOverrideSub: String
    val batteryTitle: String
    val batterySub: String
    val allowBtn: String
    val blackoutTitle: String
    val blackoutHint: String
    val ringingLan: String
    val incomingVideo: String
    val incomingAudio: String
    val connectingWebRtc: String
    val tapForFullscreen: String
    val micMutedNursery: String
    val speakingToBaby: String
    val holdToTalk: String
    val talkingNow: String
    val muteLabel: String
    val micLabel: String
    val cameraLabel: String
    val flipLabel: String
    val speakerLabel: String
    val earpieceLabel: String
    val tvViewLabel: String
    val endLabel: String
    val declineBtn: String
    val answerBtn: String
    val tvCastTitle: String
    val tvCastBody: String
    val keepCastingBtn: String
    val stopTvCastBtn: String
    val tvReceiverTitle: String
    val tvReceiverSub: String
    val exitTvModeBtn: String
    val languageLabel: String
    val themeLabel: String
    val defaultQualityLabel: String
    val deviceIdentityLabel: String
    val videoFxLabel: String
    val fxNatural: String
    val fxNightVision: String
    val fxWarmStudio: String
    val fxPrivacyBlur: String
    val snapshotBtn: String
    val snapshotSavedToast: String
    val cribRoiTitle: String
    val cribRoiSub: String
    val lullabyTitle: String
    val lullabyOff: String
    val lullabyPinkNoise: String
    val lullabyHeartbeat: String
    val autoLullabyTitle: String
    val autoLullabySub: String
    val roomLightLabel: String
    val ambientDark: String
    val ambientDim: String
    val ambientLit: String
    val visionRadarTitle: String
    val acousticSpectrumLabel: String
    val insightsTitle: String
    val insightsAllQuiet: String
    val webLinkSslHint: String
    // Group calls, screen sharing & WhatsApp/Telegram call features
    val tabChats: String
    val groupCallBtn: String
    val startGroupCallTitle: String
    val groupNameHint: String
    val selectMembersPrompt: String
    val joinCallBtn: String
    val liveGroupCallsTitle: String
    val participantsLabel: String
    val addPersonLabel: String
    val incomingGroupCall: String
    val callTypeVideo: String
    val callTypeVoice: String
    val noOnlinePeersHint: String
    val shareScreenLabel: String
    val stopSharingLabel: String
    val sharingScreenBanner: String
    val raiseHandLabel: String
    val handRaisedLabel: String
    val reactionsLabel: String
    val inCallChatLabel: String
    val inCallChatPlaceholder: String
    val sendBtn: String
    val pinHint: String
    val screenSharingBadge: String
    // Direct & group LAN chat + removable media + 1 month / 2 GB storage limits
    val chatsTabConversations: String
    val chatsTabCalls: String
    val newGroupBtn: String
    val createGroupTitle: String
    val directChatBadge: String
    val groupChatBadge: String
    val messagePlaceholder: String
    val replyingToLabel: String
    val storageWarningTitle: String
    val storageWarningBody: String
    val mediaRemovedNotice: String
    val mediaStorageLimitBlocked: String
    val removeMediaBtn: String
    val clearThreadMediaBtn: String
    val clearAllMediaBtn: String
    val clearChatHistoryBtn: String
    val storageManagerTitle: String
    val storageUsedLabel: String
    val autoDeleteLabel: String
    val voiceNoteHoldHint: String
    val recordingVoiceLabel: String
    val photoVideoBtn: String
    val noChatsTitle: String
    val noChatsSub: String
    val noCallLogsText: String
    val missedCallLabel: String
    val outgoingCallLabel: String
    val incomingCallLabel: String
    val videoAttachmentLabel: String
    val audioAttachmentLabel: String
    val fileAttachmentLabel: String
    val playVoiceLabel: String
    val stopVoiceLabel: String
    val deleteGroupBtn: String
    val chatRetentionCleanedToast: String
    // LAN Security & Hotspot / Multi-Router Connectivity
    val securityTitle: String
    val securityPasscodeLabel: String
    val securityPasscodeHint: String
    val securityOpenModeStatus: String
    val securityPinProtectedStatus: String
    val rotateWebTokenBtn: String
    val tokenRotatedToast: String
    val hotspotModeBadge: String
    val copyConnectLinkBtn: String
    val connectLinkCopiedToast: String
    val manualIpMultiRouterHint: String
    val tapForDetailsLabel: String
    // Gallery export, unlimited LAN transfers, and expanded emojis
    val saveToGalleryBtn: String
    val saveToFilesBtn: String
    val openFileBtn: String
    val downloadToDeviceBtn: String
    val savedToGalleryToast: String
    val savedToFilesToast: String
    val saveMediaFailedToast: String
    val openMediaFailedToast: String
    val attachFileBtn: String
    val moreEmojisDesc: String
    val emojiPickerTitle: String
    val highSpeedReadyHint: String
    // Picture-in-Picture & Resizable Call Windows
    val minimizePipLabel: String
    val halfPageModeLabel: String
    val fullscreenModeLabel: String
    val miniPipModeLabel: String
    val hideCallViewLabel: String
    val showCallViewLabel: String
    val callActivePillPrefix: String
    val systemPipBtnLabel: String
    // Local Wi-Fi HTTP File Hosting Server
    val httpFileShareBtn: String
    val httpFileShareTitle: String
    val httpFileShareSub: String
    val pickFilesToHostBtn: String
    val pickFolderToHostBtn: String
    val stopAllFileShareBtn: String
    val noHostedFilesHint: String
    val hostedFilesHubLinkLabel: String
    val filesHostedBadge: String
    val downloadsCountLabel: String
    // Category section headers for visual clarity
    val sectionQuickActions: String
    val sectionGroupChats: String
    val sectionDirectChats: String
    val sectionIdentityAppearance: String
    val sectionCallAndTv: String
    val sectionLocalStorage: String
    val sectionLanSecurity: String
    val sectionNurseryOverview: String
    // Message Copy & Share
    val copyBtn: String
    val shareBtn: String
    val messageCopiedToast: String
    // HyperOS / Background Call Reliability & Baby Dual Camera
    val callReliabilityTitle: String
    val callReliabilityBody: String
    val allowFullScreenCallBtn: String
    val allowBatteryUnrestrictedBtn: String
    val xiaomiAutostartBtn: String
    val xiaomiPopupsBtn: String
    val permissionsAllReadyBadge: String
    val dismissBtn: String
    val babyBackCameraLabel: String
    val babyFrontCameraLabel: String
    val testCameraBtn: String
    val stopCameraTestBtn: String
    val switchCameraBtn: String
}

object StringsEn : AppStrings {
    override val isRtl = false
    override val appName = "HearthLink"
    override val tabIntercom = "Intercom"
    override val tabBabyMonitor = "Baby Monitor"
    override val tabStationSetup = "Station"
    override val lanOnlyBadge = "LOCAL WI-FI ONLY"
    override val localIpLabel = "Local IP"
    override val webLinkBtn = "Web / iOS Link"
    override val manualIpBtn = "Manual IP"
    override val tvModeBtn = "TV Mode"
    override val scanLanDesc = "Scan LAN"
    override val settingsTitle = "Settings"
    override val exitBtn = "Exit"
    override val savedDevicesTitle = "Saved Family Devices"
    override val nearbyDevicesTitle = "Nearby on Home Wi-Fi"
    override val noSavedDevicesTitle = "No saved devices yet"
    override val noSavedDevicesSub = "Discovered devices appear below. Save frequent rooms or add a manual IP."
    override val scanningLanTitle = "Scanning _homeintercom._tcp. on LAN"
    override val scanningLanSub = "Open HearthLink on another Android device, or share the Web / iOS Link for laptops and iPhones."
    override val online = "Online"
    override val offline = "Offline"
    override val videoBtn = "Video"
    override val audioBtn = "Audio"
    override val monitorNurseryBtn = "Monitor Nursery"
    override val saveBtn = "Save"
    override val renameBtn = "Rename"
    override val removeBtn = "Remove"
    override val cancelBtn = "Cancel"
    override val closeBtn = "Close"
    override val permissionsTitle = "Camera, Mic & Alert Permissions Needed"
    override val permissionsBody = "Required for local P2P video calls, baby cry detection, and incoming call alerts."
    override val grantPermissionsBtn = "Grant Permissions"
    override val manualIpTitle = "Manual LAN IP Connect"
    override val manualIpHint = "Use this if your Wi-Fi router blocks mDNS discovery."
    override val ipv4Label = "Device IPv4 Address"
    override val nicknameOptionalLabel = "Nickname (Optional)"
    override val verifyAddBtn = "Verify & Add"
    override val pingingBtn = "Pinging..."
    override val editNicknameTitle = "Device Nickname"
    override val nicknameLabel = "Nickname"
    override val exitConfirmTitle = "Exit HearthLink?"
    override val exitConfirmBody = "Stops all calls, baby station monitoring, local web links, and background services."
    override val exitConfirmBtn = "Exit App"
    override val webLinkDialogTitle = "Browser Call Link (iPhone / Laptop)"
    override val webLinkDialogBody = "Open this local Wi-Fi link on any phone or computer browser with no app required. Guests can share camera/mic, choose audio-only, watch one-way, or decline."
    override val copyLinkBtn = "Copy Link"
    override val copiedToast = "Link copied"
    override val browserConnected = "Browser Guest Connected"
    override val waitingForBrowser = "Waiting for guest to open link..."
    override val parentMonitorTitle = "Parent Nursery Monitor"
    override val parentMonitorSub = "Enable Watch Alerts only on phones that should ring for baby cry or motion events."
    override val availableStationsTitle = "Available Baby Stations"
    override val noStationsTitle = "No Baby Station Armed on LAN"
    override val noStationsSub = "Open HearthLink on a nursery phone, switch to Station, and tap Arm Station."
    override val armedStationLabel = "Armed Station"
    override val lanPeerLabel = "LAN Peer"
    override val watchSootheBtn = "Watch & Soothe"
    override val watchAlertsOn = "Watch Alerts Enabled"
    override val watchAlertsOff = "Watch Alerts Off"
    override val watchAlertsOnSub = "This phone will ring on cry & motion alerts"
    override val watchAlertsOffSub = "This phone will NOT receive nursery alarms"
    override val alertLogTitle = "Nursery Alert Log"
    override val clearBtn = "Clear"
    override val noAlertsText = "No cry or motion events recorded yet."
    override val stationArmedTitle = "Baby Station Armed"
    override val stationSetupTitle = "Baby Station Mode"
    override val stationSetupSub = "Place near the crib plugged in. Alerts fire only to opted-in parent phones & web viewers."
    override val armStationBtn = "Arm Station"
    override val disarmStationBtn = "Disarm"
    override val blackoutBtn = "Blackout"
    override val babyWebLinkTitle = "Nursery Web Monitor Link"
    override val babyWebLinkSub = "Open on iPhone, iPad, or laptop browser to watch, listen, and talk to baby without installing an app."
    override val telemetryTitle = "Live Nursery Telemetry"
    override val motionActivityLabel = "Motion Activity"
    override val detectionSettingsTitle = "Detection & Night Settings"
    override val motionSensitivityLabel = "Motion Sensitivity"
    override val sensLow = "Low"
    override val sensMedium = "Medium"
    override val sensHigh = "High"
    override val soundTriggerLabel = "Sound Trigger Level"
    override val cryAiTitle = "On-Device Baby Cry AI"
    override val cryAiSub = "Offline YAMNet model classifies infant crying"
    override val lowLightTitle = "Low-Light Camera Boost"
    override val lowLightSub = "Raises exposure gently without flash"
    override val cooldownLabel = "Alert Cooldown"
    override val alarmOverrideTitle = "Urgent Alarm Override"
    override val alarmOverrideSub = "Wake parent screen on cry alerts"
    override val batteryTitle = "Keep Station Awake Overnight"
    override val batterySub = "Exempt HearthLink from battery optimization."
    override val allowBtn = "Allow"
    override val blackoutTitle = "Baby Station Armed • Blackout Active"
    override val blackoutHint = "Long-press anywhere (or press Back) to wake screen"
    override val ringingLan = "Ringing on LAN"
    override val incomingVideo = "Incoming LAN Video Call"
    override val incomingAudio = "Incoming LAN Audio Call"
    override val connectingWebRtc = "Establishing P2P WebRTC stream..."
    override val tapForFullscreen = "Tap video for fullscreen"
    override val micMutedNursery = "Mic Muted by Default (Nursery Quiet)"
    override val speakingToBaby = "Speaking to Baby Station"
    override val holdToTalk = "Hold to Talk"
    override val talkingNow = "Talking..."
    override val muteLabel = "Muted"
    override val micLabel = "Mic"
    override val cameraLabel = "Camera"
    override val flipLabel = "Flip"
    override val speakerLabel = "Speaker"
    override val earpieceLabel = "Earpiece"
    override val tvViewLabel = "TV View"
    override val endLabel = "End"
    override val declineBtn = "Decline"
    override val answerBtn = "Answer"
    override val tvCastTitle = "Smart TV Video Mirroring"
    override val tvCastBody = "Open this URL in any Smart TV browser. Video plays fullscreen on TV while microphone & audio stay on your phone."
    override val keepCastingBtn = "Keep Casting"
    override val stopTvCastBtn = "Stop TV Cast"
    override val tvReceiverTitle = "HearthLink TV Receiver"
    override val tvReceiverSub = "Waiting for incoming family video calls on local Wi-Fi.\nAuto-answers fullscreen with TV audio muted."
    override val exitTvModeBtn = "Exit TV Mode"
    override val languageLabel = "Language / زبان"
    override val themeLabel = "Appearance"
    override val defaultQualityLabel = "Default Video Quality"
    override val deviceIdentityLabel = "Device Name"
    override val videoFxLabel = "Video FX"
    override val fxNatural = "Natural"
    override val fxNightVision = "Night Boost"
    override val fxWarmStudio = "Warm"
    override val fxPrivacyBlur = "Privacy Blur"
    override val snapshotBtn = "Snap"
    override val snapshotSavedToast = "Snapshot saved to Pictures/HearthLink"
    override val cribRoiTitle = "Crib-Center ROI Focus"
    override val cribRoiSub = "Weights crib zone higher & ignores room doors"
    override val lullabyTitle = "Soothing Sound Synthesizer"
    override val lullabyOff = "Off"
    override val lullabyPinkNoise = "Pink Rain"
    override val lullabyHeartbeat = "Heartbeat"
    override val autoLullabyTitle = "Auto-Soothe on Cry AI"
    override val autoLullabySub = "Plays gentle Pink Rain automatically if crying is detected"
    override val roomLightLabel = "Room Light"
    override val ambientDark = "Dark (Auto Boost)"
    override val ambientDim = "Dim"
    override val ambientLit = "Bright"
    override val visionRadarTitle = "4x4 Vision Motion Radar"
    override val acousticSpectrumLabel = "ML Acoustic Spectrum"
    override val insightsTitle = "Nursery Activity Pulse"
    override val insightsAllQuiet = "Nursery calm • No recent cries or motion spikes"
    override val webLinkSslHint = "On first browser visit: tap Advanced → Proceed (100% private local Wi-Fi)."
    override val tabChats = "Chats"
    override val groupCallBtn = "Group Call"
    override val startGroupCallTitle = "Start Group Call"
    override val groupNameHint = "Group / Call Name (Optional)"
    override val selectMembersPrompt = "Select online Wi-Fi devices"
    override val joinCallBtn = "Join Call"
    override val liveGroupCallsTitle = "Live Group Calls on Wi-Fi"
    override val participantsLabel = "Participants"
    override val addPersonLabel = "Add Person"
    override val incomingGroupCall = "Incoming Group Call"
    override val callTypeVideo = "Video Call"
    override val callTypeVoice = "Voice Call"
    override val noOnlinePeersHint = "Discover peers on Home Wi-Fi first to start a group call or chat."
    override val shareScreenLabel = "Share Screen"
    override val stopSharingLabel = "Stop Share"
    override val sharingScreenBanner = "Sharing your screen on LAN"
    override val raiseHandLabel = "Raise Hand"
    override val handRaisedLabel = "Hand Up"
    override val reactionsLabel = "React"
    override val inCallChatLabel = "In-Call Chat"
    override val inCallChatPlaceholder = "Message participants..."
    override val sendBtn = "Send"
    override val pinHint = "Tap any tile to spotlight"
    override val screenSharingBadge = "Screen"
    override val chatsTabConversations = "Messages"
    override val chatsTabCalls = "Call History"
    override val newGroupBtn = "New Group"
    override val createGroupTitle = "Create LAN Chat Group"
    override val directChatBadge = "Direct"
    override val groupChatBadge = "Group"
    override val messagePlaceholder = "Message on local Wi-Fi..."
    override val replyingToLabel = "Replying to"
    override val storageWarningTitle = "Temporary Local Media Notice"
    override val storageWarningBody = "Media is NOT stored permanently in HearthLink to save phone space. Attachments can be removed anytime, chat history auto-clears after 1 month (30 days), and a 2.00 GB local storage cap is enforced."
    override val mediaRemovedNotice = "Media removed to free phone space (text kept)"
    override val mediaStorageLimitBlocked = "Internal 2.00 GB cache reached. Free old media or send >64 MB files for direct stream."
    override val removeMediaBtn = "Remove Media"
    override val clearThreadMediaBtn = "Free Chat Media"
    override val clearAllMediaBtn = "Remove All Media"
    override val clearChatHistoryBtn = "Clear All History"
    override val storageManagerTitle = "Local Chat Storage & Auto-Clean"
    override val storageUsedLabel = "Local Storage Used"
    override val autoDeleteLabel = "Auto-delete chat history after"
    override val voiceNoteHoldHint = "Tap mic to record voice note"
    override val recordingVoiceLabel = "Recording voice... Tap stop to send"
    override val photoVideoBtn = "Photo / Video"
    override val noChatsTitle = "No LAN conversations yet"
    override val noChatsSub = "Create a family group or tap any nearby device below to start chatting offline."
    override val noCallLogsText = "No recent 1:1 or group calls logged yet."
    override val missedCallLabel = "Missed"
    override val outgoingCallLabel = "Outgoing"
    override val incomingCallLabel = "Incoming"
    override val videoAttachmentLabel = "Video Clip"
    override val audioAttachmentLabel = "Voice Note"
    override val fileAttachmentLabel = "Attachment"
    override val playVoiceLabel = "Play Voice"
    override val stopVoiceLabel = "Stop"
    override val deleteGroupBtn = "Delete Group"
    override val chatRetentionCleanedToast = "Auto-cleaned expired chats to stay under 30d / 2 GB limit"
    override val securityTitle = "LAN Security & Access Token"
    override val securityPasscodeLabel = "Shared Network Passcode / PIN (Optional)"
    override val securityPasscodeHint = "Leave blank for open Wi-Fi, or enter a shared PIN so only devices with the same PIN can signal or chat."
    override val securityOpenModeStatus = "Signed LAN Mode (HMAC Active)"
    override val securityPinProtectedStatus = "PIN-Locked Encrypted Signaling"
    override val rotateWebTokenBtn = "Rotate Web Link Token"
    override val tokenRotatedToast = "Web link token rotated — old browser links invalidated"
    override val hotspotModeBadge = "Hotspot / AP"
    override val copyConnectLinkBtn = "Copy Direct Link"
    override val connectLinkCopiedToast = "Direct link copied"
    override val manualIpMultiRouterHint = "Enter IP (e.g. 192.168.43.1), IP:port, or paste an http://.../connect or hearthlink://connect link."
    override val tapForDetailsLabel = "Details"
    override val saveToGalleryBtn = "Save to Gallery"
    override val saveToFilesBtn = "Save As..."
    override val openFileBtn = "Open"
    override val downloadToDeviceBtn = "Download"
    override val savedToGalleryToast = "Saved to Gallery / Downloads"
    override val savedToFilesToast = "Saved to chosen location"
    override val saveMediaFailedToast = "Could not save file"
    override val openMediaFailedToast = "No app found to open this file"
    override val attachFileBtn = "File / Movie / Audio"
    override val moreEmojisDesc = "More emojis"
    override val emojiPickerTitle = "Choose Reaction"
    override val highSpeedReadyHint = "High-speed Wi-Fi direct transfer"
    override val minimizePipLabel = "Minimize / PiP"
    override val halfPageModeLabel = "Half View"
    override val fullscreenModeLabel = "Fullscreen"
    override val miniPipModeLabel = "Floating PiP"
    override val hideCallViewLabel = "Hide"
    override val showCallViewLabel = "Show Call"
    override val callActivePillPrefix = "In Call"
    override val systemPipBtnLabel = "Pop Out App"
    override val httpFileShareBtn = "Wi-Fi File Server"
    override val httpFileShareTitle = "Wi-Fi HTTP File & Media Server"
    override val httpFileShareSub = "Select any files or folders to host instant HTTP download & streaming links on your home or building Wi-Fi—works on any browser, VLC, laptop, or iPhone."
    override val pickFilesToHostBtn = "Add Files"
    override val pickFolderToHostBtn = "Add Folder"
    override val stopAllFileShareBtn = "Clear All"
    override val noHostedFilesHint = "No files hosted yet. Add movies, documents, APKs, or folders above to share instantly via HTTP link & QR."
    override val hostedFilesHubLinkLabel = "Wi-Fi File Portal (All Files)"
    override val filesHostedBadge = "files hosted"
    override val downloadsCountLabel = "downloads"
    override val sectionQuickActions = "Quick Actions & Sharing"
    override val sectionGroupChats = "Family & Work Groups"
    override val sectionDirectChats = "Direct Messages"
    override val sectionIdentityAppearance = "Identity & Appearance"
    override val sectionCallAndTv = "Call Quality & TV"
    override val sectionLocalStorage = "Storage & Cleanup"
    override val sectionLanSecurity = "LAN Security & Privacy"
    override val sectionNurseryOverview = "Nursery Overview"
    override val copyBtn = "Copy"
    override val shareBtn = "Share"
    override val messageCopiedToast = "Message copied"
    override val callReliabilityTitle = "Background Calls & HyperOS Setup"
    override val callReliabilityBody = "On Xiaomi/POCO HyperOS, allow Notifications, Unrestricted Battery, Autostart, and Background Pop-ups so calls ring reliably both ways."
    override val allowFullScreenCallBtn = "Call Alerts"
    override val allowBatteryUnrestrictedBtn = "No Battery Limit"
    override val xiaomiAutostartBtn = "Autostart"
    override val xiaomiPopupsBtn = "Bg Pop-ups"
    override val permissionsAllReadyBadge = "Call Ready"
    override val dismissBtn = "Hide"
    override val babyBackCameraLabel = "Back Cam"
    override val babyFrontCameraLabel = "Front Cam"
    override val testCameraBtn = "Test Camera"
    override val stopCameraTestBtn = "Stop Preview"
    override val switchCameraBtn = "Flip Cam"
}

object StringsFa : AppStrings {
    override val isRtl = true
    override val appName = "HearthLink"
    override val tabIntercom = "اینترکام"
    override val tabBabyMonitor = "بیبی‌مانیتور"
    override val tabStationSetup = "ایستگاه کودک"
    override val lanOnlyBadge = "فقط شبکه محلی وای‌فای"
    override val localIpLabel = "آی‌پی محلی"
    override val webLinkBtn = "لینک وب / آیفون"
    override val manualIpBtn = "آی‌پی دستی"
    override val tvModeBtn = "حالت تلویزیون"
    override val scanLanDesc = "جستجوی شبکه"
    override val settingsTitle = "تنظیمات"
    override val exitBtn = "خروج"
    override val savedDevicesTitle = "دستگاه‌های ذخیره‌شده خانواده"
    override val nearbyDevicesTitle = "دستگاه‌های نزدیک در وای‌فای"
    override val noSavedDevicesTitle = "هنوز دستگاهی ذخیره نشده"
    override val noSavedDevicesSub = "دستگاه‌های روی وای‌فای اینجا نمایش داده می‌شوند. می‌توانید ذخیره کنید یا آی‌پی دستی بزنید."
    override val scanningLanTitle = "در حال جستجو در شبکه محلی..."
    override val scanningLanSub = "برنامه را روی گوشی اندرویدی دیگر باز کنید یا لینک وب را برای آیفون و لپ‌تاپ بفرستید."
    override val online = "آنلاین"
    override val offline = "آفلاین"
    override val videoBtn = "ویدیو"
    override val audioBtn = "صوتی"
    override val monitorNurseryBtn = "مشاهده اتاق کودک"
    override val saveBtn = "ذخیره"
    override val renameBtn = "تغییر نام"
    override val removeBtn = "حذف"
    override val cancelBtn = "انصراف"
    override val closeBtn = "بستن"
    override val permissionsTitle = "نیاز به دسترسی دوربین، میکروفون و اعلان"
    override val permissionsBody = "برای تماس تصویری محلی، تشخیص گریه کودک و زنگ تماس‌های ورودی لازم است."
    override val grantPermissionsBtn = "اعطای دسترسی‌ها"
    override val manualIpTitle = "اتصال دستی با آی‌پی"
    override val manualIpHint = "اگر مودم شما mDNS را مسدود کرده از این بخش استفاده کنید."
    override val ipv4Label = "آدرس IPv4 دستگاه"
    override val nicknameOptionalLabel = "نام مستعار (اختیاری)"
    override val verifyAddBtn = "بررسی و افزودن"
    override val pingingBtn = "در حال بررسی..."
    override val editNicknameTitle = "نام این دستگاه"
    override val nicknameLabel = "نام نمایشی"
    override val exitConfirmTitle = "خروج کامل از برنامه؟"
    override val exitConfirmBody = "تمام تماس‌ها، پایش اتاق کودک، لینک‌های وب و سرویس پس‌زمینه به‌طور کامل متوقف می‌شوند."
    override val exitConfirmBtn = "خروج کامل"
    override val webLinkDialogTitle = "لینک تماس تحت وب (آیفون / لپ‌تاپ)"
    override val webLinkDialogBody = "این لینک داخلی را در مرورگر آیفون، آیپد یا لپ‌تاپ باز کنید. مهمان می‌تواند دوربین دلخواه را روشن کند، فقط صوتی شود، یک‌طرفه تماشا کند یا تماس را رد کند."
    override val copyLinkBtn = "کپی لینک"
    override val copiedToast = "لینک کپی شد"
    override val browserConnected = "کاربر مرورگر متصل شد"
    override val waitingForBrowser = "در انتظار باز کردن لینک توسط دستگاه دیگر..."
    override val parentMonitorTitle = "مانیتورینگ والدین"
    override val parentMonitorSub = "گزینه «دریافت هشدار» را فقط روی گوشی‌هایی روشن کنید که باید صدای گریه یا حرکت به آن‌ها اعلام شود."
    override val availableStationsTitle = "ایستگاه‌های کودک فعال"
    override val noStationsTitle = "هیچ ایستگاه کودکی در شبکه فعال نیست"
    override val noStationsSub = "روی گوشی داخل اتاق کودک به تب «ایستگاه کودک» بروید و دکمه فعال‌سازی را بزنید."
    override val armedStationLabel = "ایستگاه فعال"
    override val lanPeerLabel = "دستگاه شبکه"
    override val watchSootheBtn = "مشاهده و گفتگو"
    override val watchAlertsOn = "دریافت هشدار روشن است"
    override val watchAlertsOff = "دریافت هشدار خاموش است"
    override val watchAlertsOnSub = "هشدار گریه و حرکت به این گوشی ارسال می‌شود"
    override val watchAlertsOffSub = "هیچ هشداری روی این گوشی زنگ نمی‌خورد"
    override val alertLogTitle = "تاریخچه هشدارهای اتاق کودک"
    override val clearBtn = "پاک کردن"
    override val noAlertsText = "هنوز هشدار گریه یا حرکتی ثبت نشده است."
    override val stationArmedTitle = "ایستگاه کودک فعال است"
    override val stationSetupTitle = "تنظیم به‌عنوان ایستگاه کودک"
    override val stationSetupSub = "گوشی را کنار تخت کودک قرار دهید. هشدارها فقط برای والدین تاییدشده و لینک وب ارسال می‌شود."
    override val armStationBtn = "فعال‌سازی ایستگاه"
    override val disarmStationBtn = "توقف ایستگاه"
    override val blackoutBtn = "صفحه سیاه"
    override val babyWebLinkTitle = "لینک وب مانیتور کودک"
    override val babyWebLinkSub = "بدون نیاز به نصب اپ! این لینک را در آیفون یا لپ‌تاپ باز کنید تا تصویر و صدای اتاق را ببینید و صحبت کنید."
    override val telemetryTitle = "وضعیت زنده اتاق کودک"
    override val motionActivityLabel = "میزان حرکت"
    override val detectionSettingsTitle = "تنظیمات تشخیص و شب"
    override val motionSensitivityLabel = "حساسیت تشخیص حرکت"
    override val sensLow = "کم"
    override val sensMedium = "متوسط"
    override val sensHigh = "زیاد"
    override val soundTriggerLabel = "آستانه حساسیت صدا"
    override val cryAiTitle = "هوش مصنوعی تشخیص گریه"
    override val cryAiSub = "تشخیص آفلاین صدای گریه نوزاد با مدل YAMNet"
    override val lowLightTitle = "تقویت نور کم دوربین"
    override val lowLightSub = "افزایش ملایم نوردهی بدون روشن کردن فلش"
    override val cooldownLabel = "فاصله بین هشدارها"
    override val alarmOverrideTitle = "زنگ هشدار فوری"
    override val alarmOverrideSub = "روشن شدن صفحه والدین هنگام تشخیص گریه"
    override val batteryTitle = "بیدار ماندن گوشی در طول شب"
    override val batterySub = "معاف کردن برنامه از محدودیت باتری اندروید."
    override val allowBtn = "تایید"
    override val blackoutTitle = "ایستگاه کودک فعال • حالت صفحه سیاه"
    override val blackoutHint = "برای روشن شدن صفحه دستتان را نگه دارید (یا دکمه بازگشت بزنید)"
    override val ringingLan = "در حال زنگ خوردن در شبکه محلی"
    override val incomingVideo = "تماس تصویری ورودی در شبکه"
    override val incomingAudio = "تماس صوتی ورودی در شبکه"
    override val connectingWebRtc = "در حال برقراری ارتباط WebRTC..."
    override val tapForFullscreen = "برای تمام‌صفحه روی تصویر ضربه بزنید"
    override val micMutedNursery = "میکروفون به‌صورت پیش‌فرض بسته است"
    override val speakingToBaby = "در حال صحبت با اتاق کودک"
    override val holdToTalk = "نگه دارید و صحبت کنید"
    override val talkingNow = "در حال صحبت..."
    override val muteLabel = "بی‌صدا"
    override val micLabel = "میکروفون"
    override val cameraLabel = "دوربین"
    override val flipLabel = "چرخش"
    override val speakerLabel = "بلندگو"
    override val earpieceLabel = "گوشی"
    override val tvViewLabel = "نمایش در TV"
    override val endLabel = "قطع"
    override val declineBtn = "رد تماس"
    override val answerBtn = "پاسخ"
    override val tvCastTitle = "پخش تصویر روی تلویزیون هوشمند"
    override val tvCastBody = "این آدرس را در مرورگر تلویزیون باز کنید. تصویر تمام‌صفحه روی تلویزیون پخش می‌شود و صدا روی گوشی می‌ماند."
    override val keepCastingBtn = "ادامه پخش"
    override val stopTvCastBtn = "توقف پخش TV"
    override val tvReceiverTitle = "گیرنده تلویزیون HearthLink"
    override val tvReceiverSub = "آماده دریافت تماس‌های تصویری خانواده روی وای‌فای.\nتماس‌ها تمام‌صفحه و بی‌صدا روی تلویزیون پاسخ داده می‌شوند."
    override val exitTvModeBtn = "خروج از حالت TV"
    override val languageLabel = "زبان / Language"
    override val themeLabel = "ظاهر برنامه"
    override val defaultQualityLabel = "کیفیت پیش‌فرض تماس"
    override val deviceIdentityLabel = "نام دستگاه"
    override val videoFxLabel = "فیلتر تصویر"
    override val fxNatural = "طبیعی"
    override val fxNightVision = "دید در شب"
    override val fxWarmStudio = "گرم"
    override val fxPrivacyBlur = "تار حریم‌خصوصی"
    override val snapshotBtn = "عکسبرداری"
    override val snapshotSavedToast = "عکس در گالری HearthLink ذخیره شد"
    override val cribRoiTitle = "تمرکز هوشمند روی تخت (ROI)"
    override val cribRoiSub = "اولویت با مرکز تخت و نادیده گرفتن رفت‌وآمد اطراف"
    override val lullabyTitle = "پخش‌کننده صدای آرام‌بخش"
    override val lullabyOff = "خاموش"
    override val lullabyPinkNoise = "باران ملایم"
    override val lullabyHeartbeat = "ضربان قلب"
    override val autoLullabyTitle = "آرام‌سازی خودکار هنگام گریه"
    override val autoLullabySub = "پخش خودکار صدای باران ملایم به محض تشخیص گریه با هوش مصنوعی"
    override val roomLightLabel = "نور محیط"
    override val ambientDark = "تاریک (تقویت خودکار)"
    override val ambientDim = "کم‌نور"
    override val ambientLit = "روشن"
    override val visionRadarTitle = "رادار بینایی حرکت (۴×۴)"
    override val acousticSpectrumLabel = "طیف صوتی و تشخیص هوشمند"
    override val insightsTitle = "خلاصه وضعیت اتاق کودک"
    override val insightsAllQuiet = "اتاق آرام است • هیچ گریه یا حرکتی ثبت نشده"
    override val webLinkSslHint = "در اولین ورود در مرورگر، گزینه Advanced و سپس Proceed را بزنید (کاملاً آفلاین و امن)."
    override val tabChats = "گفتگوها"
    override val groupCallBtn = "تماس گروهی"
    override val startGroupCallTitle = "شروع تماس گروهی"
    override val groupNameHint = "نام گروه یا تماس (اختیاری)"
    override val selectMembersPrompt = "دستگاه‌های آنلاین وای‌فای را انتخاب کنید"
    override val joinCallBtn = "پیوستن"
    override val liveGroupCallsTitle = "تماس‌های گروهی فعال در شبکه"
    override val participantsLabel = "اعضا"
    override val addPersonLabel = "افزودن عضو"
    override val incomingGroupCall = "تماس گروهی ورودی"
    override val callTypeVideo = "تماس تصویری"
    override val callTypeVoice = "تماس صوتی"
    override val noOnlinePeersHint = "ابتدا دستگاهی روی وای‌فای پیدا شود تا تماس گروهی یا چت شروع کنید."
    override val shareScreenLabel = "اشتراک صفحه"
    override val stopSharingLabel = "توقف اشتراک"
    override val sharingScreenBanner = "در حال اشتراک‌گذاری صفحه نمایش شما"
    override val raiseHandLabel = "بالا بردن دست"
    override val handRaisedLabel = "دست بالا"
    override val reactionsLabel = "واکنش"
    override val inCallChatLabel = "چت حین تماس"
    override val inCallChatPlaceholder = "پیام به حاضران در تماس..."
    override val sendBtn = "ارسال"
    override val pinHint = "برای بزرگ‌نمایی روی تصویر هر نفر بزنید"
    override val screenSharingBadge = "صفحه‌نمایش"
    override val chatsTabConversations = "پیام‌ها"
    override val chatsTabCalls = "تاریخچه تماس"
    override val newGroupBtn = "گروه جدید"
    override val createGroupTitle = "ساخت گروه چت محلی"
    override val directChatBadge = "شخصی"
    override val groupChatBadge = "گروهی"
    override val messagePlaceholder = "پیام در شبکه محلی..."
    override val replyingToLabel = "در پاسخ به"
    override val storageWarningTitle = "هشدار نگهداری موقت فایل‌ها"
    override val storageWarningBody = "فایل‌ها و رسانه برای همیشه در این برنامه نگه داشته نمی‌شوند تا حافظه گوشی پر نشود. فایل‌ها قابل حذف هستند، تاریخچه چت پس از ۱ ماه (۳۰ روز) پاک می‌شود و سقف ۲ گیگابایت اعمال می‌گردد."
    override val mediaRemovedNotice = "فایل برای آزادسازی حافظه حذف شد (متن باقی ماند)"
    override val mediaStorageLimitBlocked = "سقف ۲ گیگابایت حافظه داخلی پر شده. فایل‌های قدیمی را حذف کنید یا فایل بالای ۶۴ مگابایت بفرستید."
    override val removeMediaBtn = "حذف فایل"
    override val clearThreadMediaBtn = "حذف فایل‌های این چت"
    override val clearAllMediaBtn = "حذف همه فایل‌ها"
    override val clearChatHistoryBtn = "پاک کردن کل تاریخچه"
    override val storageManagerTitle = "مدیریت حافظه چت و پاکسازی خودکار"
    override val storageUsedLabel = "فضای اشغال‌شده چت"
    override val autoDeleteLabel = "پاکسازی خودکار تاریخچه چت پس از"
    override val voiceNoteHoldHint = "برای ضبط پیام صوتی ضربه بزنید"
    override val recordingVoiceLabel = "در حال ضبط صدا... برای ارسال متوقف کنید"
    override val photoVideoBtn = "عکس / ویدیو"
    override val noChatsTitle = "هنوز گفتگویی شروع نشده است"
    override val noChatsSub = "یک گروه خانوادگی بسازید یا روی یکی از دستگاه‌های وای‌فای زیر برای چت آفلاین بزنید."
    override val noCallLogsText = "هنوز تماسی در تاریخچه ثبت نشده است."
    override val missedCallLabel = "بی‌پاسخ"
    override val outgoingCallLabel = "خروجی"
    override val incomingCallLabel = "ورودی"
    override val videoAttachmentLabel = "کلیپ ویدیویی"
    override val audioAttachmentLabel = "پیام صوتی"
    override val fileAttachmentLabel = "فایل پیوست"
    override val playVoiceLabel = "پخش صدا"
    override val stopVoiceLabel = "توقف"
    override val deleteGroupBtn = "حذف گروه"
    override val chatRetentionCleanedToast = "پیام‌های قدیمی‌تر از سقف ۳۰ روز / ۲ گیگابایت پاکسازی شدند"
    override val securityTitle = "امنیت شبکه محلی و توکن دسترسی"
    override val securityPasscodeLabel = "رمز مشترک شبکه / پین (اختیاری)"
    override val securityPasscodeHint = "برای وای‌فای خانگی خالی بگذارید؛ یا یک پین مشترک بگذارید تا فقط دستگاه‌های دارای همین پین متصل شوند."
    override val securityOpenModeStatus = "حالت امضاشده محلی (HMAC فعال)"
    override val securityPinProtectedStatus = "سیگنالینگ محافظت‌شده با پین مشترک"
    override val rotateWebTokenBtn = "تغییر توکن لینک وب"
    override val tokenRotatedToast = "توکن لینک وب تغییر کرد و لینک‌های قبلی باطل شدند"
    override val hotspotModeBadge = "هات‌اسپات / AP"
    override val copyConnectLinkBtn = "کپی لینک مستقیم"
    override val connectLinkCopiedToast = "لینک اتصال مستقیم کپی شد"
    override val manualIpMultiRouterHint = "آدرس IP (مثل 192.168.43.1)، IP:port یا لینک اتصال مستقیم (http یا hearthlink://connect) را وارد کنید."
    override val tapForDetailsLabel = "جزئیات"
    override val saveToGalleryBtn = "ذخیره در گالری"
    override val saveToFilesBtn = "ذخیره فایل..."
    override val openFileBtn = "باز کردن"
    override val downloadToDeviceBtn = "دانلود"
    override val savedToGalleryToast = "در گالری / دانلودها ذخیره شد"
    override val savedToFilesToast = "در مسیر انتخابی ذخیره شد"
    override val saveMediaFailedToast = "خطا در ذخیره فایل"
    override val openMediaFailedToast = "برنامه‌ای برای باز کردن این فایل پیدا نشد"
    override val attachFileBtn = "فایل / فیلم / صدا"
    override val moreEmojisDesc = "ایموجی‌های بیشتر"
    override val emojiPickerTitle = "انتخاب واکنش"
    override val highSpeedReadyHint = "آماده انتقال پرسرعت در وای‌فای"
    override val minimizePipLabel = "تصویر در تصویر"
    override val halfPageModeLabel = "نیم‌صفحه"
    override val fullscreenModeLabel = "تمام‌صفحه"
    override val miniPipModeLabel = "پنجره شناور"
    override val hideCallViewLabel = "پنهان"
    override val showCallViewLabel = "نمایش تماس"
    override val callActivePillPrefix = "در حال تماس"
    override val systemPipBtnLabel = "پنجره بیرونی"
    override val httpFileShareBtn = "سرور فایل HTTP"
    override val httpFileShareTitle = "سرور محلی فایل و فیلم (HTTP)"
    override val httpFileShareSub = "فایل‌ها یا پوشه‌ها را انتخاب کنید تا لینک مستقیم دانلود و پخش HTTP روی وای‌فای خانه یا ساختمان ساخته شود (برای همه گوشی‌ها، آیفون و لپ‌تاپ)."
    override val pickFilesToHostBtn = "افزودن فایل"
    override val pickFolderToHostBtn = "افزودن پوشه"
    override val stopAllFileShareBtn = "پاک کردن همه"
    override val noHostedFilesHint = "هنوز فایلی میزبانی نشده. فیلم، عکس، فایل یا پوشه اضافه کنید تا لینک و QR آماده شود."
    override val hostedFilesHubLinkLabel = "پورتال وب همه فایل‌ها"
    override val filesHostedBadge = "فایل آماده دانلود"
    override val downloadsCountLabel = "دانلود"
    override val sectionQuickActions = "ابزارهای سریع و اشتراک‌گذاری"
    override val sectionGroupChats = "گروه‌ها"
    override val sectionDirectChats = "گفتگوهای شخصی"
    override val sectionIdentityAppearance = "هویت و ظاهر برنامه"
    override val sectionCallAndTv = "کیفیت تماس و تلویزیون"
    override val sectionLocalStorage = "حافظه و پاکسازی"
    override val sectionLanSecurity = "امنیت و حریم شبکه"
    override val sectionNurseryOverview = "نمای کلی اتاق کودک"
    override val copyBtn = "کپی"
    override val shareBtn = "اشتراک‌گذاری"
    override val messageCopiedToast = "پیام کپی شد"
    override val callReliabilityTitle = "تنظیمات تماس و مجوزهای HyperOS / شیائومی"
    override val callReliabilityBody = "در گوشی‌های شیائومی و پوکو (HyperOS)، برای برقراری و زنگ خوردن مطمئن تماس‌ها، اعلان‌ها، باتری بدون محدودیت، شروع خودکار (Autostart) و پنجره بازشو در پس‌زمینه را فعال کنید."
    override val allowFullScreenCallBtn = "نمایش تمام‌صفحه تماس"
    override val allowBatteryUnrestrictedBtn = "باتری نامحدود"
    override val xiaomiAutostartBtn = "شروع خودکار (Autostart)"
    override val xiaomiPopupsBtn = "پنجره پس‌زمینه"
    override val permissionsAllReadyBadge = "آماده تماس"
    override val dismissBtn = "بستن"
    override val babyBackCameraLabel = "دوربین پشت"
    override val babyFrontCameraLabel = "دوربین جلو"
    override val testCameraBtn = "تست دوربین"
    override val stopCameraTestBtn = "توقف پیش‌نمایش"
    override val switchCameraBtn = "تعویض دوربین"
}

fun stringsFor(language: AppLanguage): AppStrings = when (language) {
    AppLanguage.EN -> StringsEn
    AppLanguage.FA -> StringsFa
}

val LocalAppStrings = staticCompositionLocalOf<AppStrings> { StringsEn }
