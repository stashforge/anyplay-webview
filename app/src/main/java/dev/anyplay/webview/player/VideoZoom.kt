package dev.anyplay.webview.player

import android.view.MotionEvent
import kotlin.math.hypot
import kotlin.math.log2
import kotlin.math.roundToInt

/** Coordinates relative to the rendered video, matching mpv's video-pan-x/y. */
internal data class VideoZoom(val factor: Double=1.0, val x: Double=0.0, val y: Double=0.0) {
    val exponent get() = log2(factor)
    val message get() = "Zoom ${(factor*100).roundToInt()}%"
    fun transform(ratio: Double, from: Fingers, to: Fingers, width: Double, height: Double): VideoZoom {
        val next = (factor*ratio).coerceIn(1.0,4.0)
        if (next <= 1.025) return VideoZoom()
        val limit = (1-1/next)/2
        fun offset(pan: Double, a: Double, b: Double, size: Double) =
            (pan+(b/next-a/factor)/size).coerceIn(-limit,limit)
        return VideoZoom(next,offset(x,from.x,to.x,width),offset(y,from.y,to.y,height))
    }
}

internal data class Fingers(val x: Double,val y: Double,val span: Double)

/** Use a fixed gesture origin so tiny changes accumulate through the 100% snap zone. */
internal class VideoPinch(private val write: (VideoZoom)->Unit) {
    private var current = VideoZoom()
    private var start = current
    private var origin: Fingers? = null
    private var width = 1.0
    private var height = 1.0

    fun reset() {
        origin = null
        if (current==VideoZoom()) return
        current = VideoZoom()
        write(current)
    }

    fun handle(event: MotionEvent, w: Int, h: Int, dimensions: ()->Pair<Int,Int>, mode: Int) {
        if (event.pointerCount!=2 || event.actionMasked==MotionEvent.ACTION_POINTER_UP ||
            event.actionMasked==MotionEvent.ACTION_CANCEL || w<=0 || h<=0) {
            origin = null
            return
        }
        val span = hypot((event.getX(1)-event.x).toDouble(),(event.getY(1)-event.y).toDouble())
        val fingers = Fingers((event.x+event.getX(1)-w)/2.0,(event.y+event.getY(1)-h)/2.0,span)
        val first = origin
        if (first==null || event.actionMasked==MotionEvent.ACTION_POINTER_DOWN) {
            if (span<1) return
            origin = fingers
            start = current
            val (dw,dh) = dimensions()
            val ar = if (dw>0 && dh>0) dw.toDouble()/dh else w.toDouble()/h
            width = when(mode) {
                1 -> w.toDouble()
                3 -> if (dw>0) dw.toDouble() else w.toDouble()
                2 -> maxOf(w.toDouble(),h*ar)
                else -> minOf(w.toDouble(),h*ar)
            }
            height = if (mode==1) h.toDouble() else width/ar
            return
        }
        val next = start.transform(span/first.span,first,fingers,width,height)
        if (next!=current) {
            current = next
            write(next)
        }
    }
}
