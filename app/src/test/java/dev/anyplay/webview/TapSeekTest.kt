package dev.anyplay.webview

import dev.anyplay.webview.player.TapSeek
import org.junit.Assert.assertEquals
import org.junit.Test

class TapSeekTest {
    private val seek = TapSeek()

    @Test fun accumulatesWhileDecoderLagsAndResetsOnReversal() {
        assertEquals(30.0 to 10,seek.jump(true,0,20.0,100.0))
        assertEquals(40.0 to 20,seek.jump(true,450,20.0,100.0))
        assertEquals(30.0 to -10,seek.jump(false,800,20.0,100.0))
    }

    @Test fun expiresAndClearsOnVideoChange() {
        seek.jump(true,0,20.0,100.0)
        assertEquals(60.0 to 10,seek.jump(true,750,50.0,100.0))
        seek.reset()
        assertEquals(11.0 to 10,seek.jump(true,800,1.0,100.0))
    }

    @Test fun respectsBoundaries() {
        assertEquals(0.0,seek.jump(false,0,2.0,60.0).first,0.0)
        assertEquals(60.0,seek.jump(true,900,59.0,60.0).first,0.0)
    }
}
