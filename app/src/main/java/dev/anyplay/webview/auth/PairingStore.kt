package dev.anyplay.webview.auth

import java.security.MessageDigest
import java.security.SecureRandom

class PairingStore(initialToken: String? = null, private val save: (String?) -> Unit = {}) {
    private val random = SecureRandom()
    private var token = initialToken?.takeIf { it.matches(Regex("[0-9a-f]{64}")) }
    private var code: String? = null
    private var expires = 0L
    private var attempts = 0

    @Synchronized fun cancel() { code = null }
    @Synchronized fun isPaired() = token != null
    @Synchronized fun hasActivePairing(nowMs: Long) = code != null && nowMs < expires
    @Synchronized fun sign(message: String): String? = token?.let { RequestSigning.hmac(it, message) }

    @Synchronized fun startPairing(nowMs: Long): String {
        check(token == null) { "Revoke the existing pairing first" }
        code = "%06d%06d".format(java.util.Locale.US, random.nextInt(1000000), random.nextInt(1000000))
        expires = nowMs + 120000
        attempts = 0
        return code!!
    }

    @Synchronized fun exchange(candidate: String, nowMs: Long): String? {
        val expected = code ?: return null
        if (nowMs >= expires || attempts >= 5) { code = null; return null }
        attempts++
        if (!constantEquals(expected, candidate)) {
            if (attempts >= 5) code = null
            return null
        }
        val issued = ByteArray(32).also(random::nextBytes).joinToString("") { "%02x".format(it.toInt() and 255) }
        save(issued)
        token = issued
        code = null
        return issued
    }

    @Synchronized fun authorize(candidate: String): Boolean {
        val expected = token ?: return false
        return candidate.length == 64 && constantEquals(expected, candidate)
    }

    @Synchronized fun revoke() {
        save(null)
        token = null
        code = null
    }

    private fun constantEquals(a: String, b: String) =
        MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))
}
