package dev.anyplay.webview

import dev.anyplay.webview.player.interactiveSeekMode
import org.junit.Assert.assertEquals
import org.junit.Test

class SeekModeTest {
    @Test fun defaultLandsAtRequestedTimeOnLongVideos() {
        assertEquals("absolute+exact", interactiveSeekMode(3600.0, 30.0, 185.0))
        assertEquals("absolute+exact", interactiveSeekMode(3600.0, 500.0, 185.0))
    }

    @Test fun optingOutUsesKeyframesInBothDirections() {
        assertEquals("absolute+keyframes",interactiveSeekMode(120.0,10.0,20.0,false))
        assertEquals("absolute+keyframes",interactiveSeekMode(3600.0,30.0,20.0,false))
    }

    @Test fun shortClipsAndFineAdjustmentsStayPrecise() {
        assertEquals("absolute+exact",interactiveSeekMode(119.9,5.0,60.0,false))
        assertEquals("absolute+exact",interactiveSeekMode(600.0,90.0,87.0,false))
        assertEquals("absolute+exact",interactiveSeekMode(600.0,90.0,600.0,false))
    }

    @Test fun precisionOverrideAlwaysWins() {
        assertEquals("absolute+exact",interactiveSeekMode(600.0,1.0,400.0,true))
    }
}
