package dev.anyplay.webview.auth

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Per-boot context and bounded replay protection; the pairing secret is never an HTTP bearer. */
class RequestSigning(private val auth: PairingStore, private val now: () -> Long) {
    val serverId = ByteArray(32).also(SecureRandom()::nextBytes).hex()
    private val used = mutableMapOf<String, Long>()

    fun prove(clientNonce: String): String? {
        require(clientNonce.matches(Regex("[0-9a-f]{64}")))
        return auth.sign("server-proof:v1\n$clientNonce\n$serverId")
    }

    fun requestMessage(nonce: String, method: String, path: String, bodyHash: String, timestamp: Long = now()) =
        "request:v1\n$serverId\n$nonce\n$timestamp\n$method\n$path\n$bodyHash"

    @Synchronized fun authorize(nonce: String, mac: String, method: String, path: String,
                                bodyHash: String, timestamp: Long = now()): Boolean {
        if (!nonce.matches(Regex("[0-9a-f]{64}")) || !mac.matches(Regex("[0-9a-f]{64}"))
            || !bodyHash.matches(Regex("[0-9a-f]{64}")) || timestamp !in now() - 30000..now() + 30000) return false
        val expected = auth.sign(requestMessage(nonce, method, path, bodyHash, timestamp)) ?: return false
        if (!equal(expected, mac)) return false
        used.entries.removeAll { now() - it.value >= 60000 }
        if (used.containsKey(nonce) || used.size >= 4096) return false
        used[nonce] = now()
        return true
    }

    fun responseProof(nonce: String, timestamp: Long, status: Int, bytes: ByteArray): String? =
        auth.sign("response:v1\n$serverId\n$nonce\n$timestamp\n$status\n${digest(bytes)}")

    companion object {
        fun hmac(secret: String, message: String): String = Mac.getInstance("HmacSHA256").apply {
            init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        }.doFinal(message.toByteArray(Charsets.UTF_8)).hex()
        fun digest(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).hex()
        fun equal(a: String, b: String) = MessageDigest.isEqual(a.toByteArray(Charsets.US_ASCII), b.toByteArray(Charsets.US_ASCII))
        private fun ByteArray.hex() = joinToString("") { "%02x".format(it.toInt() and 255) }
    }
}
