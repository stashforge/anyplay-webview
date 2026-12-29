package dev.anyplay.webview.player

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.view.animation.LinearInterpolator
import dev.anyplay.webview.motionStyle
import kotlin.math.cos

/** Animate the arc inside fixed bounds, leaving clearance around the round caps. */
internal class BufferingRing(ctx: Context) : View(ctx) {
    private val density = resources.displayMetrics.density
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f*density
        strokeCap = Paint.Cap.ROUND
        color = dev.anyplay.webview.Appearance(ctx,player = true).color(dev.anyplay.webview.R.color.player_accent)
    }
    private var phase = .25f
    private var requested = false
    private val spin = ValueAnimator.ofFloat(0f,1f).apply {
        duration = 1332
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { phase = it.animatedFraction; invalidate() }
    }
    init {
        visibility = GONE
        alpha = 0f
        contentDescription = "Loading video"
    }
    fun show(active: Boolean) {
        if (requested == active) return
        requested = active
        animate().cancel()
        if (active) visibility = VISIBLE
        val target = if (active) 1f else 0f
        if (context.motionStyle() == "Off" || !ValueAnimator.areAnimatorsEnabled()) {
            alpha = target
            if (!active) visibility = GONE
        } else animate().alpha(target).setDuration(120).withEndAction {
            if (!requested) visibility = GONE
        }.start()
    }
    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible && ValueAnimator.areAnimatorsEnabled() && context.motionStyle() != "Off") {
            if (!spin.isStarted) spin.start()
        } else spin.cancel()
    }
    override fun onDraw(canvas: Canvas) {
        val radius = minOf(width,height)/2f - stroke.strokeWidth/2 - 2f*density
        if (radius <= 0f) return
        val x = width/2f
        val y = height/2f
        val sweep = 150f - 132f*cos(phase*2*Math.PI).toFloat()
        canvas.drawArc(x-radius,y-radius,x+radius,y+radius,phase*720f-90f-sweep/2,sweep,false,stroke)
    }
}
