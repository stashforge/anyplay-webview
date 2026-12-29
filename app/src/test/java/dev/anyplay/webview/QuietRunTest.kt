package dev.anyplay.webview

import dev.anyplay.webview.player.QuietRun
import org.junit.Assert.*
import org.junit.Test

class QuietRunTest {
    @Test fun shortPausesArePreserved() {
        val run = QuietRun()
        assertNull(run.sample(0,true))
        assertNull(run.sample(700000,false))
        assertNull(run.sample(900000,false))
    }

    @Test fun quietRunKeepsSpeechMargins() {
        val run = QuietRun()
        run.sample(1000000,true)
        run.sample(1800000,true)
        assertEquals(1150000L..1820000L,run.sample(2000000,false))
        assertNull(run.sample(2500000,false))
    }
}
