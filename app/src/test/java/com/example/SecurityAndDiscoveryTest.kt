package com.example

import com.example.core.model.BandwidthMode
import com.example.core.model.DeviceRole
import com.example.core.model.PeerDevice
import com.example.core.model.SignalingMessage
import com.example.core.model.SignalingType
import com.example.data.repository.mergeDiscoveredPeerMaps
import com.example.network.discovery.NetworkUtils
import com.example.network.discovery.NsdDiscoveryManager
import com.example.network.security.LanSecurityManager
import com.example.network.signaling.SignalingEngine
import com.example.network.transfer.LanTransferEngine
import com.example.network.tv.WebPortalHtml
import com.example.webrtc.LanWebRtcManager
import com.example.webrtc.SdpLatencyTuner
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.security.MessageDigest
import kotlin.io.path.createTempDirectory
import kotlin.random.Random

class SecurityAndDiscoveryTest {

    @Test
    fun lanSecuritySignsVerifiesAndRejectsTamperedOrReplayedMessages() {
        val senderSec = LanSecurityManager(initialPasscode = "4829")
        val receiverSec = LanSecurityManager(initialPasscode = "4829")

        val raw = SignalingMessage(
            type = SignalingType.CALL_REQUEST,
            senderId = "phone-1",
            senderName = "Living Room",
            senderIp = "192.168.43.1",
            senderPort = 8989,
            callId = "call-123"
        )
        val signed = senderSec.signMessage(raw)
        assertNotNull(signed.sigNonce)
        assertNotNull(signed.sigHmac)

        assertTrue(receiverSec.verifyIncomingMessage(signed))
        // Replay with same nonce must fail
        assertFalse(receiverSec.verifyIncomingMessage(signed))

        // Tampered payload must fail HMAC
        val tampered = signed.copy(callId = "call-evil", sigNonce = "new-nonce-99")
        assertFalse(receiverSec.verifyIncomingMessage(tampered))

        // Stale timestamp outside +/- 180s skew must fail
        val expired = senderSec.signMessage(raw)
        assertFalse(
            receiverSec.verifyIncomingMessage(
                expired,
                nowMs = expired.timestamp + 400_000L
            )
        )

        // Wrong network PIN must fail
        val wrongPinReceiver = LanSecurityManager(initialPasscode = "9999")
        val fresh = senderSec.signMessage(raw)
        assertFalse(wrongPinReceiver.verifyIncomingMessage(fresh))
    }

    @Test
    fun portalTokenValidationRotationMediaIdsAndRateLimitingWork() {
        val sec = LanSecurityManager()
        val firstToken = sec.portalToken
        assertTrue(sec.validatePortalToken(firstToken))
        assertFalse(sec.validatePortalToken("wrong-token"))
        assertFalse(sec.validatePortalToken(null))

        val secondToken = sec.rotatePortalToken()
        assertNotEquals(firstToken, secondToken)
        assertFalse(sec.validatePortalToken(firstToken))
        assertTrue(sec.validatePortalToken(secondToken))

        val appended = sec.appendTokenToUrl("https://192.168.1.5:8443/call")
        assertTrue(appended.endsWith("?token=$secondToken"))

        assertTrue(sec.isValidMediaId("media_abc12345"))
        assertFalse(sec.isValidMediaId("../etc/passwd"))
        assertFalse(sec.isValidMediaId("bad/id"))
        assertFalse(sec.isValidMediaId("short"))

        val query = sec.buildSignedMediaQuery("media_abc12345", nowMs = 1_700_000_000_000L)
        val params = query.split("&").associate {
            val idx = it.indexOf('=')
            it.substring(0, idx) to it.substring(idx + 1)
        }
        assertTrue(
            sec.verifyMediaRequest(
                mediaId = "media_abc12345",
                tsStr = params["ts"],
                nonce = params["nonce"],
                sig = params["sig"],
                nowMs = 1_700_000_005_000L
            )
        )
        assertFalse(
            sec.verifyMediaRequest(
                mediaId = "media_different",
                tsStr = params["ts"],
                nonce = params["nonce"],
                sig = params["sig"],
                nowMs = 1_700_000_005_000L
            )
        )

        val t = 1_700_000_000_000L
        assertTrue(sec.allowRequestFrom("10.0.0.5", maxRequestsPer10Sec = 2, nowMs = t))
        assertTrue(sec.allowRequestFrom("10.0.0.5", maxRequestsPer10Sec = 2, nowMs = t + 100))
        assertFalse(sec.allowRequestFrom("10.0.0.5", maxRequestsPer10Sec = 2, nowMs = t + 200))
        // Localhost always permitted
        assertTrue(sec.allowRequestFrom("127.0.0.1", maxRequestsPer10Sec = 1, nowMs = t + 300))
    }

    @Test
    fun networkUtilsParsesHotspotAndConnectLinksAndComputesSubnets() {
        val link = NetworkUtils.buildPeerConnectLink(
            ip = "192.168.43.1",
            port = 8991,
            deviceId = "dev-host-1",
            nickname = "Mom Phone"
        )
        assertTrue(link.startsWith("hearthlink://connect?"))
        val parsedLink = NetworkUtils.parseConnectInput(link)
        assertNotNull(parsedLink)
        assertEquals("192.168.43.1", parsedLink?.ip)
        assertEquals(8991, parsedLink?.port)
        assertEquals("dev-host-1", parsedLink?.deviceId)
        assertEquals("Mom Phone", parsedLink?.nickname)

        val httpConnect = NetworkUtils.buildShareableHttpConnectLink(
            ip = "192.168.43.1",
            httpPort = 8080,
            signalingPort = 8991,
            deviceId = "dev-host-1",
            nickname = "Mom Phone"
        )
        assertTrue(httpConnect.startsWith("http://192.168.43.1:8080/connect?"))
        val parsedHttpConnect = NetworkUtils.parseConnectInput(httpConnect)
        assertNotNull(parsedHttpConnect)
        assertEquals("192.168.43.1", parsedHttpConnect?.ip)
        assertEquals(8991, parsedHttpConnect?.port)
        assertEquals("dev-host-1", parsedHttpConnect?.deviceId)
        assertEquals("Mom Phone", parsedHttpConnect?.nickname)

        val parsedPortal = NetworkUtils.parseConnectInput("https://10.24.8.15:8443/call?token=abc")
        assertNotNull(parsedPortal)
        assertEquals("10.24.8.15", parsedPortal?.ip)
        assertNull(parsedPortal?.port)

        assertEquals("192.168.43.255", NetworkUtils.computeFallbackBroadcast("192.168.43.1", 24))
        assertEquals("172.16.255.255", NetworkUtils.computeFallbackBroadcast("172.16.4.9", 16))
        assertNull(NetworkUtils.computeFallbackBroadcast("192.168.1.1", 32))
    }

    @Test
    fun screenShareDimensionsAlignTo16PxMacroblocks() {
        val samples = listOf(
            1080 to 2400,
            1440 to 3120,
            720 to 1520,
            1920 to 1080,
            240 to 300
        )
        samples.forEach { (w, h) ->
            val (outW, outH) = LanWebRtcManager.alignScreenShareDimensions(w, h)
            assertEquals("Width $outW not multiple of 16", 0, outW % 16)
            assertEquals("Height $outH not multiple of 16", 0, outH % 16)
            assertTrue("Width $outW below minimum 320", outW >= 320)
            assertTrue("Height $outH below minimum 320", outH >= 320)
        }
    }

    @Test
    fun webPortalHtmlIncludesTapToHideFullscreenAndTokenForwarding() {
        val callHtml = WebPortalHtml.buildCallPortalHtml("Kitchen", 8443)
        assertTrue(callHtml.contains("controls-hidden"))
        assertTrue(callHtml.contains("onStageTap"))
        assertTrue(callHtml.contains("toggleFullscreen"))
        assertTrue(callHtml.contains("tokenQs"))
        assertTrue(callHtml.contains("/web-ws"))

        val babyHtml = WebPortalHtml.buildBabyPortalHtml("Nursery", 8443)
        assertTrue(babyHtml.contains("controls-hidden"))
        assertTrue(babyHtml.contains("toggleStageOverlay"))
        assertTrue(babyHtml.contains("toggleBabyFullscreen"))
        assertTrue(babyHtml.contains("btnSwitchBabyCam"))
        assertTrue(babyHtml.contains("camFacingBadge"))
        assertTrue(babyHtml.contains("SWITCH_CAMERA"))
        assertTrue(babyHtml.contains("tokenQs"))
        assertTrue(babyHtml.contains("/baby-ws"))

        val tvHtml = WebPortalHtml.buildTvReceiverHtml("TV")
        assertTrue(tvHtml.contains("controls-hidden"))
        assertTrue(tvHtml.contains("tokenQs"))
        assertTrue(tvHtml.contains("/tv-ws"))
    }

    @Test
    fun signedTransferQueryVerifiesRangeAndRejectsTamperingOrExpiry() {
        val sec = LanSecurityManager(initialPasscode = "7711")
        val now = 1_750_000_000_000L
        val q = sec.buildSignedTransferQuery(
            mediaId = "movie_10gb_clip",
            offset = 4_194_304L,
            length = 4_194_304L,
            nowMs = now
        )
        val params = q.split("&").associate {
            val idx = it.indexOf('=')
            it.substring(0, idx) to it.substring(idx + 1)
        }
        assertTrue(
            sec.verifyTransferRequest(
                mediaId = "movie_10gb_clip",
                offset = 4_194_304L,
                length = 4_194_304L,
                tsStr = params["ts"],
                nonce = params["nonce"],
                sig = params["sig"],
                nowMs = now + 60_000L
            )
        )
        // Tampered byte offset must fail
        assertFalse(
            sec.verifyTransferRequest(
                mediaId = "movie_10gb_clip",
                offset = 0L,
                length = 4_194_304L,
                tsStr = params["ts"],
                nonce = params["nonce"],
                sig = params["sig"],
                nowMs = now + 60_000L
            )
        )
        // Past 30-minute transfer window must fail
        assertFalse(
            sec.verifyTransferRequest(
                mediaId = "movie_10gb_clip",
                offset = 4_194_304L,
                length = 4_194_304L,
                tsStr = params["ts"],
                nonce = params["nonce"],
                sig = params["sig"],
                nowMs = now + 2_000_000L
            )
        )
    }

    @Test
    fun parallelLanTransferStreamsMultiChunkFileOverLoopbackWithIntegrity() = runBlocking {
        val tempDir = createTempDirectory("hearthlink_xfer_test").toFile()
        val serverSec = LanSecurityManager(initialPasscode = "2026")
        val clientSec = LanSecurityManager(initialPasscode = "2026")
        val wrongSec = LanSecurityManager(initialPasscode = "0000")

        val server = LanTransferEngine(context = null, securityManager = serverSec)
        val client = LanTransferEngine(context = null, securityManager = clientSec)
        val wrongClient = LanTransferEngine(context = null, securityManager = wrongSec)

        try {
            // 9.25 MB across 3 parallel chunks (4 MB + 4 MB + 1.25 MB)
            val totalSize = 9 * 1024 * 1024 + 256 * 1024
            val sourceBytes = ByteArray(totalSize)
            Random(42).nextBytes(sourceBytes)
            val srcFile = File(tempDir, "sample_movie.bin").apply { writeBytes(sourceBytes) }

            val mediaId = "media_test_movie_1"
            server.registerFileSource(mediaId, srcFile)

            var boundPort = 0
            server.startServer(preferredPort = 18992) { port -> boundPort = port }
            assertTrue("Expected bound port > 0", boundPort > 0)

            val receivedBaos = ByteArrayOutputStream(totalSize)
            val ok = client.downloadParallel(
                messageId = "msg-movie-1",
                host = "127.0.0.1",
                port = boundPort,
                mediaId = mediaId,
                totalBytes = totalSize.toLong(),
                openOutputStream = { receivedBaos }
            )
            assertTrue("Parallel download should succeed", ok)

            val downloaded = receivedBaos.toByteArray()
            assertEquals(totalSize, downloaded.size)
            val sha = MessageDigest.getInstance("SHA-256")
            val srcHash = sha.digest(sourceBytes)
            val dstHash = sha.digest(downloaded)
            assertArrayEquals(srcHash, dstHash)

            // Wrong passcode client must be rejected with 401
            val rejectedBaos = ByteArrayOutputStream()
            val badOk = wrongClient.downloadParallel(
                messageId = "msg-movie-bad",
                host = "127.0.0.1",
                port = boundPort,
                mediaId = mediaId,
                totalBytes = totalSize.toLong(),
                openOutputStream = { rejectedBaos }
            )
            assertFalse("Wrong passcode transfer must fail", badOk)
        } finally {
            server.stopServer()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun nsdSelectsIpv4OverIpv6AndDropsIpv6OnlyRecords() {
        val ipv6Only = InetAddress.getByName("fe80::1a2b:3c4d:5e6f:7081")
        val ipv4Lan = InetAddress.getByName("192.168.1.45")
        val loopbackV4 = InetAddress.getByName("127.0.0.1")

        assertEquals(
            "192.168.1.45",
            NsdDiscoveryManager.selectPreferredIpv4Host(listOf(ipv6Only, loopbackV4, ipv4Lan), ipv6Only)
        )
        assertEquals(
            "192.168.1.45",
            NsdDiscoveryManager.selectPreferredIpv4Host(listOf(ipv6Only), ipv4Lan)
        )
        assertNull(
            NsdDiscoveryManager.selectPreferredIpv4Host(listOf(ipv6Only), ipv6Only)
        )
    }

    @Test
    fun mergeDiscoveredPeerMapsPreventsIpv6PoisoningAndHonorsFreshness() {
        val udpPeer = PeerDevice(
            deviceId = "poco-m7",
            nickname = "Poco M7",
            ipAddress = "192.168.1.22",
            port = 8989,
            role = DeviceRole.INTERCOM,
            isSaved = false,
            isOnline = true,
            lastSeenAt = 2_000L
        )
        val poisonedNsd = udpPeer.copy(
            ipAddress = "fe80::1234:5678:9abc:def0%wlan0",
            lastSeenAt = 5_000L
        )
        val mergedPoison = mergeDiscoveredPeerMaps(
            nsdMap = mapOf("poco-m7" to poisonedNsd),
            udpMap = mapOf("poco-m7" to udpPeer)
        )
        assertEquals("192.168.1.22", mergedPoison["poco-m7"]?.ipAddress)

        val newerNsd = udpPeer.copy(ipAddress = "192.168.1.33", lastSeenAt = 9_000L)
        val mergedNewer = mergeDiscoveredPeerMaps(
            nsdMap = mapOf("poco-m7" to newerNsd),
            udpMap = mapOf("poco-m7" to udpPeer)
        )
        assertEquals("192.168.1.33", mergedNewer["poco-m7"]?.ipAddress)
    }

    @Test
    fun networkUtilsNormalizesIpv4MappedIpv6AndFormatsUrlsSafely() {
        assertEquals("192.168.1.18", NetworkUtils.extractCleanIpv4("::ffff:192.168.1.18"))
        assertEquals("192.168.1.18", NetworkUtils.extractCleanIpv4("[192.168.1.18]"))
        assertNull(NetworkUtils.extractCleanIpv4("fe80::1234%wlan0"))
        assertNull(NetworkUtils.extractCleanIpv4("0.0.0.0"))
        assertEquals("192.168.1.18", NetworkUtils.formatHostForUrl("::ffff:192.168.1.18"))
        assertEquals("[fe80::1%25wlan0]", NetworkUtils.formatHostForUrl("fe80::1%wlan0"))
    }

    @Test
    fun signalingEngineDeliversCallAndChatViaHttpFallbackAndWebSocketOnLoopback() = runBlocking {
        val receiver = SignalingEngine(LanSecurityManager(initialPasscode = "1234"))
        val sender = SignalingEngine(LanSecurityManager(initialPasscode = "1234"))
        val boundDeferred = kotlinx.coroutines.CompletableDeferred<Int>()
        receiver.startServer(port = 19890) { boundPort ->
            boundDeferred.complete(boundPort)
        }
        try {
            val port = withTimeoutOrNull(5000L) { boundDeferred.await() }
            assertNotNull("Server should bind on loopback", port)
            val boundPort = port!!
            assertTrue(receiver.pingPeer("127.0.0.1", boundPort))

            val callWaiter = kotlinx.coroutines.CompletableDeferred<SignalingMessage>()
            val collector = launch {
                val pkt = receiver.incomingMessages.first { it.message.type == SignalingType.CALL_REQUEST }
                callWaiter.complete(pkt.message)
            }
            delay(80)
            val callOk = sender.sendMessage(
                targetIp = "127.0.0.1",
                targetPort = boundPort,
                message = SignalingMessage(
                    type = SignalingType.CALL_REQUEST,
                    senderId = "poco-1",
                    senderName = "Poco M7",
                    senderIp = "127.0.0.1",
                    senderPort = 8989,
                    callId = "call-http-1",
                    isVideo = true
                )
            )
            assertTrue("CALL_REQUEST via HTTP /signal should succeed", callOk)
            val receivedCall = withTimeoutOrNull(3000L) { callWaiter.await() }
            assertEquals("call-http-1", receivedCall?.callId)
            collector.cancel()

            val chatWaiter = kotlinx.coroutines.CompletableDeferred<SignalingMessage>()
            val chatCollector = launch {
                val pkt = receiver.incomingMessages.first { it.message.type == SignalingType.CHAT_MESSAGE }
                chatWaiter.complete(pkt.message)
            }
            delay(50)
            val chatOk = sender.sendMessage(
                targetIp = "127.0.0.1",
                targetPort = boundPort,
                message = SignalingMessage(
                    type = SignalingType.CHAT_MESSAGE,
                    senderId = "poco-1",
                    senderName = "Poco M7",
                    senderIp = "127.0.0.1",
                    senderPort = 8989,
                    messageId = "msg-1",
                    chatText = "Salam"
                )
            )
            assertTrue("CHAT_MESSAGE via HTTP /signal should succeed", chatOk)
            val receivedChat = withTimeoutOrNull(3000L) { chatWaiter.await() }
            assertEquals("Salam", receivedChat?.chatText)
            chatCollector.cancel()
        } finally {
            receiver.stopServer()
            sender.stopServer()
        }
    }

    @Test
    fun sdpLatencyTunerPrioritizesH264AndTunesLanBitrateAndOpus() {
        val sampleSdp = listOf(
            "v=0",
            "o=- 12345 2 IN IP4 127.0.0.1",
            "s=-",
            "t=0 0",
            "m=audio 9 UDP/TLS/RTP/SAVPF 111 0",
            "c=IN IP4 192.168.1.10",
            "a=rtpmap:111 opus/48000/2",
            "a=fmtp:111 minptime=20;useinbandfec=1",
            "m=video 9 UDP/TLS/RTP/SAVPF 96 97 98 99 102 103",
            "c=IN IP4 192.168.1.10",
            "a=rtpmap:96 VP8/90000",
            "a=rtpmap:97 rtx/90000",
            "a=fmtp:97 apt=96",
            "a=rtpmap:98 VP9/90000",
            "a=rtpmap:99 rtx/90000",
            "a=fmtp:99 apt=98",
            "a=rtpmap:102 H264/90000",
            "a=fmtp:102 level-asymmetry-allowed=1;packetization-mode=1;profile-level-id=42e01f",
            "a=rtpmap:103 rtx/90000",
            "a=fmtp:103 apt=102"
        ).joinToString("\r\n") + "\r\n"

        val tuned = SdpLatencyTuner.optimizeForLanLowLatency(
            sdp = sampleSdp,
            targetVideoMaxBitrateBps = BandwidthMode.STANDARD_720P.maxBitrateBps
        )
        val lines = tuned.split("\r\n")
        val mVideo = lines.first { it.startsWith("m=video ") }
        assertEquals("m=video 9 UDP/TLS/RTP/SAVPF 102 103 96 97 98 99", mVideo)
        assertTrue(lines.contains("b=AS:3500"))
        assertTrue(lines.any { it.startsWith("a=fmtp:111 ") && it.contains("minptime=10") })
        assertTrue(lines.any { it.startsWith("a=fmtp:102 ") && it.contains("x-google-start-bitrate=2800") && it.contains("x-google-max-bitrate=3500") })
        assertTrue(lines.any { it.startsWith("a=fmtp:96 ") && it.contains("x-google-start-bitrate=2800") })
        assertEquals(30, BandwidthMode.STANDARD_720P.fps)
        assertEquals(30, BandwidthMode.BALANCED_480P.fps)
    }

    @Test
    fun signalingEngineFallsBackToUdpSignalingAndRejectsReplayOrWrongPin() = runBlocking {
        val sender = SignalingEngine(LanSecurityManager(initialPasscode = "4829"))
        val receiver = SignalingEngine(LanSecurityManager(initialPasscode = "4829"))
        val wrongPinReceiver = SignalingEngine(LanSecurityManager(initialPasscode = "0000"))

        var capturedSignedJson: String? = null
        sender.udpSignalingSender = { _, rawJson ->
            capturedSignedJson = rawJson
            true
        }

        val delivered = sender.sendMessage(
            targetIp = "127.0.0.1",
            targetPort = 19997,
            message = SignalingMessage(
                type = SignalingType.CALL_REQUEST,
                senderId = "poco-m7-1",
                senderName = "Poco M7",
                senderIp = "127.0.0.1",
                senderPort = 8989,
                callId = "udp-call-1",
                isVideo = true
            )
        )
        assertTrue("Call request should succeed via UDP relay fallback when TCP 19997 refuses", delivered)
        val rawJson = capturedSignedJson
        assertNotNull("Signed payload should be handed to udpSignalingSender", rawJson)

        val waiter = kotlinx.coroutines.CompletableDeferred<SignalingMessage>()
        val collector = launch {
            val pkt = receiver.incomingMessages.first { it.message.type == SignalingType.CALL_REQUEST }
            waiter.complete(pkt.message)
        }
        delay(40)
        assertTrue(receiver.ingestExternalSignalingJson(rawJson!!, "192.168.1.44"))
        val received = withTimeoutOrNull(2000L) { waiter.await() }
        assertEquals("udp-call-1", received?.callId)
        collector.cancel()

        assertFalse("Duplicate UDP signaling packet must be rejected as replay", receiver.ingestExternalSignalingJson(rawJson, "192.168.1.44"))
        assertFalse("Wrong PIN receiver must reject UDP signaling packet", wrongPinReceiver.ingestExternalSignalingJson(rawJson, "192.168.1.44"))
    }
}
