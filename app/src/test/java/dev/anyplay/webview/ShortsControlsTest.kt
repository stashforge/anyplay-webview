package dev.anyplay.webview

import dev.anyplay.webview.player.swipeTarget
import org.junit.Assert.*
import org.junit.Test

class ShortsControlsTest {
    @Test fun pausedShortAlwaysKeepsItsControls() {
        for (mode in shortControlModes) {
            assertTrue(showShortControls(false,true,false,mode))
            assertTrue(showShortControls(true,false,false,mode))
            assertTrue(showShortControls(false,false,true,mode))
            assertEquals(mode == "Always visible",showShortControls(false,false,false,mode))
        }
    }

    @Test fun timelineTapsIncludePaddedEdges() {
        assertEquals(0.0,dev.anyplay.webview.player.seekFraction(0f,16,384),.001)
        assertEquals(.5,dev.anyplay.webview.player.seekFraction(200f,16,384),.001)
        assertEquals(1.0,dev.anyplay.webview.player.seekFraction(400f,16,384),.001)
    }
    @Test fun tapZonesAndDirection() {
        assertFalse(centreTap(19f,100))
        assertTrue(centreTap(50f,100))
        assertFalse(centreTap(81f,100))
        assertEquals(ShortAxis.PAGE,shortAxis(-20f,50f))
        assertEquals(ShortAxis.SEEK,shortAxis(-50f,20f))
    }

    @Test fun swipeUsesClipLengthAndClamps() {
        assertEquals(15.0,swipeTarget(5.0,250.0,40.0,40.0/1000),.001)
        assertEquals(0.0,swipeTarget(5.0,-900.0,40.0,40.0/1000),.001)
        assertEquals(40.0,swipeTarget(5.0,990.0,40.0,40.0/1000),.001)
    }

    @Test fun speakerReflectsMuteAndHardwareSteps() {
        assertEquals(0,volumeLevel(true,100))
        assertEquals(listOf(0,1,1,2,2,3,3),listOf(0,1,33,34,66,67,100).map { volumeLevel(false,it) })
    }

    @Test fun resumeMatchesByDocumentAfterShuffleOrRemoval() {
        val items = listOf("b","a").map { LibraryEntry(0,"","",0,0,0,documentId=it) }
        val cursor = ShortCursor("a",4.0)
        assertEquals(1,feedIndex(items,cursor))
        assertEquals(0,feedIndex(items.take(1),cursor))
        assertEquals(0,feedIndex(emptyList(),cursor))
    }
}

class ShortsPagingTest {
    @Test fun preloadWrapsAndDeduplicates() {
        assertEquals(listOf(0,1,4),previewWindow(5,0))
        assertEquals(listOf(1,0),previewWindow(2,1))
        assertEquals(listOf(0),previewWindow(1,0))
        assertTrue(previewWindow(0,0).isEmpty())
    }
    @Test fun swipesCanReverseOrCancel() {
        assertEquals(0,pageDirection(-50f,1000,0f,480))
        assertEquals(1,pageDirection(-50f,1000,-700f,480))
        assertEquals(0,pageDirection(-500f,1000,700f,480))
        assertEquals(-1,pageDirection(300f,1000,0f,480))
    }
    @Test fun autoLimitsCroppingAndRespectsRotation() {
        val portrait = displayAspect(1920,1080,90)
        assertTrue(cropShort("Auto",portrait,1080f/2340))
        assertFalse(cropShort("Auto",portrait,.35f))
        assertFalse(cropShort("Auto",1f,.95f))
        assertFalse(cropShort("Auto",0f,.45f))
        assertTrue(cropShort("Fill",1.8f,.45f))
        assertFalse(cropShort("Fit",portrait,.45f))
    }
}
