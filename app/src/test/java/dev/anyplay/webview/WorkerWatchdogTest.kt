package dev.anyplay.webview

import dev.anyplay.webview.worker.WorkerWatchdog
import org.junit.Assert.*
import org.junit.Test

class WorkerWatchdogTest {
    @Test fun refusesUnverifiedPidAndNeverTargetsController() {
        val w = WorkerWatchdog({ 0 }) { error("Must not kill") }
        assertThrows(IllegalArgumentException::class.java) { w.register(1, 20, 20, true) }
        assertThrows(IllegalArgumentException::class.java) { w.register(1, 21, 20, false) }
        assertThrows(IllegalArgumentException::class.java) { w.register(1, -1, 20, true) }
    }
    @Test fun stopsNoncooperativeWorkerOnlyAfterGracePeriodAndOnlyOnce() {
        var now = 0L; val killed = mutableListOf<Int>()
        val w = WorkerWatchdog({ now }) { killed.add(it) }
        w.register(1, 21, 20, true); w.beginStop(1)
        now = 999; w.tick(); assertTrue(killed.isEmpty())
        now = 1000; w.tick(); assertEquals(listOf(21), killed)
        now = 2000; w.tick(); assertEquals(listOf(21), killed)
    }
    @Test fun oldDisconnectAndStopCannotAffectNewGeneration() {
        var now = 0L; val killed = mutableListOf<Int>()
        val w = WorkerWatchdog({ now }) { killed.add(it) }
        w.register(1, 21, 20, true); w.beginStop(1)
        w.register(2, 22, 20, true)
        assertFalse(w.disconnected(1)); w.beginStop(1)
        now = 1000; w.tick(); assertTrue(killed.isEmpty())
        assertTrue(w.disconnected(2)); w.tick(); assertTrue(killed.isEmpty())
    }
    @Test fun oldWriterFailureIsRejectedAfterReplacement() {
        val w = WorkerWatchdog({ 0 }) {}
        w.register(2, 22, 20, true)
        assertFalse(w.isCurrent(1))
        assertTrue(w.isCurrent(2))
    }
}
