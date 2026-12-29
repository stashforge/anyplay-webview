package dev.anyplay.webview

internal object PullCurve {
    fun travel(ratio: Float): Float = if (ratio <= 1f) ratio.coerceAtLeast(0f)
        else 1f + kotlin.math.ln(1f + (ratio-1f)*2f)/2f
}
