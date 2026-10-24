package dev.anyplay.webview.auth

/** Durable high-water mark prevents reusing a signed wake after process restart. */
class WakeSigning(
    private val auth: PairingStore,
    private val now: () -> Long,
    private val last: () -> Long,
    private val save: (Long) -> Boolean,
) {
    fun authorize(timestamp: Long, proof: String): Boolean {
        if (!proof.matches(Regex("[0-9a-f]{64}"))) return false
        val current = now()
        if (timestamp !in current - 30000..current + 30000 || timestamp <= last()) return false
        val expected = auth.sign("wake:v1\n$timestamp") ?: return false
        if (!RequestSigning.equal(expected, proof)) return false
        return save(timestamp)
    }
}
