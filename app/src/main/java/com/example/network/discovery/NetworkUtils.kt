package com.example.network.discovery

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Collections

data class LocalLanInterface(
    val interfaceName: String,
    val ipAddress: String,
    val broadcastAddress: String?,
    val isHotspotOrAp: Boolean
)

data class ParsedPeerEndpoint(
    val ip: String,
    val port: Int? = null,
    val deviceId: String? = null,
    val nickname: String? = null
)

object NetworkUtils {

    private val IPV4_REGEX = Regex(
        "^((25[0-5]|2[0-4]\\d|[01]?\\d\\d?)\\.){3}(25[0-5]|2[0-4]\\d|[01]?\\d\\d?)$"
    )

    fun isValidIpv4(ip: String): Boolean = IPV4_REGEX.matches(ip.trim())

    fun extractCleanIpv4(host: String?): String? {
        if (host.isNullOrBlank()) return null
        var clean = host.trim().trimStart('/')
        if (clean.startsWith("[") && clean.endsWith("]") && clean.length > 2) {
            clean = clean.substring(1, clean.length - 1)
        }
        val zoneIdx = clean.indexOf('%')
        if (zoneIdx > 0) {
            clean = clean.substring(0, zoneIdx)
        }
        if (clean.startsWith("::ffff:", ignoreCase = true)) {
            clean = clean.substring(7)
        }
        return if (IPV4_REGEX.matches(clean) && clean != "0.0.0.0") clean else null
    }

    fun formatHostForUrl(host: String): String {
        val cleanIpv4 = extractCleanIpv4(host)
        if (cleanIpv4 != null) return cleanIpv4
        val trimmed = host.trim().trimStart('/')
        if (trimmed.contains(':') && !trimmed.startsWith("[")) {
            val escaped = trimmed.replace("%", "%25")
            return "[$escaped]"
        }
        return trimmed
    }

    /**
     * Parses either `192.168.1.14` or `192.168.1.14:8990`.
     * Returns `(ip, explicitPortOrNull)` or `null` if invalid.
     */
    fun parseIpv4AndPort(input: String): Pair<String, Int?>? {
        val parsed = parseConnectInput(input) ?: return null
        return parsed.ip to parsed.port
    }

    /**
     * Parses raw IPv4 (`192.168.43.1`), `IP:port` (`10.20.30.40:8989`),
     * `hearthlink://connect?ip=...&port=...&id=...&name=...`,
     * or an HTTP/HTTPS portal URL (`https://192.168.1.5:8443/call`).
     */
    fun parseConnectInput(input: String): ParsedPeerEndpoint? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null

        if (trimmed.startsWith("hearthlink://", ignoreCase = true) ||
            trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return runCatching {
                val uri = URI(trimmed)
                val queryParams = parseQueryParams(uri.rawQuery)
                val queryIp = queryParams["ip"]?.trim()
                val hostIp = uri.host?.trim()
                val ip = when {
                    queryIp != null && IPV4_REGEX.matches(queryIp) -> queryIp
                    hostIp != null && IPV4_REGEX.matches(hostIp) -> hostIp
                    else -> return null
                }
                val qPort = queryParams["port"]?.toIntOrNull()?.takeIf { it in 1..65535 }
                val uPort = if (trimmed.startsWith("hearthlink://", ignoreCase = true)) {
                    uri.port.takeIf { it in 1..65535 }
                } else {
                    null // don't treat web portal 8080/8443 as signaling port unless ?port= was supplied
                }
                val port = qPort ?: uPort
                val id = queryParams["id"]?.trim()?.takeIf { it.isNotEmpty() }
                val name = queryParams["name"]?.trim()?.takeIf { it.isNotEmpty() }
                ParsedPeerEndpoint(ip = ip, port = port, deviceId = id, nickname = name)
            }.getOrNull()
        }

        val colonIdx = trimmed.indexOf(':')
        if (colonIdx < 0) {
            return if (IPV4_REGEX.matches(trimmed)) ParsedPeerEndpoint(ip = trimmed) else null
        }
        val ip = trimmed.substring(0, colonIdx).trim()
        val portStr = trimmed.substring(colonIdx + 1).trim()
        if (!IPV4_REGEX.matches(ip)) return null
        val port = portStr.toIntOrNull() ?: return null
        if (port !in 1..65535) return null
        return ParsedPeerEndpoint(ip = ip, port = port)
    }

    fun buildPeerConnectLink(
        ip: String,
        port: Int,
        deviceId: String? = null,
        nickname: String? = null
    ): String {
        val params = buildList {
            add("ip=${URLEncoder.encode(ip, "UTF-8")}")
            add("port=$port")
            if (!deviceId.isNullOrBlank()) add("id=${URLEncoder.encode(deviceId, "UTF-8")}")
            if (!nickname.isNullOrBlank()) add("name=${URLEncoder.encode(nickname.take(32), "UTF-8")}")
        }
        return "hearthlink://connect?${params.joinToString("&")}"
    }

    fun buildShareableHttpConnectLink(
        ip: String,
        httpPort: Int,
        signalingPort: Int,
        deviceId: String? = null,
        nickname: String? = null
    ): String {
        val params = buildList {
            add("ip=${URLEncoder.encode(ip, "UTF-8")}")
            add("port=$signalingPort")
            if (!deviceId.isNullOrBlank()) add("id=${URLEncoder.encode(deviceId, "UTF-8")}")
            if (!nickname.isNullOrBlank()) add("name=${URLEncoder.encode(nickname.take(32), "UTF-8")}")
        }
        return "http://$ip:$httpPort/connect?${params.joinToString("&")}"
    }

    private fun parseQueryParams(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        val out = linkedMapOf<String, String>()
        rawQuery.split('&').forEach { pair ->
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val k = URLDecoder.decode(pair.substring(0, idx), "UTF-8")
                val v = URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                out[k] = v
            }
        }
        return out
    }

    fun isOnWifiOrEthernet(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    fun findBestWifiNetwork(cm: ConnectivityManager): Network? {
        val active = cm.activeNetwork
        val activeCaps = active?.let { cm.getNetworkCapabilities(it) }
        if (active != null && activeCaps != null && (
                activeCaps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    activeCaps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                )
        ) {
            val activeHasIpv4 = cm.getLinkProperties(active)?.linkAddresses?.any {
                it.address is Inet4Address && !it.address.isLoopbackAddress
            } == true
            if (activeHasIpv4) return active
        }
        @Suppress("DEPRECATION")
        val networks = cm.allNetworks
        var bestWifi: Network? = null
        for (net in networks) {
            val caps = cm.getNetworkCapabilities(net) ?: continue
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            ) {
                val hasIpv4 = cm.getLinkProperties(net)?.linkAddresses?.any {
                    it.address is Inet4Address && !it.address.isLoopbackAddress
                } == true
                if (hasIpv4) {
                    return net
                } else if (bestWifi == null) {
                    bestWifi = net
                }
            }
        }
        return bestWifi
    }

    fun findWifiNetworkNeedingProcessBind(cm: ConnectivityManager): Pair<Network, Boolean>? {
        val active = cm.activeNetwork
        val activeCaps = active?.let { cm.getNetworkCapabilities(it) }
        val activeIsWifiOrEth = activeCaps != null && (
            activeCaps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                activeCaps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            )
        val chosen = findBestWifiNetwork(cm) ?: return null
        return chosen to !activeIsWifiOrEth
    }

    fun getAllLocalLanInterfaces(): List<LocalLanInterface> {
        return runCatching {
            val interfaces = Collections.list(NetworkInterface.getNetworkInterfaces())
            val results = mutableListOf<Pair<Int, LocalLanInterface>>()
            for (intf in interfaces) {
                if (!intf.isUp || intf.isLoopback || intf.isVirtual) continue
                val name = intf.name.lowercase()
                // Skip obvious cellular/VPN tun interfaces when looking for LAN/Hotspot adapters
                if (name.startsWith("rmnet") || name.startsWith("ccmni") || name.startsWith("pdp")) continue
                val baseApName = name.startsWith("ap") ||
                    name.startsWith("swlan") ||
                    name.contains("softap") ||
                    name.startsWith("rndis")
                for (ifAddr in intf.interfaceAddresses) {
                    val addr = ifAddr.address
                    if (addr is Inet4Address && !addr.isLoopbackAddress && isPrivateOrLinkLocalLanIp(addr)) {
                        val ip = addr.hostAddress ?: continue
                        val isHotspotSubnet = ip.startsWith("192.168.43.") ||
                            ip.startsWith("192.168.49.") ||
                            ip.startsWith("192.168.137.")
                        // HyperOS Dual-Wi-Fi uses wlan1 as a secondary STA on normal router subnets
                        val isAp = baseApName || isHotspotSubnet || (name.startsWith("wlan1") && isHotspotSubnet)
                        val priority = when {
                            name.startsWith("wlan0") && !isAp -> 0
                            name.startsWith("wlan") && !isAp -> 1
                            name.startsWith("eth") -> 2
                            isAp -> 3
                            else -> 4
                        }
                        val bcast = ifAddr.broadcast?.hostAddress
                            ?: computeFallbackBroadcast(ip, ifAddr.networkPrefixLength.toInt())
                        results.add(
                            priority to LocalLanInterface(
                                interfaceName = intf.name,
                                ipAddress = ip,
                                broadcastAddress = bcast,
                                isHotspotOrAp = isAp
                            )
                        )
                    }
                }
            }
            results.sortedBy { it.first }.map { it.second }.distinctBy { it.ipAddress }
        }.getOrDefault(emptyList())
    }

    fun getLocalLanIpAddress(): String {
        return getAllLocalLanInterfaces().firstOrNull()?.ipAddress ?: "0.0.0.0"
    }

    fun getBroadcastAddresses(): List<String> {
        val directed = getAllLocalLanInterfaces().mapNotNull { it.broadcastAddress }
        return (directed + "255.255.255.255").distinct()
    }

    fun isHotspotInterfaceActive(): Boolean {
        return getAllLocalLanInterfaces().any { it.isHotspotOrAp }
    }

    private fun isPrivateOrLinkLocalLanIp(addr: Inet4Address): Boolean {
        if (addr.isSiteLocalAddress) return true
        val bytes = addr.address
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        // Include 100.64.0.0/10 shared/campus space only as non-cellular, and 169.254.0.0/16
        return (b0 == 169 && b1 == 254) || (b0 == 100 && b1 in 64..127)
    }

    internal fun computeFallbackBroadcast(ip: String, prefixLength: Int): String? {
        if (prefixLength !in 1..30) return null
        val parts = ip.split('.')
        if (parts.size != 4) return null
        var addrInt = 0
        for (p in parts) {
            val v = p.toIntOrNull() ?: return null
            if (v !in 0..255) return null
            addrInt = (addrInt shl 8) or v
        }
        val mask = (-1) shl (32 - prefixLength)
        val bcast = addrInt or mask.inv()
        return "${(bcast ushr 24) and 0xFF}.${(bcast ushr 16) and 0xFF}.${(bcast ushr 8) and 0xFF}.${bcast and 0xFF}"
    }

    fun generateQrCodeBitmap(content: String, sizePx: Int = 512): Bitmap? {
        return runCatching {
            val hints = mapOf(EncodeHintType.MARGIN to 1)
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            for (x in 0 until sizePx) {
                for (y in 0 until sizePx) {
                    bitmap.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
                }
            }
            bitmap
        }.getOrNull()
    }
}
