package dev.anyplay.webview

import dev.anyplay.webview.worker.OfflinePage
import dev.anyplay.webview.worker.WorkerTeardown
import org.junit.Assert.*
import org.junit.Test

class OfflinePageTest {
    @Test fun documentDisallowsOutboundConnectionsAndEmbeddedContexts() {
        assertTrue(OfflinePage.html.contains("http-equiv=\"Content-Security-Policy\""))
        for (directive in listOf("default-src 'none'", "connect-src 'none'", "frame-src 'none'",
            "worker-src 'none'", "form-action 'none'", "base-uri 'none'")) {
            assertTrue(directive, OfflinePage.html.contains(directive))
        }
        assertTrue(OfflinePage.html.contains("script-src 'unsafe-eval'"))
    }
    @Test fun retirementRequiresBothUnbindingAndConfirmedDeath() {
        val gate = WorkerTeardown()
        assertFalse(gate.isComplete(false))
        gate.markDetached()
        assertFalse(gate.isComplete(false))
        gate.markBinderDead()
        assertFalse(gate.isComplete(true))
        assertTrue(gate.isComplete(false))
    }
    @Test fun binderDeathNotificationDoesNotSkipDetachment() {
        val gate = WorkerTeardown()
        gate.markBinderDead()
        assertFalse(gate.isComplete(false))
        gate.markDetached()
        assertTrue(gate.isComplete(false))
    }
}
