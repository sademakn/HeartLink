package com.example.network.discovery

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import com.example.core.model.DeviceRole
import com.example.core.model.PeerDevice
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.Executor

class NsdDiscoveryManager(
    private val context: Context
) {
    companion object {
        private const val TAG = "NsdDiscoveryManager"
        const val SERVICE_TYPE = "_homeintercom._tcp."
        const val DEFAULT_PORT = 8989
        private const val DISCOVERY_WINDOW_MS = 20_000L
        private const val DISCOVERY_COOLDOWN_MS = 90_000L

        internal fun selectPreferredIpv4Host(
            addresses: List<InetAddress>,
            fallbackHost: InetAddress? = null
        ): String? {
            val combined = if (fallbackHost != null) addresses + fallbackHost else addresses
            val ipv4Candidates = combined
                .filterIsInstance<Inet4Address>()
                .filter { !it.isLoopbackAddress }
            val preferred = ipv4Candidates.firstOrNull { it.isSiteLocalAddress }
                ?: ipv4Candidates.firstOrNull()
            return preferred?.hostAddress?.let { NetworkUtils.extractCleanIpv4(it) }
        }
    }

    private val nsdManager: NsdManager? =
        context.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private val wifiManager: WifiManager? =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var multicastLock: WifiManager.MulticastLock? = null
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var resolverJob: Job? = null
    private var periodicDiscoveryJob: Job? = null
    private val resolveQueue = Channel<NsdServiceInfo>(Channel.BUFFERED)

    private var localUuid: String = ""
    private var registeredServiceName: String = ""

    private val _discoveredPeers = MutableStateFlow<Map<String, PeerDevice>>(emptyMap())
    val discoveredPeers: StateFlow<Map<String, PeerDevice>> = _discoveredPeers.asStateFlow()

    private val _isBroadcasting = MutableStateFlow(false)
    val isBroadcasting: StateFlow<Boolean> = _isBroadcasting.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val serviceNameToDeviceId = mutableMapOf<String, String>()

    fun start(uuid: String, nickname: String, role: DeviceRole, port: Int = DEFAULT_PORT) {
        localUuid = uuid
        startResolverWorker()
        registerService(uuid, nickname, role, port)
        scheduleDiscoveryLoop()
    }

    fun updateRegistration(uuid: String, nickname: String, role: DeviceRole, port: Int = DEFAULT_PORT) {
        localUuid = uuid
        unregisterService()
        registerService(uuid, nickname, role, port)
    }

    fun refreshDiscovery() {
        scheduleDiscoveryLoop()
    }

    fun stop() {
        periodicDiscoveryJob?.cancel()
        periodicDiscoveryJob = null
        stopDiscovery()
        unregisterService()
        resolverJob?.cancel()
        resolverJob = null
        releaseMulticastLock()
    }

    private fun scheduleDiscoveryLoop() {
        periodicDiscoveryJob?.cancel()
        stopDiscovery()
        releaseMulticastLock()
        periodicDiscoveryJob = scope.launch {
            while (isActive) {
                acquireMulticastLock()
                startDiscovery()
                delay(DISCOVERY_WINDOW_MS)
                stopDiscovery()
                releaseMulticastLock()
                delay(DISCOVERY_COOLDOWN_MS)
            }
        }
    }

    private fun acquireMulticastLock() {
        runCatching {
            if (multicastLock == null) {
                multicastLock = wifiManager?.createMulticastLock("hearthlink_mdns")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (multicastLock?.isHeld == false) {
                multicastLock?.acquire()
            }
        }.onFailure { Log.w(TAG, "MulticastLock acquire failed: ${it.message}") }
    }

    private fun releaseMulticastLock() {
        runCatching {
            if (multicastLock?.isHeld == true) {
                multicastLock?.release()
            }
        }
    }

    private fun registerService(uuid: String, nickname: String, role: DeviceRole, port: Int) {
        val manager = nsdManager ?: return
        val shortId = uuid.take(6).ifEmpty { "node" }
        val serviceName = "HearthLink-$shortId"

        val serviceInfo = NsdServiceInfo().apply {
            this.serviceName = serviceName
            this.serviceType = SERVICE_TYPE
            this.port = port
            setAttribute("uuid", uuid)
            setAttribute("name", nickname.take(28))
            setAttribute("role", role.name)
        }

        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) {
                registeredServiceName = info.serviceName
                _isBroadcasting.value = true
                Log.d(TAG, "NSD registered: ${info.serviceName}")
            }

            override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) {
                _isBroadcasting.value = false
                Log.e(TAG, "NSD registration failed: $errorCode")
            }

            override fun onServiceUnregistered(info: NsdServiceInfo) {
                _isBroadcasting.value = false
            }

            override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) {
                _isBroadcasting.value = false
            }
        }
        registrationListener = listener
        runCatching {
            manager.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener)
        }.onFailure {
            Log.e(TAG, "registerService error: ${it.message}")
        }
    }

    private fun unregisterService() {
        val manager = nsdManager ?: return
        registrationListener?.let { listener ->
            runCatching { manager.unregisterService(listener) }
        }
        registrationListener = null
        _isBroadcasting.value = false
    }

    private fun startDiscovery() {
        val manager = nsdManager ?: return
        if (discoveryListener != null) return

        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {
                _isScanning.value = true
                Log.d(TAG, "NSD discovery started for $regType")
            }

            override fun onServiceFound(service: NsdServiceInfo) {
                if (!service.serviceType.contains("_homeintercom")) return
                if (service.serviceName == registeredServiceName && registeredServiceName.isNotEmpty()) {
                    return
                }
                resolveQueue.trySend(service)
            }

            override fun onServiceLost(service: NsdServiceInfo) {
                val removedId = serviceNameToDeviceId.remove(service.serviceName)
                if (removedId != null) {
                    _discoveredPeers.update { current -> current - removedId }
                }
            }

            override fun onDiscoveryStopped(serviceType: String) {
                _isScanning.value = false
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                _isScanning.value = false
                Log.e(TAG, "Start discovery failed: $errorCode")
                runCatching { manager.stopServiceDiscovery(this) }
                discoveryListener = null
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                _isScanning.value = false
                discoveryListener = null
            }
        }
        discoveryListener = listener
        runCatching {
            manager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        }.onFailure {
            Log.e(TAG, "discoverServices error: ${it.message}")
            discoveryListener = null
        }
    }

    private fun stopDiscovery() {
        val manager = nsdManager ?: return
        discoveryListener?.let { listener ->
            runCatching { manager.stopServiceDiscovery(listener) }
        }
        discoveryListener = null
        _isScanning.value = false
    }

    private fun startResolverWorker() {
        if (resolverJob?.isActive == true) return
        resolverJob = scope.launch {
            for (service in resolveQueue) {
                resolveSingleService(service)
            }
        }
    }

    private suspend fun resolveSingleService(service: NsdServiceInfo) {
        val manager = nsdManager ?: return
        val resolved: NsdServiceInfo? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            resolveViaServiceInfoCallback(manager, service)
        } else {
            resolveViaLegacyApi(manager, service)
        }
        resolved ?: return

        @Suppress("DEPRECATION")
        val legacyHost = resolved.host
        val hostAddresses = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            resolved.hostAddresses
        } else {
            emptyList()
        }
        val host = selectPreferredIpv4Host(hostAddresses, legacyHost) ?: run {
            Log.w(
                TAG,
                "Skipping NSD service ${resolved.serviceName}: no IPv4 address (legacyHost=${legacyHost?.hostAddress})"
            )
            return
        }

        val attrs = resolved.attributes
        val uuidBytes = attrs["uuid"]
        val uuid = uuidBytes?.decodeToString()?.takeIf { it.isNotBlank() } ?: host
        if (uuid == localUuid) return

        val name = attrs["name"]?.decodeToString()?.takeIf { it.isNotBlank() } ?: resolved.serviceName
        val roleStr = attrs["role"]?.decodeToString() ?: DeviceRole.INTERCOM.name
        val role = runCatching { DeviceRole.valueOf(roleStr) }.getOrDefault(DeviceRole.INTERCOM)

        serviceNameToDeviceId[resolved.serviceName] = uuid
        val peer = PeerDevice(
            deviceId = uuid,
            nickname = name,
            ipAddress = host,
            port = resolved.port.takeIf { it > 0 } ?: DEFAULT_PORT,
            role = role,
            isSaved = false,
            isOnline = true,
            isManual = false,
            lastSeenAt = System.currentTimeMillis()
        )
        _discoveredPeers.update { current -> current + (uuid to peer) }
        Log.d(TAG, "Resolved LAN peer: $name @ $host:${peer.port} ($role)")
    }

    private suspend fun resolveViaServiceInfoCallback(
        manager: NsdManager,
        service: NsdServiceInfo
    ): NsdServiceInfo? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return null
        val deferred = CompletableDeferred<NsdServiceInfo?>()
        var latestCandidate: NsdServiceInfo? = null
        val callback = object : NsdManager.ServiceInfoCallback {
            override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                Log.w(TAG, "ServiceInfoCallback registration failed for ${service.serviceName}: $errorCode")
                deferred.complete(null)
            }

            override fun onServiceUpdated(serviceInfo: NsdServiceInfo) {
                latestCandidate = serviceInfo
                @Suppress("DEPRECATION")
                val ipv4 = selectPreferredIpv4Host(serviceInfo.hostAddresses, serviceInfo.host)
                if (ipv4 != null && !deferred.isCompleted) {
                    deferred.complete(serviceInfo)
                }
            }

            override fun onServiceLost() {
                if (!deferred.isCompleted) deferred.complete(null)
            }

            override fun onServiceInfoCallbackUnregistered() = Unit
        }
        val executor = Executor { runnable -> scope.launch { runnable.run() } }
        return try {
            runCatching {
                manager.registerServiceInfoCallback(service, executor, callback)
            }.onFailure {
                deferred.complete(null)
            }
            withTimeoutOrNull(4000L) { deferred.await() } ?: latestCandidate
        } finally {
            runCatching { manager.unregisterServiceInfoCallback(callback) }
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun resolveViaLegacyApi(
        manager: NsdManager,
        service: NsdServiceInfo
    ): NsdServiceInfo? {
        val deferred = CompletableDeferred<NsdServiceInfo?>()
        val listener = object : NsdManager.ResolveListener {
            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                Log.w(TAG, "NSD resolve failed for ${serviceInfo.serviceName}: $errorCode")
                deferred.complete(null)
            }

            override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                deferred.complete(serviceInfo)
            }
        }
        runCatching {
            manager.resolveService(service, listener)
        }.onFailure {
            deferred.complete(null)
        }
        return withTimeoutOrNull(4000L) { deferred.await() }
    }
}
