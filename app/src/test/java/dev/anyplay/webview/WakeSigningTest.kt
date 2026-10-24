package dev.anyplay.webview

import dev.anyplay.webview.auth.PairingStore
import dev.anyplay.webview.auth.RequestSigning
import dev.anyplay.webview.auth.WakeSigning
import org.junit.Assert.*
import org.junit.Test

class WakeSigningTest {
    private val key = "a".repeat(64)
    private val now = 100000L
    private fun proof(time: Long, secret: String = key) = RequestSigning.hmac(secret, "wake:v1\n$time")

    @Test fun acceptsSignedWakeAndPersistsBeforeReturning() {
        var saved = 0L
        val verifier = WakeSigning(PairingStore(key), { now }, { saved }, { saved = it; true })
        assertTrue(verifier.authorize(now, proof(now)))
        assertEquals(now, saved)
        assertFalse(verifier.authorize(now, proof(now)))
    }
    @Test fun replayRejectedAfterVerifierRecreation() {
        var saved = 0L
        fun verifier() = WakeSigning(PairingStore(key), { now }, { saved }, { saved = it; true })
        assertTrue(verifier().authorize(now, proof(now)))
        assertFalse(verifier().authorize(now, proof(now)))
        assertTrue(verifier().authorize(now + 1, proof(now + 1)))
    }
    @Test fun rejectsBadKeyUnpairedAndMalformedMac() {
        val v = WakeSigning(PairingStore(key), { now }, { 0L }, { true })
        assertFalse(v.authorize(now, proof(now, "b".repeat(64))))
        assertFalse(v.authorize(now, "bad"))
        assertFalse(WakeSigning(PairingStore(), { now }, { 0L }, { true }).authorize(now, proof(now)))
    }
    @Test fun rejectsStaleFutureAndOverflowingTime() {
        val v = WakeSigning(PairingStore(key), { now }, { 0L }, { true })
        for (t in listOf(now - 30001, now + 30001, Long.MIN_VALUE, Long.MAX_VALUE)) {
            assertFalse(v.authorize(t, proof(t)))
        }
    }
    @Test fun failedPersistenceNeverAuthorizes() {
        assertFalse(WakeSigning(PairingStore(key), { now }, { 0L }, { false }).authorize(now, proof(now)))
    }
}
