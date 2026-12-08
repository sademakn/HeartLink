package com.example

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.model.CallState
import com.example.network.discovery.NetworkUtils
import com.example.service.IntercomForegroundService
import com.example.ui.HearthLinkRoot
import com.example.ui.IntercomViewModel
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.i18n.stringsFor
import com.example.ui.theme.HearthLinkTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_ACCEPT_INCOMING_CALL = "extra_accept_incoming_call"
    }

    private val _isInSystemPip = MutableStateFlow(false)
    val isInSystemPip = _isInSystemPip.asStateFlow()

    @Volatile
    private var suppressAutoPipUntilElapsedMs: Long = 0L

    @Volatile
    private var latestCallState: CallState = CallState.Idle

    fun suppressAutoPipTemporarily(durationMs: Long = 15_000L) {
        suppressAutoPipUntilElapsedMs = SystemClock.elapsedRealtime() + durationMs
        refreshPictureInPictureParams()
    }

    fun tryEnterSystemPip(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return false
        val active = latestCallState as? CallState.Active ?: return false
        return runCatching {
            enterPictureInPictureMode(buildPipParams(active))
        }.getOrDefault(false)
    }

    override fun onStart() {
        super.onStart()
        (application as? HearthLinkApp)?.coordinator?.startLanStack()
    }

    override fun onResume() {
        super.onResume()
        suppressAutoPipUntilElapsedMs = 0L
        refreshPictureInPictureParams()
        (application as? HearthLinkApp)?.coordinator?.onAppResumed()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingCallIntentAction(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingCallIntentAction(intent)

        addOnPictureInPictureModeChangedListener { info ->
            _isInSystemPip.value = info.isInPictureInPictureMode
            refreshPictureInPictureParams()
        }

        val coordinator = (application as? HearthLinkApp)?.coordinator
        if (coordinator != null) {
            lifecycleScope.launch {
                coordinator.callState.collect { st ->
                    latestCallState = st
                    refreshPictureInPictureParams()
                }
            }
        }

        setContent {
            val viewModel: IntercomViewModel = viewModel()
            val identity by viewModel.identity.collectAsStateWithLifecycle()
            val exitRequested by viewModel.coordinator.exitRequested
                .collectAsStateWithLifecycle()
            val systemPipActive by isInSystemPip.collectAsStateWithLifecycle()

            LaunchedEffect(exitRequested) {
                if (exitRequested) {
                    finishAndRemoveTask()
                }
            }

            val strings = remember(identity.language) { stringsFor(identity.language) }
            val layoutDirection = if (strings.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

            CompositionLocalProvider(
                LocalAppStrings provides strings,
                LocalLayoutDirection provides layoutDirection
            ) {
                HearthLinkTheme(themeMode = identity.themeMode) {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                            val isExpanded = maxWidth >= 600.dp
                            HearthLinkRoot(
                                viewModel = viewModel,
                                isExpandedWidth = isExpanded,
                                isInSystemPip = systemPipActive,
                                onSuppressAutoPip = ::suppressAutoPipTemporarily,
                                onEnterSystemPip = { tryEnterSystemPip() }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return
        if (SystemClock.elapsedRealtime() < suppressAutoPipUntilElapsedMs) return
        if (isInPictureInPictureMode) return
        val active = latestCallState as? CallState.Active ?: return
        if (shouldAutoEnterPipForCall(active)) {
            runCatching { enterPictureInPictureMode(buildPipParams(active)) }
        }
    }

    private fun handleIncomingCallIntentAction(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_ACCEPT_INCOMING_CALL, false) == true) {
            intent.removeExtra(EXTRA_ACCEPT_INCOMING_CALL)
            (application as? HearthLinkApp)?.coordinator?.acceptIncomingCall()
        }
        if (intent?.action == Intent.ACTION_VIEW) {
            val uriStr = intent.data?.toString()
            if (!uriStr.isNullOrBlank() && NetworkUtils.parseConnectInput(uriStr) != null) {
                intent.data = null
                (application as? HearthLinkApp)?.coordinator?.connectFromDeepLink(uriStr)
            }
        }
    }

    private fun shouldAutoEnterPipForCall(active: CallState.Active): Boolean {
        return active.isVideo ||
            active.isScreenSharing ||
            active.isRemoteScreenSharing ||
            active.isGroup ||
            active.isBabyFeed
    }

    private fun refreshPictureInPictureParams() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        val active = latestCallState as? CallState.Active
        runCatching {
            setPictureInPictureParams(buildPipParams(active))
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun buildPipParams(active: CallState.Active?): PictureInPictureParams {
        val aspect = when {
            active?.isRemoteScreenSharing == true || active?.isScreenSharing == true -> Rational(16, 9)
            active?.isGroup == true -> Rational(4, 3)
            else -> Rational(3, 4)
        }

        val actions = if (active != null) {
            val mutePi = PendingIntent.getService(
                this,
                301,
                Intent(this, IntercomForegroundService::class.java).apply {
                    action = IntercomForegroundService.ACTION_TOGGLE_CALL_MUTE
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val endPi = PendingIntent.getService(
                this,
                302,
                Intent(this, IntercomForegroundService::class.java).apply {
                    action = IntercomForegroundService.ACTION_END_CALL
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val muteTitle = if (active.isMicMuted) "Unmute" else "Mute"
            listOf(
                RemoteAction(
                    Icon.createWithResource(this, android.R.drawable.ic_btn_speak_now),
                    muteTitle,
                    muteTitle,
                    mutePi
                ),
                RemoteAction(
                    Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
                    "End Call",
                    "End Call",
                    endPi
                )
            )
        } else {
            emptyList()
        }

        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(aspect)
            .setActions(actions)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val canAuto = active != null &&
                shouldAutoEnterPipForCall(active) &&
                SystemClock.elapsedRealtime() >= suppressAutoPipUntilElapsedMs
            builder.setAutoEnterEnabled(canAuto)
            builder.setSeamlessResizeEnabled(false)
        }
        return builder.build()
    }
}
