package dev.anyplay.webview

import dev.anyplay.webview.player.*
import org.junit.Assert.*
import org.junit.Test

class PlayerAdjustmentsTest {
    private val center = Fingers(0.0,0.0,100.0)
    @Test fun zoomClampsAndRecentres() {
        val max = VideoZoom().transform(6.0,center,center,800.0,400.0)
        assertEquals(2.0,max.exponent,0.00001)
        val pan = max.transform(1.0,center,Fingers(5000.0,-5000.0,100.0),800.0,400.0)
        assertEquals(VideoZoom(4.0,.375,-.375),pan)
        assertEquals(VideoZoom(),pan.transform(.255,center,center,800.0,400.0))
    }
    @Test fun pinchKeepsFocus() {
        val point = Fingers(200.0,100.0,100.0)
        assertEquals(VideoZoom(2.0,-.125,-.125),VideoZoom().transform(2.0,point,point,800.0,400.0))
    }
    @Test fun exactTimingRetainsPrecisionOutsideDragRange() {
        with(TrackAdjustment.DELAY) {
            assertEquals(-12345,parse("-12,345"))
            assertEquals("3600.0",format(parse("3600")!!))
            assertNull(parse("-3600.1"))
            assertNull(parse("NaN"))
        }
        assertEquals(1001,TrackAdjustment.SPEED.parse("1.001"))
        assertNull(TrackAdjustment.SIZE.parse("42.5"))
        for (kind in TrackAdjustment.values()) with(kind) {
            for(n in drag step step) assertEquals(n,parse(format(n)))
        }
    }
}

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk=[35])
class PlayerPinchTest {
    @Test fun twoFingersZoomPanAndReset() {
        val frames = mutableListOf<VideoZoom>()
        val pinch = VideoPinch { frames.add(it) }
        fun move(a:Float,b:Float) {
            val e = android.view.MotionEvent.obtain(0,10,android.view.MotionEvent.ACTION_MOVE,2,
                Array(2) { android.view.MotionEvent.PointerProperties().apply { id=it } },
                Array(2) { android.view.MotionEvent.PointerCoords().apply { x=if(it==0) a else b; y=200f } },
                0,0,1f,1f,0,0,android.view.InputDevice.SOURCE_TOUCHSCREEN,0)
            pinch.handle(e,800,400,{ 800 to 400 },0)
            e.recycle()
        }
        move(300f,500f)
        move(200f,600f)
        move(280f,680f)
        pinch.reset()
        assertEquals(listOf(VideoZoom(2.0),VideoZoom(2.0,.05,0.0),VideoZoom()),frames)
    }
}
