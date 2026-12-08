package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.HearthLinkApp
import com.example.MainActivity
import com.example.R
import com.example.core.model.AlertType

class IntercomForegroundService : Service() {

    companion object {
        const val CHANNEL_SERVICE = "hearthlink_service"
        const val CHANNEL_CALLS = "hearthlink_calls"
        const val CHANNEL_ALARMS = "hearthlink_alarms"

        const val NOTIF_ID_SERVICE = 1001
        const val NOTIF_ID_CALL = 1002
        const val NOTIF_ID_ALARM = 1003

        const val EXTRA_STATION_ARMED = "extra_station_armed"
        const val EXTRA_SCREEN_SHARING = "extra_screen_sharing"
        const val EXTRA_IN_CALL = "extra_in_call"
        const val EXTRA_CALL_IS_VIDEO = "extra_call_is_video"
        const val EXTRA_CALL_MUTED = "extra_call_muted"
        const val EXTRA_CALL_PEER_NAME = "extra_call_peer_name"
        const val ACTION_DISMISS_CALL = "com.example.action.DISMISS_CALL"
        const val ACTION_STOP_SERVICE = "com.example.action.STOP_SERVICE"
        const val ACTION_END_CALL = "com.example.action.END_CALL"
        const val ACTION_TOGGLE_CALL_MUTE = "com.example.action.TOGGLE_CALL_MUTE"
        const val ACTION_DECLINE_CALL = "com.example.action.DECLINE_CALL"
        const val ACTION_START_SCREEN_SHARE = "com.example.action.START_SCREEN_SHARE"
        const val ACTION_STOP_SCREEN_SHARE = "com.example.action.STOP_SCREEN_SHARE"
        const val ACTION_UPDATE_CALL_STATE = "com.example.action.UPDATE_CALL_STATE"

        fun startOrUpdate(context: Context, isStationArmed: Boolean) {
            val intent = Intent(context, IntercomForegroundService::class.java).apply {
                putExtra(EXTRA_STATION_ARMED, isStationArmed)
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    ContextCompat.startForegroundService(context, intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun updateCallState(
            context: Context,
            inCall: Boolean,
            isVideoCall: Boolean = false,
            peerName: String? = null,
            isScreenSharing: Boolean = false,
            isMicMuted: Boolean = false
        ) {
            val intent = Intent(context, IntercomForegroundService::class.java).apply {
                action = ACTION_UPDATE_CALL_STATE
                putExtra(EXTRA_IN_CALL, inCall)
                putExtra(EXTRA_CALL_IS_VIDEO, isVideoCall)
                putExtra(EXTRA_SCREEN_SHARING, isScreenSharing)
                putExtra(EXTRA_CALL_MUTED, isMicMuted)
                if (!peerName.isNullOrBlank()) {
                    putExtra(EXTRA_CALL_PEER_NAME, peerName)
                }
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    ContextCompat.startForegroundService(context, intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        const val EXTRA_SCREEN_SHARE_REQUEST_ID = "extra_screen_share_request_id"

        @Volatile
        private var screenShareReadyDeferred: kotlinx.coroutines.CompletableDeferred<Boolean>? = null
        @Volatile
        private var pendingScreenShareRequestId: Long = 0L
        private val nextScreenShareRequestId = java.util.concurrent.atomic.AtomicLong(1L)

        fun setScreenSharingForeground(context: Context, active: Boolean) {
            if (!active) {
                pendingScreenShareRequestId = 0L
                screenShareReadyDeferred?.complete(false)
                screenShareReadyDeferred = null
            }
            val intent = Intent(context, IntercomForegroundService::class.java).apply {
                action = if (active) ACTION_START_SCREEN_SHARE else ACTION_STOP_SCREEN_SHARE
                putExtra(EXTRA_SCREEN_SHARING, active)
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    ContextCompat.startForegroundService(context, intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        suspend fun awaitScreenShareForegroundReady(context: Context): Boolean {
            screenShareReadyDeferred?.complete(false)
            val deferred = kotlinx.coroutines.CompletableDeferred<Boolean>()
            val reqId = nextScreenShareRequestId.getAndIncrement()
            pendingScreenShareRequestId = reqId
            screenShareReadyDeferred = deferred
            val intent = Intent(context, IntercomForegroundService::class.java).apply {
                action = ACTION_START_SCREEN_SHARE
                putExtra(EXTRA_SCREEN_SHARING, true)
                putExtra(EXTRA_IN_CALL, true)
                putExtra(EXTRA_SCREEN_SHARE_REQUEST_ID, reqId)
            }
            val startedService = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    ContextCompat.startForegroundService(context, intent)
                } else {
                    context.startService(intent)
                }
            }.isSuccess
            if (!startedService) {
                if (pendingScreenShareRequestId == reqId) {
                    pendingScreenShareRequestId = 0L
                    screenShareReadyDeferred = null
                }
                return false
            }
            val ready = kotlinx.coroutines.withTimeoutOrNull(3000L) {
                deferred.await()
            } ?: false
            if (pendingScreenShareRequestId == reqId) {
                pendingScreenShareRequestId = 0L
                screenShareReadyDeferred = null
            }
            return ready
        }

        fun stop(context: Context) {
            dismissIncomingNotifications(context)
            NotificationManagerCompat.from(context).cancel(NOTIF_ID_ALARM)
            val intent = Intent(context, IntercomForegroundService::class.java)
            context.stopService(intent)
        }

        fun ensureChannels(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val serviceChannel = NotificationChannel(
                CHANNEL_SERVICE,
                context.getString(R.string.notification_channel_service),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps local Wi-Fi P2P intercom, background calls & baby monitor active"
            }

            val callChannel = NotificationChannel(
                CHANNEL_CALLS,
                context.getString(R.string.notification_channel_calls),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Incoming home intercom calls"
                enableVibration(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }

            val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            val alarmChannel = NotificationChannel(
                CHANNEL_ALARMS,
                context.getString(R.string.notification_channel_alarms),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Urgent baby cry and motion alerts"
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 600, 250, 600, 250, 800)
                setSound(
                    alarmSound,
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }

            nm.createNotificationChannel(serviceChannel)
            nm.createNotificationChannel(callChannel)
            nm.createNotificationChannel(alarmChannel)
        }

        fun showIncomingCallNotification(
            context: Context,
            callId: String,
            callerName: String,
            callerIp: String,
            isVideo: Boolean
        ) {
            ensureChannels(context)
            val fullScreenIntent = Intent(context, IncomingCallActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(IncomingCallActivity.EXTRA_MODE, IncomingCallActivity.MODE_CALL)
                putExtra(IncomingCallActivity.EXTRA_CALL_ID, callId)
                putExtra(IncomingCallActivity.EXTRA_TITLE, callerName)
                putExtra(IncomingCallActivity.EXTRA_SUBTITLE, if (isVideo) "Incoming LAN Video Call ($callerIp)" else "Incoming LAN Audio Call ($callerIp)")
            }
            val fullScreenPi = PendingIntent.getActivity(
                context,
                101,
                fullScreenIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val answerIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(MainActivity.EXTRA_ACCEPT_INCOMING_CALL, true)
            }
            val answerPi = PendingIntent.getActivity(
                context,
                103,
                answerIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val declineIntent = Intent(context, IntercomForegroundService::class.java).apply {
                action = ACTION_DECLINE_CALL
            }
            val declinePi = PendingIntent.getService(
                context,
                104,
                declineIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val builder = NotificationCompat.Builder(context, CHANNEL_CALLS)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("$callerName is calling")
                .setContentText(if (isVideo) "Home LAN Video Intercom" else "Home LAN Audio Intercom")
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setAutoCancel(true)
                .setOngoing(true)
                .setFullScreenIntent(fullScreenPi, true)
                .setContentIntent(fullScreenPi)
                .addAction(android.R.drawable.ic_menu_call, "Answer", answerPi)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Decline", declinePi)

            notifySafely(context, NOTIF_ID_CALL, builder.build())
        }

        fun showBabyAlarmNotification(
            context: Context,
            stationId: String,
            stationName: String,
            stationIp: String,
            stationPort: Int,
            alertType: String,
            message: String,
            soundOverride: Boolean
        ) {
            ensureChannels(context)
            val isCry = alertType == AlertType.BABY_CRY.name
            val fullScreenIntent = Intent(context, IncomingCallActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(IncomingCallActivity.EXTRA_MODE, IncomingCallActivity.MODE_ALARM)
                putExtra(IncomingCallActivity.EXTRA_TITLE, if (isCry) "Baby Cry Detected" else "Nursery Alert")
                putExtra(IncomingCallActivity.EXTRA_SUBTITLE, "$stationName: $message")
                putExtra(IncomingCallActivity.EXTRA_STATION_ID, stationId)
                putExtra(IncomingCallActivity.EXTRA_STATION_NAME, stationName)
                putExtra(IncomingCallActivity.EXTRA_STATION_IP, stationIp)
                putExtra(IncomingCallActivity.EXTRA_STATION_PORT, stationPort)
            }
            val fullScreenPi = PendingIntent.getActivity(
                context,
                102,
                fullScreenIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val builder = NotificationCompat.Builder(context, CHANNEL_ALARMS)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(if (isCry) "Baby Cry Alert • $stationName" else "Nursery Motion • $stationName")
                .setContentText(message)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setAutoCancel(true)
                .setContentIntent(fullScreenPi)

            if (isCry || soundOverride) {
                builder.setFullScreenIntent(fullScreenPi, true)
            }

            notifySafely(context, NOTIF_ID_ALARM, builder.build())
        }

        fun dismissIncomingNotifications(context: Context) {
            NotificationManagerCompat.from(context).cancel(NOTIF_ID_CALL)
        }

        private fun notifySafely(context: Context, id: Int, notification: Notification) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) return
            }
            NotificationManagerCompat.from(context).notify(id, notification)
        }
    }

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var isScreenSharingActive: Boolean = false
    private var isInCallActive: Boolean = false
    private var isVideoCallActive: Boolean = false
    private var isCallMuted: Boolean = false
    private var activeCallPeerName: String = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val coordinator = (application as? HearthLinkApp)?.coordinator
        if (intent?.action == ACTION_STOP_SERVICE) {
            isScreenSharingActive = false
            isInCallActive = false
            isVideoCallActive = false
            isCallMuted = false
            activeCallPeerName = ""
            coordinator?.shutdownApp(stopServiceToo = false)
            NotificationManagerCompat.from(this).cancel(NOTIF_ID_ALARM)
            updateLocks(false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
            stopSelf()
            return START_NOT_STICKY
        }

        when (intent?.action) {
            ACTION_END_CALL -> {
                isScreenSharingActive = false
                isInCallActive = false
                isVideoCallActive = false
                isCallMuted = false
                activeCallPeerName = ""
                coordinator?.endCall()
            }
            ACTION_TOGGLE_CALL_MUTE -> {
                coordinator?.toggleMicMute()
                isCallMuted = !isCallMuted
            }
            ACTION_DECLINE_CALL -> {
                dismissIncomingNotifications(this)
                coordinator?.rejectIncomingCall()
            }
            ACTION_START_SCREEN_SHARE -> {
                isScreenSharingActive = true
                if (intent.hasExtra(EXTRA_IN_CALL)) {
                    isInCallActive = intent.getBooleanExtra(EXTRA_IN_CALL, true)
                }
            }
            ACTION_STOP_SCREEN_SHARE -> isScreenSharingActive = false
            ACTION_UPDATE_CALL_STATE -> {
                val nextInCall = intent.getBooleanExtra(EXTRA_IN_CALL, false)
                isInCallActive = nextInCall
                isVideoCallActive = intent.getBooleanExtra(EXTRA_CALL_IS_VIDEO, false)
                isCallMuted = intent.getBooleanExtra(EXTRA_CALL_MUTED, false)
                if (!nextInCall) {
                    isScreenSharingActive = false
                    activeCallPeerName = ""
                } else {
                    if (intent.getBooleanExtra(EXTRA_SCREEN_SHARING, false)) {
                        isScreenSharingActive = true
                    }
                    activeCallPeerName = intent.getStringExtra(EXTRA_CALL_PEER_NAME).orEmpty()
                }
            }
            else -> {
                if (intent?.hasExtra(EXTRA_SCREEN_SHARING) == true) {
                    isScreenSharingActive = intent.getBooleanExtra(EXTRA_SCREEN_SHARING, false)
                }
                if (intent?.hasExtra(EXTRA_IN_CALL) == true) {
                    isInCallActive = intent.getBooleanExtra(EXTRA_IN_CALL, false)
                }
            }
        }

        val isStationArmed = if (intent?.hasExtra(EXTRA_STATION_ARMED) == true) {
            intent.getBooleanExtra(EXTRA_STATION_ARMED, false)
        } else {
            coordinator?.isBabyStationArmed?.value ?: false
        }

        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            this.flags = Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPi = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val exitIntent = Intent(this, IntercomForegroundService::class.java).apply {
            action = ACTION_STOP_SERVICE
        }
        val exitPi = PendingIntent.getService(
            this,
            200,
            exitIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val callLabel = if (activeCallPeerName.isNotBlank()) "with $activeCallPeerName" else "on Wi-Fi"
        val statusText = when {
            isScreenSharingActive -> "Screen Sharing & Call $callLabel • Tap to return"
            isInCallActive -> "Ongoing Call $callLabel • Background audio active"
            isStationArmed -> "Baby Station Armed • Cry & Motion detection active"
            else -> "Ready for LAN intercom, group calls & HTTP files"
        }

        val notifBuilder = NotificationCompat.Builder(this, CHANNEL_SERVICE)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(statusText)
            .setOngoing(true)
            .setCategory(if (isInCallActive) NotificationCompat.CATEGORY_CALL else NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openPi)

        if (isInCallActive) {
            val endCallPi = PendingIntent.getService(
                this,
                201,
                Intent(this, IntercomForegroundService::class.java).apply { action = ACTION_END_CALL },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val toggleMutePi = PendingIntent.getService(
                this,
                202,
                Intent(this, IntercomForegroundService::class.java).apply { action = ACTION_TOGGLE_CALL_MUTE },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            notifBuilder
                .addAction(
                    android.R.drawable.ic_menu_call,
                    if (isCallMuted) "Unmute" else "Mute",
                    toggleMutePi
                )
                .addAction(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    "End Call",
                    endCallPi
                )
        } else {
            notifBuilder.addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Exit",
                exitPi
            )
        }

        val notification = notifBuilder.build()

        val startedOk = startForegroundCompat(
            notification = notification,
            isStationArmed = isStationArmed,
            isInCall = isInCallActive,
            isVideoCall = isVideoCallActive,
            isScreenSharing = isScreenSharingActive
        )
        if (intent?.action == ACTION_START_SCREEN_SHARE) {
            if (!startedOk) {
                isScreenSharingActive = false
            }
            val reqId = intent.getLongExtra(EXTRA_SCREEN_SHARE_REQUEST_ID, -1L)
            if (reqId > 0L && reqId == pendingScreenShareRequestId) {
                screenShareReadyDeferred?.complete(startedOk)
            } else if (reqId <= 0L) {
                screenShareReadyDeferred?.complete(startedOk)
            }
        }
        updateLocks(isStationArmed || isInCallActive || isScreenSharingActive)

        return START_STICKY
    }

    private fun startForegroundCompat(
        notification: Notification,
        isStationArmed: Boolean,
        isInCall: Boolean,
        isVideoCall: Boolean,
        isScreenSharing: Boolean
    ): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val hasCam = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
            val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED

            var fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            } else {
                0
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                if ((isStationArmed || isInCall || isScreenSharing) && hasMic) {
                    fgsType = fgsType or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                }
                if ((isStationArmed || (isInCall && isVideoCall)) && hasCam) {
                    fgsType = fgsType or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
                }
            }
            if (isScreenSharing) {
                fgsType = fgsType or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            }
            val primaryAttempt = runCatching {
                if (fgsType != 0) {
                    startForeground(NOTIF_ID_SERVICE, notification, fgsType)
                } else {
                    startForeground(NOTIF_ID_SERVICE, notification)
                }
            }
            if (primaryAttempt.isSuccess) return true

            // Fallback during screen share: preserve MICROPHONE + MEDIA_PROJECTION before isolating MEDIA_PROJECTION
            if (isScreenSharing) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && hasMic) {
                    val projAndMic = runCatching {
                        startForeground(
                            NOTIF_ID_SERVICE,
                            notification,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or
                                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                        )
                    }
                    if (projAndMic.isSuccess) return true
                }
                val mediaProjOnly = runCatching {
                    startForeground(
                        NOTIF_ID_SERVICE,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                    )
                }
                if (mediaProjOnly.isSuccess) return true
                return false
            }

            // Fallback during audio/video call: isolate MICROPHONE FGS so background call audio never drops
            if (isInCall && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && hasMic) {
                val micOnly = runCatching {
                    startForeground(
                        NOTIF_ID_SERVICE,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                    )
                }
                if (micOnly.isSuccess) return true
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val connectedOnly = runCatching {
                    startForeground(
                        NOTIF_ID_SERVICE,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                    )
                }
                if (connectedOnly.isSuccess) return true
            }

            return runCatching {
                startForeground(NOTIF_ID_SERVICE, notification)
            }.isSuccess
        } else {
            return runCatching {
                startForeground(NOTIF_ID_SERVICE, notification)
            }.isSuccess
        }
    }

    @Suppress("DEPRECATION")
    private fun updateLocks(hold: Boolean) {
        if (hold) {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "HearthLink::CallAndStationWakeLock")
            }
            if (wakeLock?.isHeld == false) {
                wakeLock?.acquire(12 * 60 * 60 * 1000L)
            }
            if (wifiLock == null) {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                val lockMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm?.createWifiLock(lockMode, "HearthLink::LanWifiLock")
            }
            if (wifiLock?.isHeld == false) {
                runCatching { wifiLock?.acquire() }
            }
        } else {
            if (wakeLock?.isHeld == true) {
                runCatching { wakeLock?.release() }
            }
            if (wifiLock?.isHeld == true) {
                runCatching { wifiLock?.release() }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        updateLocks(false)
    }
}
