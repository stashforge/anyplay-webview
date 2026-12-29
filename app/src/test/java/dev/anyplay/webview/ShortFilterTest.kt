package dev.anyplay.webview

import org.junit.Assert.*
import org.junit.Test

class ShortFilterTest {
    private val clip = LibraryEntry(9,"short","Phone/DCIM",180000,1,10,shape="Portrait")
    @Test fun rotationDeterminesDisplayShape() {
        assertEquals("Portrait",videoShape(1920,1080,270))
        assertEquals("Landscape",videoShape(1920,1080,180))
        assertEquals("Square",videoShape(800,800,90))
        assertEquals("Unknown",videoShape(0,800,0))
    }
    @Test fun durationIsInclusiveAndRequiresMetadata() {
        assertTrue(clip.qualifies(180,"Portrait",false))
        assertFalse(clip.qualifies(179,"All",true))
        assertFalse(clip.copy(duration=0).qualifies(180,"All",true))
    }
    @Test fun orientationAndSquareOverride() {
        val square = clip.copy(shape="Square")
        assertFalse(clip.qualifies(180,"Landscape",true))
        assertTrue(square.qualifies(180,"Landscape",true))
        assertFalse(square.qualifies(180,"Portrait",false))
        assertTrue(square.qualifies(180,"All",false))
    }
}
