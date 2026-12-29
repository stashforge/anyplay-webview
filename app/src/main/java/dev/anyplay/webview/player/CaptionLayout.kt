package dev.anyplay.webview.player

import kotlin.math.roundToInt

/** mpv measures font size against a 720-unit window. Keep the saved user scale independent. */
internal object CaptionLayout {
    const val base = 44.0
    fun font(width:Int,height:Int) = base * minOf(width,height) / height.coerceAtLeast(1)
    fun pixels(font: Double, height: Int, scale: Double) = (font * height * scale / 720.0).toFloat()
    fun clearance(cue:String,space:Int,timeline:Int,footer:Int,measure:(String)->Float):Int {
        if (footer<=0) return 0
        return if (cue.lineSequence().any { measure(it)*1.12f>space }) footer else timeline
    }
    fun position(preferred:Int,clearance:Int,height:Int) =
        minOf(preferred,100-(100f*clearance/height.coerceAtLeast(1)).roundToInt().coerceIn(0,95))
}
