package dev.anyplay.webview

import dev.anyplay.webview.profiles.ProbeProfiles
import dev.anyplay.webview.profiles.WorkerProfile
import dev.anyplay.webview.jobs.JobRegistry
import org.junit.Assert.*
import org.junit.Test

class ProbeProfilesTest {
    @Test fun onlyFixedProfilesHaveDistinctSuffixes() {
        assertEquals(4, listOf("probe", "probe_a", "probe_b", "senshi").map(ProbeProfiles::nativeName).toSet().size)
        assertFalse(ProbeProfiles.storageEnabled("senshi"))
        for (bad in listOf("", "../a", "probe/a", "SENSHI", "PROBE", "probe_c")) {
            assertThrows(IllegalArgumentException::class.java) { ProbeProfiles.nativeName(bad) }
        }
    }
    @Test fun workerPinsCommonDirectoryNotFirstLogicalProfile() {
        val worker = WorkerProfile(); val initialized = mutableListOf<String>()
        worker.connect("probe_a", initialized::add)
        worker.connect("probe_a", initialized::add)
        worker.connect("probe_b", initialized::add)
        assertEquals(listOf(ProbeProfiles.RUNTIME_SUFFIX), initialized)
        assertEquals(1, initialized.size)
        assertNotEquals(worker.forJob("probe_a", true), worker.forJob("probe_b", true))
    }
    @Test fun failedInitializationDoesNotMarkProfileReady() {
        val worker = WorkerProfile()
        assertThrows(IllegalStateException::class.java) { worker.connect("probe_a") { error("failed") } }
        worker.connect("probe_a") {}
        assertTrue(ProbeProfiles.storageEnabled("probe_a"))
        assertFalse(ProbeProfiles.storageEnabled("probe"))
    }
    @Test fun unsupportedNativeProfilesNeverShareStorage() {
        val worker = WorkerProfile()
        assertThrows(IllegalStateException::class.java) { worker.forJob("probe_a", true) }
        worker.connect("probe_a") {}
        assertNull(worker.forJob("probe", false))
        assertThrows(UnsupportedOperationException::class.java) { worker.forJob("probe_a", false) }
        assertThrows(UnsupportedOperationException::class.java) { worker.forJob("probe_b", false) }
    }
    @Test fun sessionProfileIsStableAndClearedOnWorkerLoss() {
        val jobs = JobRegistry { 0L }
        jobs.createSession("probe_a")
        assertEquals("probe_a", jobs.profile())
        assertThrows(IllegalStateException::class.java) { jobs.createSession("probe_b") }
        assertEquals("probe_a", jobs.profile())
        jobs.workerLost()
        jobs.createSession("probe_b")
        assertEquals("probe_b", jobs.profile())
    }
}
