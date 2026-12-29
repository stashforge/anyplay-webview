package dev.anyplay.webview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PullCurveTest {
    @Test fun thresholdAndRetraction() {
        assertEquals(0f,PullCurve.travel(-1f),0f)
        assertEquals(.5f,PullCurve.travel(.5f),0f)
        assertEquals(1f,PullCurve.travel(1f),0f)
    }
    @Test fun longPullsKeepMovingWithIncreasingResistance() {
        val points = (1..20).map { PullCurve.travel(it.toFloat()) }
        val changes = points.zipWithNext { a,b -> b-a }
        assertTrue(changes.all { it > 0 && it < 1 })
        assertTrue(changes.zipWithNext().all { (a,b) -> a > b })
    }
}
