package dev.anyplay.webview

import dev.anyplay.webview.player.TimelineClock
import org.junit.Assert.*
import org.junit.Test

class TimelineClockTest {
    private val clock = TimelineClock()

    @Test fun movesBetweenTicksAtSelectedSpeed() {
        clock.sample(10.0,100.0,1.5,1000)
        assertEquals(10.375,clock.position(1250),.0001)
        assertTrue(clock.moving(1250))
    }

    @Test fun seekAndPauseAreImmediate() {
        clock.sample(10.0,300.0,1.0,1000)
        clock.sample(185.0,300.0,0.0,1230)
        assertEquals(185.0,clock.position(1500),.0001)
        assertFalse(clock.moving(1500))
        clock.sample(12.0,300.0,1.0,1600)
        assertEquals(12.0,clock.position(1600),.0001)
    }

    @Test fun smallTimestampJitterIsAbsorbed() {
        clock.sample(0.0,100.0,1.0,0)
        clock.sample(.46,100.0,1.0,500)
        assertEquals(.5,clock.position(500),.0001)
        assertEquals(.68,clock.position(720),.0001)
    }

    @Test fun stopsAtEndOrOnStalledUpdates() {
        clock.sample(9.8,10.0,1.0,0)
        assertEquals(10.0,clock.position(400),.0001)
        assertFalse(clock.moving(400))
        clock.sample(1.0,10.0,1.0,500)
        assertFalse(clock.moving(1500))
        assertEquals(1.75,clock.position(1500),.0001)
    }
}
