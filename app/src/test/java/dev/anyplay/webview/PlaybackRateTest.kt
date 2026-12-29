package dev.anyplay.webview

import dev.anyplay.webview.player.nextPlaybackRate
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackRateTest {
    @Test fun quickSpeedCyclesBackToNormal() {
        var current = 1.0
        for (rate in listOf(1.25,1.5,1.75,2.0,2.5,3.0,1.0)) {
            current = nextPlaybackRate(current)
            assertEquals(rate,current,0.0)
        }
    }

    @Test fun customSpeedsAdvanceToNextPreset() {
        assertEquals(1.0,nextPlaybackRate(.75),0.0)
        assertEquals(1.5,nextPlaybackRate(1.35),0.0)
        assertEquals(1.0,nextPlaybackRate(8.0),0.0)
    }
}
