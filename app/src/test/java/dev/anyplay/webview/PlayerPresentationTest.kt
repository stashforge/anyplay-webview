package dev.anyplay.webview

import dev.anyplay.webview.player.*
import org.junit.Assert.*
import org.junit.Test

class PlayerPresentationTest {
    @Test fun extraDimmingOnlyAppliesBelowTwoPercent() {
        assertEquals(0f,videoDimAlpha(1f),.001f)
        assertEquals(0f,videoDimAlpha(.02f),.001f)
        assertEquals(.275f,videoDimAlpha(.01f),.001f)
        assertEquals(.55f,videoDimAlpha(0f),.001f)
    }
    @Test fun activeDecoderDistinguishesDirectAndCopiedFrames() {
        assertEquals("HW+",decoderBadge("mediacodec"))
        assertEquals("HW",decoderBadge("mediacodec-copy"))
        assertEquals("SW",decoderBadge("no"))
        assertEquals("SW",decoderBadge(null))
    }

    @Test fun unnamedTracksGetHumanLabels() {
        assertEquals("Subtitle Track #2",trackLabel("und",null,"Subtitle",2))
        assertEquals("eng · Audio Track #1",trackLabel("eng"," ","Audio",1))
        assertEquals("English",trackLabel("English","English","Audio",3))
    }

    @Test fun panelRespondsToDistanceFlingAndReversal() {
        assertFalse(dismissPanel(30f,200,0f,900))
        assertTrue(dismissPanel(90f,200,0f,900))
        assertTrue(dismissPanel(15f,200,950f,900))
        assertFalse(dismissPanel(90f,200,-950f,900))
    }
}
