package com.example

import android.app.Application
import com.example.babymonitor.CryDetectorEngine
import com.example.core.CallCoordinator
import com.example.data.local.AppDatabase
import com.example.data.local.PreferencesRepository
import com.example.data.repository.IntercomRepository
import com.example.network.discovery.NsdDiscoveryManager
import com.example.network.signaling.SignalingEngine
import com.example.network.tv.TvCastServer
import com.example.service.IntercomForegroundService
import com.example.webrtc.LanWebRtcManager

class HearthLinkApp : Application() {

    lateinit var coordinator: CallCoordinator
        private set

    override fun onCreate() {
        super.onCreate()
        IntercomForegroundService.ensureChannels(this)

        val db = AppDatabase.getInstance(this)
        val prefs = PreferencesRepository(this)
        val nsd = NsdDiscoveryManager(this)
        val signaling = SignalingEngine()
        val repository = IntercomRepository(
            contactDao = db.contactDao(),
            alertEventDao = db.alertEventDao(),
            preferences = prefs,
            nsdDiscovery = nsd,
            signalingEngine = signaling
        )
        val webRtc = LanWebRtcManager(this)
        val tvCastServer = TvCastServer()
        val cryDetector = CryDetectorEngine(this)

        coordinator = CallCoordinator(
            context = this,
            repository = repository,
            webRtcManager = webRtc,
            tvCastServer = tvCastServer,
            cryDetector = cryDetector
        )
    }
}
