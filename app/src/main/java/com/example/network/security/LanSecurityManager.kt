package com.example.network.security

import com.example.core.model.SignalingMessage
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Collections
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Cryptographic security helper for LAN/campus signaling, media downloads, and Web Portal URLs.
 * - Uses CSPRNG [SecureRandom] for portal access tokens and per-message nonces.
 * - Uses HMAC-SHA256 + anti-replay timestamp/nonce window for signaling & media URLs.
 * - Uses constant-time [MessageDigest.isEqual] for all token and MAC comparisons.
 */
class LanSecurityManager(
    initialPasscode: String = ""
) {
    companion object {
        private const val TAG = "LanSecurityManager"
        private const val OPEN_LAN_DOMAIN_SECRET = "hearthlink-open-lan-domain-v1"
        private const val MAX_CLOCK_SKEW_MS = 180_000L // +/- 3 minutes
        private const val MAX_SEEN_NONCES = 2048
        private val SAFE_MEDIA_ID_REGEX = Regex("^[a-zA-Z0-9_-]{8,64}$")
    }

    private val random = SecureRandom()

    @Volatile
    private var passcode: String = initialPasscode.trim()

    @Volatile
    var portalToken: String = generateToken(24)
        private set

    private val seenNonces: MutableSet<String> = Collections.synchronizedSet(
        object : LinkedHashMap<String, Boolean>(256, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean {
                return size > MAX_SEEN_NONCES
            }
        }.let { Collections.newSetFromMap(it) }
    )

    private val ipRateBuckets = java.util.concurrent.ConcurrentHashMap<String, RateBucket>()

    private data class RateBucket(
        var windowStartMs: Long,
        var count: Int
    )

    fun setNetworkPasscode(newPasscode: String) {
        passcode = newPasscode.trim().take(64)
        seenNonces.clear()
    }

    fun getNetworkPasscode(): String = passcode

    fun isPasscodeProtected(): Boolean = passcode.isNotEmpty()

    fun rotatePortalToken(): String {
        val next = generateToken(24)
        portalToken = next
        return next
    }

    fun generateToken(numChars: Int = 24): String {
        val bytes = ByteArray(18)
        random.nextBytes(bytes)
        val hex = bytes.joinToString("") { "%02x".format(it) }
        return hex.take(numChars.coerceIn(12, 36))
    }

    fun validatePortalToken(candidate: String?): Boolean {
        val expected = portalToken
        if (candidate.isNullOrBlank() || expected.isBlank()) return false
        return MessageDigest.isEqual(
            expected.toByteArray(Charsets.UTF_8),
            candidate.trim().toByteArray(Charsets.UTF_8)
        )
    }

    fun appendTokenToUrl(baseUrl: String): String {
        val tok = portalToken
        val sep = if (baseUrl.contains('?')) '&' else '?'
        return "$baseUrl${sep}token=$tok"
    }

    fun isValidMediaId(mediaId: String?): Boolean {
        if (mediaId.isNullOrBlank()) return false
        if (mediaId.contains("..") || mediaId.contains('/') || mediaId.contains('\\')) return false
        return SAFE_MEDIA_ID_REGEX.matches(mediaId)
    }

    fun signMessage(message: SignalingMessage): SignalingMessage {
        val nonce = generateToken(16)
        val ts = System.currentTimeMillis()
        val withMeta = message.copy(sigNonce = nonce, timestamp = ts)
        val mac = computeSignalingHmac(withMeta)
        return withMeta.copy(sigHmac = mac)
    }

    fun verifyIncomingMessage(
        message: SignalingMessage,
        nowMs: Long = System.currentTimeMillis(),
        enforceReplayWindow: Boolean = true
    ): Boolean {
        if (message.senderId.isBlank() || message.type.isBlank()) return false
        val nonce = message.sigNonce
        val sig = message.sigHmac
        if (nonce.isNullOrBlank() || sig.isNullOrBlank()) return false

        val skew = kotlin.math.abs(nowMs - message.timestamp)
        if (skew > MAX_CLOCK_SKEW_MS) return false

        val expectedMac = computeSignalingHmac(message)
        val macMatches = MessageDigest.isEqual(
            expectedMac.toByteArray(Charsets.UTF_8),
            sig.toByteArray(Charsets.UTF_8)
        )
        if (!macMatches) return false

        if (enforceReplayWindow) {
            val replayKey = "${message.senderId}:$nonce"
            if (!seenNonces.add(replayKey)) {
                return false
            }
        }
        return true
    }

    fun buildSignedMediaQuery(mediaId: String, nowMs: Long = System.currentTimeMillis()): String {
        val nonce = generateToken(12)
        val sig = computeMediaHmac(mediaId, nowMs, nonce)
        return "ts=$nowMs&nonce=$nonce&sig=$sig"
    }

    fun verifyMediaRequest(
        mediaId: String?,
        tsStr: String?,
        nonce: String?,
        sig: String?,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (!isValidMediaId(mediaId) || mediaId == null) return false
        val ts = tsStr?.toLongOrNull() ?: return false
        if (nonce.isNullOrBlank() || sig.isNullOrBlank()) return false
        if (kotlin.math.abs(nowMs - ts) > 300_000L) return false
        val expected = computeMediaHmac(mediaId, ts, nonce)
        return MessageDigest.isEqual(
            expected.toByteArray(Charsets.UTF_8),
            sig.toByteArray(Charsets.UTF_8)
        )
    }

    /**
     * Lightweight sliding-window rate limiter per remote IP to protect local phone servers
     * from noisy scans or floods on shared campus Wi-Fi.
     */
    fun allowRequestFrom(remoteIp: String, maxRequestsPer10Sec: Int = 200, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (remoteIp == "127.0.0.1" || remoteIp == "::1") return true
        val bucket = ipRateBuckets.compute(remoteIp) { _, existing ->
            if (existing == null || nowMs - existing.windowStartMs > 10_000L) {
                RateBucket(windowStartMs = nowMs, count = 1)
            } else {
                existing.apply { count += 1 }
            }
        } ?: return true
        return bucket.count <= maxRequestsPer10Sec
    }

    private fun deriveActiveKeyBytes(): ByteArray {
        val secretInput = if (passcode.isNotEmpty()) {
            "hearthlink-pin-v1:$passcode"
        } else {
            OPEN_LAN_DOMAIN_SECRET
        }
        return MessageDigest.getInstance("SHA-256")
            .digest(secretInput.toByteArray(Charsets.UTF_8))
    }

    private fun computeSignalingHmac(msg: SignalingMessage): String {
        val canonical = buildString {
            append(msg.type).append('|')
            append(msg.senderId).append('|')
            append(msg.senderIp).append('|')
            append(msg.senderPort).append('|')
            append(msg.timestamp).append('|')
            append(msg.sigNonce.orEmpty()).append('|')
            append(msg.callId.orEmpty()).append('|')
            append(msg.groupId.orEmpty()).append('|')
            append(msg.messageId.orEmpty()).append('|')
            append(msg.mediaId.orEmpty())
        }
        return hmacSha256Hex(canonical)
    }

    fun buildSignedTransferQuery(
        mediaId: String,
        offset: Long,
        length: Long,
        nowMs: Long = System.currentTimeMillis()
    ): String {
        val nonce = generateToken(12)
        val sig = computeTransferHmac(mediaId, offset, length, nowMs, nonce)
        return "offset=$offset&length=$length&ts=$nowMs&nonce=$nonce&sig=$sig"
    }

    fun verifyTransferRequest(
        mediaId: String?,
        offset: Long,
        length: Long,
        tsStr: String?,
        nonce: String?,
        sig: String?,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (!isValidMediaId(mediaId) || mediaId == null) return false
        if (offset < 0L || length < 0L) return false
        val ts = tsStr?.toLongOrNull() ?: return false
        if (nonce.isNullOrBlank() || sig.isNullOrBlank()) return false
        // 30-minute window for large multi-gigabyte chunked downloads
        if (kotlin.math.abs(nowMs - ts) > 1_800_000L) return false
        val expected = computeTransferHmac(mediaId, offset, length, ts, nonce)
        return MessageDigest.isEqual(
            expected.toByteArray(Charsets.UTF_8),
            sig.toByteArray(Charsets.UTF_8)
        )
    }

    private fun computeTransferHmac(
        mediaId: String,
        offset: Long,
        length: Long,
        ts: Long,
        nonce: String
    ): String {
        return hmacSha256Hex("XFER|$mediaId|$offset|$length|$ts|$nonce")
    }

    private fun computeMediaHmac(mediaId: String, ts: Long, nonce: String): String {
        return hmacSha256Hex("MEDIA|$mediaId|$ts|$nonce")
    }

    private fun hmacSha256Hex(payload: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(deriveActiveKeyBytes(), "HmacSHA256"))
        val digest = mac.doFinal(payload.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
