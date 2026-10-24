package dev.anyplay.webview

import dev.anyplay.webview.auth.PairingStore
import dev.anyplay.webview.auth.RequestSigning
import org.junit.Assert.*
import org.junit.Test

class RequestSigningTest {
    @Test fun authenticatesServerAndSignsRequestsWithoutExposingSecret() {
        val auth = PairingStore(); val token = auth.exchange(auth.startPairing(0), 1)!!
        val signing = RequestSigning(auth) { 0L }
        val clientNonce = "b".repeat(64)
        val proof = signing.prove(clientNonce)
        assertFalse(proof.toString().contains(token))
        val expected = RequestSigning.hmac(token, "server-proof:v1\n$clientNonce\n${signing.serverId}")
        assertEquals(expected, proof)
        val bodyHash = RequestSigning.digest("{}".toByteArray())
        val mac = RequestSigning.hmac(token, signing.requestMessage(clientNonce, "POST", "/v1/sessions", bodyHash))
        assertTrue(signing.authorize(clientNonce, mac, "POST", "/v1/sessions", bodyHash))
        assertFalse(signing.authorize(clientNonce, mac, "POST", "/v1/sessions", bodyHash))
    }
    @Test fun wrongContextAndOldWorkerWriterCannotAffectNewSession() {
        val auth = PairingStore(); val token = auth.exchange(auth.startPairing(0), 1)!!
        val first = RequestSigning(auth) { 0L }; val restarted = RequestSigning(auth) { 0L }
        val nonce = "c".repeat(64); val hash = RequestSigning.digest(byteArrayOf())
        val mac = RequestSigning.hmac(token, first.requestMessage(nonce, "GET", "/v1/health", hash))
        assertFalse(restarted.authorize(nonce, mac, "GET", "/v1/health", hash))
        assertFalse(first.authorize(nonce, mac, "GET", "/v1/jobs/private", hash))
    }
}
