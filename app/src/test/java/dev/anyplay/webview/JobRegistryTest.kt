package dev.anyplay.webview

import dev.anyplay.webview.jobs.JobRegistry
import org.junit.Assert.*
import org.junit.Test

class JobRegistryTest {
    private var now = 0L
    private fun registry() = JobRegistry { now }

    @Test fun capacityAndSingleActiveJob() {
        val r = registry(); val s = r.createSession()
        val first = r.submit(s, "2+2")
        assertEquals(first.id, r.startNext()!!.id)
        repeat(8) { r.submit(s, "2+2") }
        assertThrows(IllegalStateException::class.java) { r.submit(s, "2+2") }
        assertNull(r.startNext())
        assertEquals("running", r.poll(first.id)!!.status)
    }
    @Test fun queueIsBoundedEvenBeforeWorkerIsReady() {
        val r = registry(); val s = r.createSession()
        repeat(8) { r.submit(s, "2+2") }
        assertThrows(IllegalStateException::class.java) { r.submit(s, "2+2") }
    }
    @Test fun completionAfterDeadlineCannotWinBeforeTimerTick() {
        val r = registry(); val s = r.createSession()
        val a = r.submit(s, "2+2"); r.startNext(); now = 30000
        assertFalse(r.complete(a.id, a.generation, "ok", "4"))
        assertEquals("timeout", r.poll(a.id)!!.status)
    }
    @Test fun validatesSessionSizeAndDeadline() {
        val r = registry(); val s = r.createSession()
        assertThrows(IllegalArgumentException::class.java) { r.submit("wrong", "2+2") }
        assertThrows(IllegalArgumentException::class.java) { r.submit(s, "x".repeat(524289)) }
        assertThrows(IllegalArgumentException::class.java) { r.submit(s, "2+2", 120001) }
        assertThrows(IllegalArgumentException::class.java) { r.submit(s, "2+2", 0) }
        assertEquals(30000L, r.submit(s, "2+2").deadline)
    }
    @Test fun cancellationSettlesOnceAndRejectsLateCompletion() {
        val r = registry(); val s = r.createSession()
        val a = r.submit(s, "2+2"); r.startNext()
        assertEquals("cancelled", r.cancel(a.id)!!.status)
        assertFalse(r.complete(a.id, a.generation, "ok", "4"))
        assertEquals("cancelled", r.poll(a.id)!!.status)
    }
    @Test fun queuedCancellationNeverRunsAndWrongGenerationFails() {
        val r = registry(); val s = r.createSession()
        val a = r.submit(s, "2+2"); r.startNext()
        val b = r.submit(s, "3+3"); r.cancel(b.id)
        assertFalse(r.complete(a.id, a.generation + 1, "ok", "4"))
        assertTrue(r.complete(a.id, a.generation, "ok", "4"))
        assertNull(r.startNext())
    }
    @Test fun deadlinesAndWorkerLossAreBounded() {
        val r = registry(); val s = r.createSession()
        val a = r.submit(s, "2+2"); r.startNext()
        now = 30000; assertTrue(r.expire().contains(a.id))
        assertEquals("timeout", r.poll(a.id)!!.status)
        r.workerLost()
        assertThrows(IllegalArgumentException::class.java) { r.submit(s, "2+2") }
        val fresh = r.createSession(); assertNotEquals(s, fresh)
    }
    @Test fun resultRetentionAndIdleShutdown() {
        val r = registry(); val s = r.createSession()
        val a = r.submit(s, "2+2"); r.startNext()
        assertFalse(r.idleExpired())
        r.complete(a.id, a.generation, "ok", "4")
        now = 59999; assertFalse(r.idleExpired())
        now = 60000; assertTrue(r.idleExpired()); r.expire()
        assertNull(r.poll(a.id))
    }
    @Test fun closingSessionCancelsAllJobsAndRejectsOldCallbacks() {
        val r = registry(); val s = r.createSession()
        val a = r.submit(s, "2+2"); r.startNext(); val b = r.submit(s, "2+2")
        r.closeSession(s)
        assertEquals("cancelled", r.poll(a.id)!!.status)
        assertEquals("cancelled", r.poll(b.id)!!.status)
        assertFalse(r.complete(a.id, a.generation, "ok", "4"))
        assertNotEquals(s, r.createSession())
    }
}
