package dev.anyplay.webview

import dev.anyplay.webview.player.*
import org.junit.Assert.*
import org.junit.Test

class PlayerLayoutTest {
    @Test fun captionSizeUsesPlaybackShortEdge() {
        for ((w, h) in listOf(2340 to 1080, 1080 to 2340)) {
            for (percent in listOf(25, 100, 150, 200, 300)) {
                assertEquals(66f * percent / 100, CaptionLayout.pixels(
                    CaptionLayout.font(w, h), h, percent / 100.0), .001f)
            }
        }
    }

    @Test fun orientationKeepsCaptionSize() {
        assertEquals(CaptionLayout.font(851,393)*393,CaptionLayout.font(393,851)*851,.001)
    }
    @Test fun lineBreaksShareAnchorUnlessAClockWouldOverlap() {
        fun inset(cue:String)=CaptionLayout.clearance(cue,200,84,128) { it.length*10f }
        assertEquals(inset("First line"),inset("First line\nSecond line"))
        assertEquals(84,inset("First line\nSecond line"))
        assertEquals(128,inset("A much longer subtitle line"))
        assertEquals(65,CaptionLayout.position(65,84,400))
    }
    @Test fun orderAndOverflowNeverLoseControls() {
        val order=PlayerLayout.parseOrder("FIT,LOCK,FIT,obsolete")
        assertEquals(PlayerTool.FIT,order.first())
        assertEquals(PlayerTool.values().size,order.size)
        val tools=order-PlayerTool.DIVIDER
        for(n in 3..12) for(custom in listOf(true,false)) {
            val plan=planTools(tools,n,custom)
            assertEquals(tools.toSet(),plan.visible+plan.overflow)
            assertEquals(minOf(n,tools.size),plan.visible.size)
            assertTrue(PlayerTool.LOCK in plan.visible)
        }
    }
}
