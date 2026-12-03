package com.example

import com.example.network.tv.SelfSignedCertGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import kotlin.concurrent.thread

class LanTlsProxyTest {

    @Test
    fun generatesValidX509CertWithLanIpSanAndCompletesTlsHandshake() {
        val bundle = SelfSignedCertGenerator.createTlsBundle("192.168.1.42")
        val cert = bundle.certificate

        // Verify signature & validity window
        cert.checkValidity()
        cert.verify(cert.publicKey)
        assertEquals(3, cert.version)

        // Verify SAN includes 192.168.1.42 and 127.0.0.1
        val sans = cert.subjectAlternativeNames.orEmpty()
        val ipSans = sans.filter { (it[0] as Int) == 7 }.map { it[1] as String }
        assertTrue("Expected 192.168.1.42 in IP SANs, got $ipSans", ipSans.contains("192.168.1.42"))
        assertTrue("Expected 127.0.0.1 in IP SANs, got $ipSans", ipSans.contains("127.0.0.1"))

        // Perform real TLS server -> client handshake on ephemeral localhost port
        val serverSocket = bundle.sslContext.serverSocketFactory
            .createServerSocket(0, 1, InetAddress.getByName("127.0.0.1")) as SSLServerSocket
        val port = serverSocket.localPort

        var serverReceived: String? = null
        val serverThread = thread {
            val client = serverSocket.accept() as SSLSocket
            client.use { s ->
                val line = s.inputStream.bufferedReader().readLine()
                serverReceived = line
                s.outputStream.write("OK\n".toByteArray())
                s.outputStream.flush()
            }
            serverSocket.close()
        }

        val trustAll = arrayOf<TrustManager>(object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        })
        val clientCtx = SSLContext.getInstance("TLS").apply { init(null, trustAll, null) }
        val clientSocket = clientCtx.socketFactory.createSocket("127.0.0.1", port) as SSLSocket
        val clientReply = clientSocket.use { s ->
            s.startHandshake()
            s.outputStream.write("PING\n".toByteArray())
            s.outputStream.flush()
            s.inputStream.bufferedReader().readLine()
        }

        serverThread.join(3000)
        assertEquals("PING", serverReceived)
        assertEquals("OK", clientReply)
    }
}
