package com.example

import com.example.network.discovery.LanPortAllocator
import com.example.network.discovery.NetworkUtils
import com.example.network.signaling.SignalingEngine
import com.example.network.tv.LanTlsProxy
import com.example.network.tv.TvCastServer
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class PortFallbackTest {

    @Test
    fun lanPortAllocatorSkipsOccupiedAndExcludedPorts() {
        ServerSocket(0, 1, InetAddress.getByName("0.0.0.0")).use { sock1 ->
            val occupied = sock1.localPort
            val allocated = LanPortAllocator.findAvailablePort(
                preferredPort = occupied,
                maxAttempts = 20,
                excludedPorts = setOf(occupied + 1)
            )
            assertNotEquals(occupied, allocated)
            assertNotEquals(occupied + 1, allocated)
            assertTrue(allocated >= occupied + 2)
        }
    }

    @Test
    fun parseIpv4AndPortHandlesPlainAndPortedInputs() {
        assertEquals("192.168.1.14" to null, NetworkUtils.parseIpv4AndPort("192.168.1.14"))
        assertEquals("192.168.1.14" to 8990, NetworkUtils.parseIpv4AndPort("192.168.1.14:8990"))
        assertNull(NetworkUtils.parseIpv4AndPort("192.168.1.999"))
        assertNull(NetworkUtils.parseIpv4AndPort("192.168.1.14:99999"))
        assertNull(NetworkUtils.parseIpv4AndPort("192.168.1.14:abc"))
    }

    @Test
    fun signalingServerFallsBackWhenPreferredPortIsOccupied() = runBlocking {
        ServerSocket(0, 1, InetAddress.getByName("0.0.0.0")).use { blocker ->
            val occupiedPort = blocker.localPort
            val engine = SignalingEngine()
            val boundLatch = CountDownLatch(1)
            var reportedPort = -1
            try {
                engine.startServer(port = occupiedPort) { bound ->
                    reportedPort = bound
                    boundLatch.countDown()
                }
                assertTrue("Timed out waiting for signaling server fallback bind", boundLatch.await(8, TimeUnit.SECONDS))
                assertTrue(engine.isServerRunning.value)
                assertNotEquals(occupiedPort, engine.activePort.value)
                assertEquals(reportedPort, engine.activePort.value)

                val reachable = withTimeout(4000) {
                    engine.pingPeer("127.0.0.1", engine.activePort.value)
                }
                assertTrue("Expected pingPeer to succeed on fallback port ${engine.activePort.value}", reachable)
            } finally {
                engine.stopServer()
            }
        }
    }

    @Test
    fun tvCastServerFallsBackWhenPreferredHttpPortIsOccupied() = runBlocking {
        ServerSocket(0, 1, InetAddress.getByName("0.0.0.0")).use { httpBlocker ->
            val occupiedHttpPort = httpBlocker.localPort
            val tvServer = TvCastServer()
            try {
                tvServer.start(
                    callerName = "TestPhone",
                    port = occupiedHttpPort,
                    lanIp = "127.0.0.1"
                )
                val deadline = System.currentTimeMillis() + 8000L
                while ((!tvServer.isRunning.value || tvServer.latestCertMissingForTest()) && System.currentTimeMillis() < deadline) {
                    Thread.sleep(50)
                }
                assertTrue("TvCastServer failed to start on fallback port", tvServer.isRunning.value)
                assertNotEquals(occupiedHttpPort, tvServer.activeHttpPort.value)
                assertFalse(tvServer.activeHttpPort.value <= 0)

                val unauthConn = URL("http://127.0.0.1:${tvServer.activeHttpPort.value}/call").openConnection() as HttpURLConnection
                unauthConn.connectTimeout = 3000
                unauthConn.readTimeout = 3000
                assertEquals(401, unauthConn.responseCode)
                unauthConn.disconnect()

                val tokenizedUrl = tvServer.securityManager.appendTokenToUrl(
                    "http://127.0.0.1:${tvServer.activeHttpPort.value}/call"
                )
                val conn = URL(tokenizedUrl).openConnection() as HttpURLConnection
                conn.connectTimeout = 3000
                conn.readTimeout = 3000
                assertEquals(200, conn.responseCode)
                val html = conn.inputStream.bufferedReader().use { it.readText() }
                assertTrue("Expected dynamic HTTPS port in portal HTML", html.contains(":${tvServer.activeHttpsPort.value}"))
                conn.disconnect()
            } finally {
                tvServer.stop()
            }
        }
    }

    @Test
    fun tlsProxyFallsBackWhenPreferredHttpsPortIsOccupied() {
        ServerSocket(0, 1, InetAddress.getByName("0.0.0.0")).use { httpsBlocker ->
            val occupiedHttpsPort = httpsBlocker.localPort
            val proxy = LanTlsProxy(preferredHttpsPort = occupiedHttpsPort, targetHttpPort = 8080)
            try {
                proxy.startOrUpdateIp(lanIp = "127.0.0.1", targetPort = 8080)
                val deadline = System.currentTimeMillis() + 8000L
                while (proxy.latestCertDer == null && System.currentTimeMillis() < deadline) {
                    Thread.sleep(50)
                }
                val deadlinePort = System.currentTimeMillis() + 4000L
                while (proxy.activeHttpsPort.value == occupiedHttpsPort && System.currentTimeMillis() < deadlinePort) {
                    Thread.sleep(50)
                }
                assertNotEquals(occupiedHttpsPort, proxy.activeHttpsPort.value)
                assertTrue(proxy.activeHttpsPort.value > 0)
            } finally {
                proxy.stop()
            }
        }
    }

    private fun TvCastServer.latestCertMissingForTest(): Boolean = activeHttpsPort.value <= 0
}
