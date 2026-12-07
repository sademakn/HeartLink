package com.example.core.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.squareup.moshi.JsonClass

enum class DeviceRole {
    INTERCOM,
    BABY_STATION,
    TV_RECEIVER
}

enum class AppLanguage(val code: String, val nativeLabel: String) {
    EN("en", "English"),
    FA("fa", "فارسی")
}

enum class AppThemeMode(val labelEn: String, val labelFa: String) {
    SYSTEM("System", "سیستم"),
    DARK("Dark", "تیره"),
    LIGHT("Light", "روشن")
}

enum class BandwidthMode(
    val label: String,
    val width: Int,
    val height: Int,
    val fps: Int,
    val maxBitrateBps: Int
) {
    STANDARD_720P(
        label = "HD 720p",
        width = 1280,
        height = 720,
        fps = 24,
        maxBitrateBps = 1_500_000
    ),
    BALANCED_480P(
        label = "Balanced 480p",
        width = 640,
        height = 480,
        fps = 20,
        maxBitrateBps = 1_100_000
    ),
    LOW_BANDWIDTH_AUDIO_PRIORITY(
        label = "Low Bandwidth (Audio Priority)",
        width = 320,
        height = 240,
        fps = 12,
        maxBitrateBps = 180_000
    )
}

enum class AlertType {
    BABY_CRY,
    MOTION,
    SOUND_PEAK,
    COUGH_DETECTED,
    BABY_BABBLE
}

enum class VideoFilterMode {
    NATURAL,
    NIGHT_VISION,
    WARM_STUDIO,
    PRIVACY_BLUR
}

enum class LullabyMode {
    OFF,
    PINK_NOISE,
    HEARTBEAT_HUM
}

@Entity(tableName = "contacts")
data class ContactEntity(
    @PrimaryKey val deviceId: String,
    val nickname: String,
    val lastKnownIp: String,
    val port: Int = 8989,
    val role: String = DeviceRole.INTERCOM.name,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "alert_events")
data class AlertEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val stationId: String,
    val stationName: String,
    val alertType: String,
    val confidence: Float,
    val message: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "chat_groups")
data class ChatGroupEntity(
    @PrimaryKey val groupId: String,
    val name: String,
    val memberIdsCsv: String,
    val memberNamesCsv: String = "",
    val createdById: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey val id: String,
    val threadId: String, // peer deviceId for direct, or groupId for group chat
    val isGroup: Boolean,
    val senderId: String,
    val senderName: String,
    val text: String = "",
    val replyToId: String? = null,
    val replyPreview: String? = null,
    val mediaId: String? = null,
    val mediaType: String = "NONE", // NONE, IMAGE, VIDEO, AUDIO, FILE
    val mediaLocalPath: String? = null,
    val mediaFileName: String? = null,
    val mediaMimeType: String? = null,
    val mediaSizeBytes: Long = 0L,
    val mediaStatus: String = "NONE", // NONE, READY, AVAILABLE_REMOTE, DOWNLOADING, REMOVED_BY_USER, REMOVED_EXPIRED, REMOVED_STORAGE_LIMIT, FAILED
    val remoteHost: String? = null,
    val remoteTransferPort: Int = 0,
    val reactionsCsv: String = "", // e.g. "deviceId:❤️,device2:👍"
    val status: String = "SENT", // SENDING, SENT, DELIVERED, READ, FAILED
    val isRead: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "call_logs")
data class CallLogEntity(
    @PrimaryKey val id: String,
    val title: String,
    val peerIdsCsv: String,
    val isGroup: Boolean,
    val isVideo: Boolean,
    val direction: String, // OUTGOING, INCOMING, MISSED
    val durationSec: Long = 0L,
    val timestamp: Long = System.currentTimeMillis()
)

data class PeerDevice(
    val deviceId: String,
    val nickname: String,
    val ipAddress: String,
    val port: Int = 8989,
    val role: DeviceRole = DeviceRole.INTERCOM,
    val isSaved: Boolean = false,
    val isOnline: Boolean = false,
    val isManual: Boolean = false,
    val lastSeenAt: Long = 0L
)

data class GroupParticipantUi(
    val peerId: String,
    val name: String,
    val ipAddress: String,
    val port: Int = 8989,
    val isConnected: Boolean = false,
    val isMicMuted: Boolean = false,
    val isCameraEnabled: Boolean = true,
    val isScreenSharing: Boolean = false,
    val isHandRaised: Boolean = false
)

data class CallReactionUi(
    val id: String,
    val senderName: String,
    val emoji: String,
    val timestamp: Long = System.currentTimeMillis()
)

data class InCallChatBubble(
    val id: String,
    val senderName: String,
    val text: String,
    val isMine: Boolean,
    val timestamp: Long = System.currentTimeMillis()
)

data class ActiveLanCallRoom(
    val callId: String,
    val groupId: String?,
    val title: String,
    val hostId: String,
    val hostName: String,
    val hostIp: String,
    val hostPort: Int,
    val isVideo: Boolean,
    val participantCount: Int,
    val lastSeenAt: Long = System.currentTimeMillis()
)

object SignalingType {
    const val CALL_REQUEST = "CALL_REQUEST"
    const val CALL_ACCEPT = "CALL_ACCEPT"
    const val CALL_REJECT = "CALL_REJECT"
    const val SDP_OFFER = "SDP_OFFER"
    const val SDP_ANSWER = "SDP_ANSWER"
    const val ICE_CANDIDATE = "ICE_CANDIDATE"
    const val ALARM_EVENT = "ALARM_EVENT"
    const val HANGUP = "HANGUP"
    const val PUSH_TO_TALK_STATE = "PUSH_TO_TALK_STATE"
    const val HEARTBEAT = "HEARTBEAT"
    const val BABY_STREAM_REQUEST = "BABY_STREAM_REQUEST"
    const val WATCH_SUBSCRIBE = "WATCH_SUBSCRIBE"
    const val WATCH_UNSUBSCRIBE = "WATCH_UNSUBSCRIBE"
    const val STATION_COMMAND = "STATION_COMMAND"

    // Group Video/Voice Calls & Screen Share & WhatsApp/Telegram Features
    const val GROUP_CALL_INVITE = "GROUP_CALL_INVITE"
    const val GROUP_CALL_JOIN = "GROUP_CALL_JOIN"
    const val GROUP_CALL_ROSTER = "GROUP_CALL_ROSTER"
    const val GROUP_CALL_SDP_OFFER = "GROUP_CALL_SDP_OFFER"
    const val GROUP_CALL_SDP_ANSWER = "GROUP_CALL_SDP_ANSWER"
    const val GROUP_CALL_ICE = "GROUP_CALL_ICE"
    const val GROUP_CALL_STATE = "GROUP_CALL_STATE"
    const val GROUP_CALL_LEAVE = "GROUP_CALL_LEAVE"
    const val GROUP_CALL_ANNOUNCE = "GROUP_CALL_ANNOUNCE"
    const val CALL_UPGRADE_TO_GROUP = "CALL_UPGRADE_TO_GROUP"
    const val CALL_REACTION = "CALL_REACTION"
    const val CALL_STATE_SYNC = "CALL_STATE_SYNC"
    const val CALL_IN_CALL_CHAT = "CALL_IN_CALL_CHAT"

    // Direct & Group LAN Chat
    const val CHAT_MESSAGE = "CHAT_MESSAGE"
    const val CHAT_GROUP_SYNC = "CHAT_GROUP_SYNC"
    const val CHAT_REACTION = "CHAT_REACTION"
    const val CHAT_MEDIA_REMOVED = "CHAT_MEDIA_REMOVED"
    const val CHAT_DELIVERED = "CHAT_DELIVERED"
    const val CHAT_READ = "CHAT_READ"
}

@JsonClass(generateAdapter = true)
data class SignalingMessage(
    val type: String,
    val senderId: String,
    val senderName: String,
    val senderIp: String,
    val senderPort: Int = 8989,
    val senderRole: String = DeviceRole.INTERCOM.name,
    val callId: String? = null,
    val isVideo: Boolean = true,
    val isBabyMonitorFeed: Boolean = false,
    val sdp: String? = null,
    val sdpMid: String? = null,
    val sdpMLineIndex: Int? = null,
    val candidate: String? = null,
    val alertType: String? = null,
    val confidence: Float? = null,
    val alertMessage: String? = null,
    val pttActive: Boolean? = null,
    val commandType: String? = null,
    val commandValue: String? = null,
    // Group calls, screen sharing & chat metadata
    val groupId: String? = null,
    val groupName: String? = null,
    val memberIds: List<String>? = null,
    val memberNames: List<String>? = null,
    val memberEndpoints: List<String>? = null, // encoded "id|name|ip|port"
    val targetPeerId: String? = null,
    val isScreenSharing: Boolean? = null,
    val isMicMuted: Boolean? = null,
    val isCameraEnabled: Boolean? = null,
    val isHandRaised: Boolean? = null,
    val reactionEmoji: String? = null,
    val messageId: String? = null,
    val chatText: String? = null,
    val replyToId: String? = null,
    val replyPreview: String? = null,
    val mediaId: String? = null,
    val mediaType: String? = null,
    val mediaFileName: String? = null,
    val mediaMimeType: String? = null,
    val mediaSizeBytes: Long? = null,
    val senderTransferPort: Int? = null,
    val messageIds: List<String>? = null,
    val readUpToTimestamp: Long? = null,
    val gossipPeers: List<String>? = null, // encoded "id|name|ip|port|role" for cross-router peer discovery
    val sigNonce: String? = null,
    val sigHmac: String? = null,
    val timestamp: Long = System.currentTimeMillis()
)

sealed class CallState {
    data object Idle : CallState()

    data class OutgoingRinging(
        val callId: String,
        val peer: PeerDevice,
        val isVideo: Boolean,
        val isBabyFeed: Boolean = false,
        val isGroup: Boolean = false,
        val groupId: String? = null,
        val groupName: String? = null,
        val invitedPeers: List<PeerDevice> = emptyList()
    ) : CallState()

    data class IncomingRinging(
        val callId: String,
        val peerId: String,
        val peerName: String,
        val peerIp: String,
        val peerPort: Int,
        val isVideo: Boolean,
        val isGroup: Boolean = false,
        val groupId: String? = null,
        val groupName: String? = null,
        val participantCount: Int = 2
    ) : CallState()

    data class Connecting(
        val callId: String,
        val peer: PeerDevice,
        val isVideo: Boolean,
        val isBabyFeed: Boolean = false,
        val isGroup: Boolean = false,
        val groupId: String? = null,
        val groupName: String? = null
    ) : CallState()

    data class Active(
        val callId: String,
        val peer: PeerDevice,
        val isVideo: Boolean,
        val isBabyFeed: Boolean,
        val startedAt: Long,
        val isMicMuted: Boolean,
        val isCameraEnabled: Boolean,
        val isSpeakerOn: Boolean,
        val isUsingFrontCamera: Boolean,
        val bandwidthMode: BandwidthMode,
        val isPttHolding: Boolean = false,
        val isTalkLocked: Boolean = false,
        val isScreenSharing: Boolean = false,
        val isRemoteScreenSharing: Boolean = false,
        val isHandRaised: Boolean = false,
        val isRemoteHandRaised: Boolean = false,
        val isRemoteMicMuted: Boolean = false,
        val isGroup: Boolean = false,
        val groupId: String? = null,
        val groupName: String? = null,
        val participants: List<GroupParticipantUi> = emptyList()
    ) : CallState()

    data class Ended(val reason: String) : CallState()
}
