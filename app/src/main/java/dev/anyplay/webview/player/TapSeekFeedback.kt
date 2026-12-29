package dev.anyplay.webview.player

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.abs

internal const val TAP_WINDOW = 750L

// Keep rapid seeks relative to the last request while libmpv is still decoding.
internal class TapSeek {
    private var last = -TAP_WINDOW
    private var target = 0.0
    private var total = 0
    fun active(now: Long) = now - last in 0 until TAP_WINDOW
    fun reset() { last = -TAP_WINDOW }
    fun jump(forward: Boolean, now: Long, position: Double, duration: Double): Pair<Double,Int> {
        val step = if (forward) 10 else -10
        val repeat = active(now)
        val origin = if (repeat && abs(position-target) > 1.0) target else position
        target = (origin + step).coerceIn(0.0,duration)
        total = if (repeat && total * step > 0) total + step else step
        last = now
        return target to total
    }
}

internal class TapSeekFeedback(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        textSize = 13f * resources.displayMetrics.scaledDensity
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        setShadowLayer(3f*density,0f,density,0x99000000.toInt())
    }
    private val path = Path()
    private val arrow = Path().apply {
        moveTo(-5*density,-7*density)
        lineTo(6*density,0f)
        lineTo(-5*density,7*density)
        close()
    }
    private var seconds = 0
    private var phase = 0f
    private val hide = Runnable { visibility = GONE }
    private val pulse = ValueAnimator.ofFloat(0f,1f).apply {
        duration = TAP_WINDOW
        interpolator = LinearInterpolator()
        addUpdateListener { phase = it.animatedFraction; invalidate() }
    }

    init { visibility = GONE }

    fun show(amount: Int) {
        clear()
        seconds = amount
        contentDescription = "$amount seconds"
        visibility = VISIBLE
        phase = 0f
        if (ValueAnimator.areAnimatorsEnabled()) pulse.start()
        postDelayed(hide,TAP_WINDOW)
    }

    fun clear() {
        removeCallbacks(hide)
        pulse.cancel()
        visibility = GONE
    }

    override fun onDetachedFromWindow() {
        clear()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width * .35f
        val h = height.toFloat()
        val forward = seconds > 0
        val cx = if (forward) width - w/2 else w/2
        val fade = ((1f-phase)*6).coerceIn(0f,1f)
        canvas.save()
        if (forward) { canvas.translate(width.toFloat(),0f); canvas.scale(-1f,1f) }
        path.rewind()
        path.lineTo(.9f*w,0f)
        path.quadTo(1.1f*w,h/2,.9f*w,h)
        path.lineTo(0f,h)
        path.close()
        canvas.clipPath(path)
        canvas.drawColor(Color.argb((51*fade).toInt(),255,255,255))
        canvas.restore()
        val direction = if (forward) 1f else -1f
        for (i in 0..2) {
            val brightness = (1f-abs(phase*5 - i - 1)).coerceAtLeast(0f)
            brush.alpha = ((95 + 160*brightness)*fade).toInt()
            canvas.save()
            canvas.translate(cx + direction*(i-1)*18*density,h/2-9*density)
            canvas.scale(direction,1f)
            canvas.drawPath(arrow,brush)
            canvas.restore()
        }
        brush.alpha = (255*fade).toInt()
        canvas.drawText("$seconds seconds",cx,h/2+17*density,brush)
    }
}
