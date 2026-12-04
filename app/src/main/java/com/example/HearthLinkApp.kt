package com.example

import android.app.Application
import com.example.babymonitor.CryDetectorEngine
import com.example.core.CallCoordinator
import com.example.data.local.AppDatabase
import com.example.data.local.ChatStorageManager
import com.example.data.local.PreferencesRepository
import com.example.data.repository.ChatRepository
import com.example.data.repository.IntercomRepository
import com.example.network.discovery.NsdDiscoveryManager
import com.example.network.signaling.SignalingEngine
import com.example.network.tv.TvCastServer
import com.example.service.IntercomForegroundService
import com.example.webrtc.GroupWebRtcManager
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
        val storageManager = ChatStorageManager(
            context = this,
            chatDao = db.chatDao(),
            callLogDao = db.callLogDao()
        )
        val chatRepository = ChatRepository(
            context = this,
            chatDao = db.chatDao(),
            callLogDao = db.callLogDao(),
            storageManager = storageManager,
            preferences = prefs,
            signalingEngine = signaling
        )
        val webRtc = LanWebRtcManager(this)
        val groupWebRtc = GroupWebRtcManager(this, webRtc)
        val tvCastServer = TvCastServer()
        val cryDetector = CryDetectorEngine(this)

        coordinator = CallCoordinator(
            context = this,
            repository = repository,
            chatRepository = chatRepository,
            webRtcManager = webRtc,
            groupWebRtcManager = groupWebRtc,
            tvCastServer = tvCastServer,
            cryDetector = cryDetector
        )
    }
}
