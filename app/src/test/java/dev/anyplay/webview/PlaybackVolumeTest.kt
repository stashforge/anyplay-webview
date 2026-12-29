package dev.anyplay.webview

import dev.anyplay.webview.player.volumeStep
import org.junit.Assert.*
import org.junit.Test

class PlaybackVolumeTest {
    @Test fun everyPercentChangesLevelOnFifteenStepDevices() {
        fun curve(i: Int) = if (i == 0) Double.NEGATIVE_INFINITY else (i-15)*3.0
        var previous = Double.NEGATIVE_INFINITY
        for (percent in 1..100) {
            val step = volumeStep(percent,0,15,::curve)
            val effective = curve(step.index) + step.gainDb
            assertTrue(effective > previous)
            assertTrue(step.gainDb <= 0)
            previous = effective
        }
        assertEquals(0.0,previous,0.0)
    }

    @Test fun boundedEvenWithoutRouteCurve() {
        for (value in -1..101) {
            val step = volumeStep(value,1,25) { Double.NaN }
            assertTrue(step.index in 1..25)
            assertTrue(step.gainDb in -96.0..0.0)
        }
    }
}
