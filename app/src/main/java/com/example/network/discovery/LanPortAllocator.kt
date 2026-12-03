package com.example.network.discovery

import java.net.InetSocketAddress
import java.net.ServerSocket
import java.nio.channels.ServerSocketChannel

object LanPortAllocator {

    /**
     * Finds the first bindable TCP port starting from [preferredPort] up to
     * `preferredPort + maxAttempts - 1`, skipping any ports in [excludedPorts].
     * Falls back to an OS-assigned ephemeral port if the entire range is occupied.
     */
    fun findAvailablePort(
        preferredPort: Int,
        maxAttempts: Int = 64,
        excludedPorts: Set<Int> = emptySet()
    ): Int {
        val start = preferredPort.coerceIn(1024, 65535)
        for (offset in 0 until maxAttempts) {
            val candidate = start + offset
            if (candidate > 65535) break
            if (candidate in excludedPorts) continue
            if (isTcpPortAvailable(candidate)) {
                return candidate
            }
        }
        return runCatching {
            ServerSocket(0).use { it.localPort }
        }.getOrDefault(start)
    }

    fun isTcpPortAvailable(port: Int): Boolean {
        if (port !in 1..65535) return false
        return runCatching {
            ServerSocketChannel.open().use { channel ->
                channel.bind(InetSocketAddress("0.0.0.0", port), 1)
            }
            true
        }.getOrDefault(false)
    }
}
