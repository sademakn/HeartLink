package com.example.network.tv

import android.util.Log
import com.example.network.discovery.LanPortAllocator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.math.BigInteger
import java.net.InetAddress
import java.net.Socket
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket

/**
 * Pure-Kotlin / Java-stdlib TLS reverse proxy (HTTPS + WSS on 8443+ -> HTTP + WS on 127.0.0.1:targetHttpPort).
 * Automatically falls back to the next free port (8444, 8445, ...) if the preferred port is occupied.
 */
class LanTlsProxy(
    private val preferredHttpsPort: Int = DEFAULT_HTTPS_PORT,
    @Volatile private var targetHttpPort: Int = TvCastServer.TV_PORT
) {
    companion object {
        private const val TAG = "LanTlsProxy"
        const val DEFAULT_HTTPS_PORT = 8443
        private const val MAX_PORT_ATTEMPTS = 64
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var serverSocket: SSLServerSocket? = null

    @Volatile
    private var acceptJob: Job? = null

    @Volatile
    private var currentCertIp: String = ""

    @Volatile
    private var currentExcludedPorts: Set<Int> = emptySet()

    private val _activeHttpsPort = MutableStateFlow(preferredHttpsPort)
    val activeHttpsPort: StateFlow<Int> = _activeHttpsPort.asStateFlow()

    @Volatile
    var latestCertDer: ByteArray? = null
        private set

    @Synchronized
    fun startOrUpdateIp(
        lanIp: String,
        targetPort: Int = targetHttpPort,
        excludedPorts: Set<Int> = currentExcludedPorts
    ) {
        val cleanIp = lanIp.trim()
        val targetChanged = targetPort != targetHttpPort
        targetHttpPort = targetPort
        currentExcludedPorts = excludedPorts

        if (acceptJob?.isActive == true && !targetChanged && cleanIp == currentCertIp) return
        if (acceptJob?.isActive == true && !targetChanged && (cleanIp.isBlank() || cleanIp == "0.0.0.0")) return

        stop()
        currentCertIp = cleanIp
        acceptJob = scope.launch {
            runCatching {
                val bundle = SelfSignedCertGenerator.createTlsBundle(cleanIp)
                latestCertDer = bundle.certificate.encoded
                val srv = bindWithFallback(bundle.sslContext, preferredHttpsPort, excludedPorts)
                if (srv == null) {
                    Log.e(TAG, "Unable to bind LAN TLS proxy on any port starting at $preferredHttpsPort")
                    return@launch
                }
                val wantedProtocols = srv.supportedProtocols
                    .filter { it == "TLSv1.2" || it == "TLSv1.3" }
                    .toTypedArray()
                if (wantedProtocols.isNotEmpty()) {
                    srv.enabledProtocols = wantedProtocols
                }
                serverSocket = srv
                _activeHttpsPort.value = srv.localPort
                Log.i(TAG, "LAN HTTPS/WSS TLS proxy listening on :${srv.localPort} -> :$targetHttpPort (SAN IP=$cleanIp)")

                while (isActive && !srv.isClosed) {
                    val client = runCatching { srv.accept() as SSLSocket }.getOrNull() ?: break
                    launch { handleTlsClient(client) }
                }
            }.onFailure {
                Log.e(TAG, "Failed running LAN TLS proxy: ${it.message}")
            }
        }
    }

    private fun bindWithFallback(
        sslContext: SSLContext,
        startPort: Int,
        excludedPorts: Set<Int>
    ): SSLServerSocket? {
        val firstCandidate = LanPortAllocator.findAvailablePort(
            preferredPort = startPort,
            maxAttempts = MAX_PORT_ATTEMPTS,
            excludedPorts = excludedPorts
        )
        val candidates = buildList {
            add(firstCandidate)
            for (offset in 0 until MAX_PORT_ATTEMPTS) {
                val p = startPort + offset
                if (p in 1024..65535 && p !in excludedPorts && p != firstCandidate) {
                    add(p)
                }
            }
            add(0) // Ephemeral fallback if entire block is occupied
        }

        val bindAddr = InetAddress.getByName("0.0.0.0")
        for (candidate in candidates) {
            try {
                return sslContext.serverSocketFactory
                    .createServerSocket(candidate, 64, bindAddr) as SSLServerSocket
            } catch (e: IOException) {
                Log.w(TAG, "HTTPS port $candidate unavailable (${e.message}), trying next...")
            }
        }
        return null
    }

    private fun handleTlsClient(client: SSLSocket) {
        var upstream: Socket? = null
        try {
            client.tcpNoDelay = true
            client.soTimeout = 0
            client.startHandshake()

            upstream = Socket("127.0.0.1", targetHttpPort).apply {
                tcpNoDelay = true
                soTimeout = 0
            }

            val cIn = client.inputStream
            val cOut = client.outputStream
            val uIn = upstream.inputStream
            val uOut = upstream.outputStream

            val pumpUpstream = scope.launch {
                pumpStream(cIn, uOut)
                runCatching { upstream.shutdownOutput() }
            }
            pumpStream(uIn, cOut)
            pumpUpstream.cancel()
        } catch (t: Throwable) {
            Log.d(TAG, "TLS client connection closed: ${t.message}")
        } finally {
            runCatching { client.close() }
            runCatching { upstream?.close() }
        }
    }

    private fun pumpStream(input: InputStream, output: OutputStream) {
        val buf = ByteArray(16 * 1024)
        while (true) {
            val read = runCatching { input.read(buf) }.getOrDefault(-1)
            if (read <= 0) break
            try {
                output.write(buf, 0, read)
                output.flush()
            } catch (_: Exception) {
                break
            }
        }
    }

    @Synchronized
    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
    }
}

data class TlsBundle(
    val certificate: X509Certificate,
    val sslContext: SSLContext
)

object SelfSignedCertGenerator {

    fun createTlsBundle(lanIp: String): TlsBundle {
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048, SecureRandom())
        val keyPair = kpg.generateKeyPair()

        val now = System.currentTimeMillis()
        val notBefore = now - 24L * 60L * 60L * 1000L
        // Keep <= 398 days to satisfy strict iOS Safari / macOS TLS lifetime rules
        val notAfter = now + 365L * 24L * 60L * 60L * 1000L
        val serial = BigInteger(63, SecureRandom()).abs().max(BigInteger.ONE)

        val dn = derSeq(
            derSet(
                derSeq(
                    derOid(2, 5, 4, 3), // Common Name
                    derTag(0x0C, "HearthLink Local LAN".toByteArray(Charsets.UTF_8))
                )
            )
        )

        val sanItems = mutableListOf(
            derTag(0x82, "hearthlink.local".toByteArray(Charsets.US_ASCII)),
            derTag(0x82, "localhost".toByteArray(Charsets.US_ASCII)),
            derTag(0x87, byteArrayOf(127, 0, 0, 1))
        )
        runCatching {
            val addr = InetAddress.getByName(lanIp).address
            if (addr.size == 4 && !(addr[0] == 0.toByte() && addr[1] == 0.toByte()) && !addr.contentEquals(byteArrayOf(127, 0, 0, 1))) {
                sanItems.add(derTag(0x87, addr))
            }
        }

        val basicConstraintsExt = derSeq(
            derOid(2, 5, 29, 19),
            byteArrayOf(0x01, 0x01, 0xFF.toByte()), // critical = TRUE
            derOctetString(derSeq(byteArrayOf(0x01, 0x01, 0xFF.toByte()))) // CA:TRUE
        )

        val keyUsageExt = derSeq(
            derOid(2, 5, 29, 15),
            byteArrayOf(0x01, 0x01, 0xFF.toByte()), // critical = TRUE
            derOctetString(derBitString(byteArrayOf(0xA4.toByte()), unusedBits = 2))
        )

        val extKeyUsageExt = derSeq(
            derOid(2, 5, 29, 37),
            derOctetString(derSeq(derOid(1, 3, 6, 1, 5, 5, 7, 3, 1))) // id-kp-serverAuth
        )

        val sanExt = derSeq(
            derOid(2, 5, 29, 17),
            derOctetString(derSeq(*sanItems.toTypedArray()))
        )

        val extensions = derTag(
            0xA3,
            derSeq(basicConstraintsExt, keyUsageExt, extKeyUsageExt, sanExt)
        )

        val tbs = derSeq(
            derTag(0xA0, derInt(BigInteger.valueOf(2))), // X.509 v3
            derInt(serial),
            algIdSha256WithRsa(),
            dn,
            derSeq(derUtcTime(notBefore), derUtcTime(notAfter)),
            dn,
            keyPair.public.encoded,
            extensions
        )

        val signer = Signature.getInstance("SHA256withRSA")
        signer.initSign(keyPair.private)
        signer.update(tbs)
        val signatureBytes = signer.sign()

        val certDer = derSeq(
            tbs,
            algIdSha256WithRsa(),
            derBitString(signatureBytes, unusedBits = 0)
        )

        val cf = CertificateFactory.getInstance("X.509")
        val cert = cf.generateCertificate(ByteArrayInputStream(certDer)) as X509Certificate

        val pass = "hearth".toCharArray()
        val ks = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null, pass)
            setKeyEntry("hearthlink", keyPair.private, pass, arrayOf(cert))
        }
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
            init(ks, pass)
        }
        val sslContext = SSLContext.getInstance("TLS").apply {
            init(kmf.keyManagers, null, SecureRandom())
        }
        return TlsBundle(certificate = cert, sslContext = sslContext)
    }

    private fun algIdSha256WithRsa(): ByteArray = derSeq(
        derOid(1, 2, 840, 113549, 1, 1, 11),
        byteArrayOf(0x05, 0x00) // NULL
    )

    private fun derSeq(vararg parts: ByteArray): ByteArray = derTag(0x30, concat(*parts))
    private fun derSet(vararg parts: ByteArray): ByteArray = derTag(0x31, concat(*parts))
    private fun derInt(value: BigInteger): ByteArray = derTag(0x02, value.toByteArray())
    private fun derOctetString(bytes: ByteArray): ByteArray = derTag(0x04, bytes)
    private fun derBitString(bytes: ByteArray, unusedBits: Int): ByteArray =
        derTag(0x03, byteArrayOf(unusedBits.toByte()) + bytes)

    private fun derUtcTime(millis: Long): ByteArray {
        val fmt = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return derTag(0x17, fmt.format(Date(millis)).toByteArray(Charsets.US_ASCII))
    }

    private fun derOid(vararg arcs: Int): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(40 * arcs[0] + arcs[1])
        for (i in 2 until arcs.size) {
            var v = arcs[i]
            val stack = IntArray(6)
            var len = 0
            do {
                stack[len++] = v and 0x7F
                v = v ushr 7
            } while (v > 0)
            for (j in len - 1 downTo 0) {
                val b = if (j > 0) stack[j] or 0x80 else stack[j]
                out.write(b)
            }
        }
        return derTag(0x06, out.toByteArray())
    }

    private fun derTag(tag: Int, content: ByteArray): ByteArray {
        val len = content.size
        val lenBytes = when {
            len < 128 -> byteArrayOf(len.toByte())
            len <= 0xFF -> byteArrayOf(0x81.toByte(), len.toByte())
            else -> byteArrayOf(0x82.toByte(), (len shr 8).toByte(), (len and 0xFF).toByte())
        }
        return byteArrayOf(tag.toByte()) + lenBytes + content
    }

    private fun concat(vararg parts: ByteArray): ByteArray {
        val total = parts.sumOf { it.size }
        val out = ByteArray(total)
        var pos = 0
        for (p in parts) {
            System.arraycopy(p, 0, out, pos, p.size)
            pos += p.size
        }
        return out
    }
}
