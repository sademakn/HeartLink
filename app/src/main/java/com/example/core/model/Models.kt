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
    val timestamp: Long = System.currentTimeMillis()
)

sealed class CallState {
    data object Idle : CallState()

    data class OutgoingRinging(
        val callId: String,
        val peer: PeerDevice,
        val isVideo: Boolean,
        val isBabyFeed: Boolean = false
    ) : CallState()

    data class IncomingRinging(
        val callId: String,
        val peerId: String,
        val peerName: String,
        val peerIp: String,
        val peerPort: Int,
        val isVideo: Boolean
    ) : CallState()

    data class Connecting(
        val callId: String,
        val peer: PeerDevice,
        val isVideo: Boolean,
        val isBabyFeed: Boolean = false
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
        val isTalkLocked: Boolean = false
    ) : CallState()

    data class Ended(val reason: String) : CallState()
}
