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
        const val ACTION_DISMISS_CALL = "com.example.action.DISMISS_CALL"
        const val ACTION_STOP_SERVICE = "com.example.action.STOP_SERVICE"
        const val ACTION_START_SCREEN_SHARE = "com.example.action.START_SCREEN_SHARE"
        const val ACTION_STOP_SCREEN_SHARE = "com.example.action.STOP_SCREEN_SHARE"

        fun startOrUpdate(context: Context, isStationArmed: Boolean) {
            val intent = Intent(context, IntercomForegroundService::class.java).apply {
                putExtra(EXTRA_STATION_ARMED, isStationArmed)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                context.startService(intent)
            }
        }

        @Volatile
        private var screenShareReadyDeferred: kotlinx.coroutines.CompletableDeferred<Unit>? = null

        fun setScreenSharingForeground(context: Context, active: Boolean) {
            if (active && screenShareReadyDeferred == null) {
                screenShareReadyDeferred = kotlinx.coroutines.CompletableDeferred()
            } else if (!active) {
                screenShareReadyDeferred?.cancel()
                screenShareReadyDeferred = null
            }
            val intent = Intent(context, IntercomForegroundService::class.java).apply {
                action = if (active) ACTION_START_SCREEN_SHARE else ACTION_STOP_SCREEN_SHARE
                putExtra(EXTRA_SCREEN_SHARING, active)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                context.startService(intent)
            }
        }

        suspend fun awaitScreenShareForegroundReady(context: Context) {
            val deferred = kotlinx.coroutines.CompletableDeferred<Unit>()
            screenShareReadyDeferred = deferred
            val intent = Intent(context, IntercomForegroundService::class.java).apply {
                action = ACTION_START_SCREEN_SHARE
                putExtra(EXTRA_SCREEN_SHARING, true)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                context.startService(intent)
            }
            kotlinx.coroutines.withTimeoutOrNull(1800L) {
                deferred.await()
            }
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
                description = "Keeps local Wi-Fi P2P intercom & baby monitor reachable"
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
    private var isScreenSharingActive: Boolean = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_SERVICE) {
            isScreenSharingActive = false
            (application as? HearthLinkApp)?.coordinator?.shutdownApp(stopServiceToo = false)
            NotificationManagerCompat.from(this).cancel(NOTIF_ID_ALARM)
            updateWakeLock(false)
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
            ACTION_START_SCREEN_SHARE -> isScreenSharingActive = true
            ACTION_STOP_SCREEN_SHARE -> isScreenSharingActive = false
            else -> {
                if (intent?.hasExtra(EXTRA_SCREEN_SHARING) == true) {
                    isScreenSharingActive = intent.getBooleanExtra(EXTRA_SCREEN_SHARING, false)
                }
            }
        }

        val isStationArmed = if (intent?.hasExtra(EXTRA_STATION_ARMED) == true) {
            intent.getBooleanExtra(EXTRA_STATION_ARMED, false)
        } else {
            (application as? HearthLinkApp)?.coordinator?.isBabyStationArmed?.value ?: false
        }

        val openAppIntent = Intent(this, MainActivity::class.java)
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

        val statusText = when {
            isScreenSharingActive -> "Screen Sharing Active on Home Wi-Fi"
            isStationArmed -> "Baby Station Armed • Cry & Motion detection active"
            else -> "Ready for LAN intercom, group calls & chats"
        }

        val notification = NotificationCompat.Builder(this, CHANNEL_SERVICE)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(statusText)
            .setOngoing(true)
            .setContentIntent(openPi)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Exit",
                exitPi
            )
            .build()

        startForegroundCompat(notification, isStationArmed, isScreenSharingActive)
        if (isScreenSharingActive) {
            screenShareReadyDeferred?.complete(Unit)
        }
        updateWakeLock(isStationArmed)

        return START_STICKY
    }

    private fun startForegroundCompat(
        notification: Notification,
        isStationArmed: Boolean,
        isScreenSharing: Boolean
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            var fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            } else {
                0
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && isStationArmed) {
                val hasCam = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
                    PackageManager.PERMISSION_GRANTED
                val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
                if (hasCam) fgsType = fgsType or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
                if (hasMic) fgsType = fgsType or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && isScreenSharing) {
                fgsType = fgsType or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            }
            if (fgsType != 0) {
                startForeground(NOTIF_ID_SERVICE, notification, fgsType)
            } else {
                startForeground(NOTIF_ID_SERVICE, notification)
            }
        } else {
            startForeground(NOTIF_ID_SERVICE, notification)
        }
    }

    private fun updateWakeLock(hold: Boolean) {
        if (hold) {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "HearthLink::BabyStationWakeLock")
            }
            if (wakeLock?.isHeld == false) {
                wakeLock?.acquire(12 * 60 * 60 * 1000L) // 12 hours max safety timeout
            }
        } else {
            if (wakeLock?.isHeld == true) {
                runCatching { wakeLock?.release() }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        updateWakeLock(false)
    }
}
