package dev.anyplay.webview

import dev.anyplay.webview.auth.PairingStore
import org.junit.Assert.*
import org.junit.Test

class PairingStoreTest {
    @Test fun requiresVisibleInitiationAndConsumesCode() {
        val store = PairingStore()
        assertNull(store.exchange("000000000000", 0))
        val code = store.startPairing(0)
        assertTrue(code.matches(Regex("[0-9]{12}")))
        val token = store.exchange(code, 1)!!
        assertTrue(token.matches(Regex("[0-9a-f]{64}")))
        assertTrue(store.authorize(token))
        assertFalse(store.authorize("a"))
        assertNull(store.exchange(code, 2))
    }
    @Test fun expiresAndLocksOutAfterFiveFailures() {
        val store = PairingStore()
        val code = store.startPairing(0)
        assertNull(store.exchange(code, 120000))
        val next = store.startPairing(120001)
        repeat(5) { assertNull(store.exchange("not-a-code", 120002)) }
        assertNull(store.exchange(next, 120003))
    }
    @Test fun neverReplacesExistingTokenAndRevokesPersistently() {
        var saved: String? = null
        val store = PairingStore(null) { saved = it }
        val token = store.exchange(store.startPairing(0), 1)!!
        assertEquals(token, saved)
        assertThrows(IllegalStateException::class.java) { store.startPairing(2) }
        assertTrue(PairingStore(saved).authorize(token))
        store.revoke()
        assertNull(saved)
        assertFalse(store.authorize(token))
    }
}
