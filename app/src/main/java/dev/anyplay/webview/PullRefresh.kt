package dev.anyplay.webview

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

internal class PullRefresh(context: Context, private val list: View, private val palette:Appearance, private val refresh: () -> Unit) :
    FrameLayout(context) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val threshold = context.px(82).toFloat()
    private val rest = context.px(18).toFloat()
    private val hidden = -context.px(56).toFloat()
    private val ink = palette.color(R.color.accent)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ink
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = context.px(3).toFloat()
    }
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = (ink and 0x00FFFFFF) or 0x24000000
        style = Paint.Style.STROKE
        strokeWidth = context.px(3).toFloat()
    }
    private var progress = 0f
    private var turn = 0f
    private var spinSweep = 72f
    private var crossedThreshold = false
    private var spinAnimator: ValueAnimator? = null
    private val ring = object : View(context) {
        override fun onDraw(canvas: Canvas) {
            val pad = stroke.strokeWidth * 1.4f
            val cx = width / 2f
            val cy = height / 2f
            val r = (width / 2f) - pad
            canvas.drawCircle(cx, cy, r, track)
            val sweep = if (refreshing) spinSweep else 40f + 240f * progress
            canvas.save()
            canvas.rotate(turn, cx, cy)
            canvas.drawArc(pad, pad, width - pad, height - pad, -sweep, sweep, false, stroke)
            if (!refreshing && progress > 0.12f) {
                // Arrowhead aligned tangent to the leading arc end at 3 o'clock (0°).
                val wing = stroke.strokeWidth * 1.15f
                val tipX = cx + r
                val tipY = cy
                canvas.drawLine(tipX - wing * 0.9f, tipY - wing, tipX, tipY, stroke)
                canvas.drawLine(tipX + wing * 0.7f, tipY - wing * 0.85f, tipX, tipY, stroke)
            }
            canvas.restore()
        }
    }
    private val indicator = FrameLayout(context).apply {
        val rim = if (palette.light) 0x18000000 else (ink and 0x00FFFFFF) or 0x2A000000
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(palette.panelColor())
            setStroke(context.px(1), rim)
        }
        elevation = context.px(4).toFloat()
        translationY = hidden
        alpha = 0f
        scaleX = 0.72f
        scaleY = 0.72f
        visibility = GONE
        contentDescription = "Pull to refresh"
        addView(ring, LayoutParams(context.px(26), context.px(26), Gravity.CENTER))
    }

    init {
        addView(indicator, LayoutParams(context.px(44), context.px(44), Gravity.TOP or Gravity.CENTER_HORIZONTAL))
    }

    var refreshing = false
        private set
    private var start = 0f
    private var x = 0f
    private var eligible = false
    private var dragging = false

    private fun startSpin() {
        stopSpin()
        if (context.motionStyle() == "Off") {
            spinSweep = 240f
            ring.invalidate()
            return
        }
        val baseTurn = turn
        spinAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1200L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                val f = anim.animatedFraction
                turn = (baseTurn + f * 360f * 1.4f) % 360f
                val wave = 0.5f - 0.5f * cos(f * 2f * Math.PI).toFloat()
                spinSweep = 52f + 208f * wave
                ring.invalidate()
            }
            start()
        }
    }

    private fun stopSpin() {
        spinAnimator?.cancel()
        spinAnimator = null
    }

    override fun onDetachedFromWindow() {
        stopSpin()
        super.onDetachedFromWindow()
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                start = e.y
                x = e.x
                eligible = !refreshing && !list.canScrollVertically(-1)
            }
            MotionEvent.ACTION_POINTER_DOWN -> eligible = false
            MotionEvent.ACTION_MOVE -> {
                val dy = e.y - start
                if (refreshing || list.canScrollVertically(-1) || dy < -slop ||
                    abs(e.x - x) > maxOf(slop.toFloat(), dy)) eligible = false
                if (eligible && dy > slop) {
                    dragging = true
                    crossedThreshold = false
                    stopSpin()
                    indicator.animate().cancel()
                    indicator.bringToFront()
                    indicator.visibility = VISIBLE
                    pull(dy - slop)
                    return true
                }
            }
        }
        return false
    }

    private fun pull(distance: Float) {
        val ratio = (distance / threshold).coerceAtLeast(0f)
        progress = ratio.coerceAtMost(1f)
        val travel = PullCurve.travel(ratio)
        turn = travel * 300f
        indicator.translationY = hidden + (rest - hidden) * travel
        val s = 0.72f + 0.28f * travel.coerceAtMost(1f)
        indicator.scaleX = s
        indicator.scaleY = s
        indicator.alpha = (travel * 1.4f).coerceIn(0f, 1f)
        if (progress >= 1f && !crossedThreshold) {
            crossedThreshold = true
            selectionPulse()
            if (context.motionStyle() != "Off") {
                indicator.animate().scaleX(1.09f).scaleY(1.09f).setDuration(110L)
                    .withEndAction {
                        if (!refreshing) indicator.animate().scaleX(1f).scaleY(1f).setDuration(130L).start()
                    }.start()
            }
        } else if (progress < 0.92f) {
            crossedThreshold = false
        }
        ring.invalidate()
    }

    override fun performClick(): Boolean {
        if (refreshing) return false
        super.performClick()
        refresh()
        return true
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!dragging && eligible && e.actionMasked == MotionEvent.ACTION_MOVE) onInterceptTouchEvent(e)
        if (!dragging) return eligible || super.onTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> pull(e.y - start - slop)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> {
                dragging = false
                eligible = false
                val triggered = e.actionMasked == MotionEvent.ACTION_UP && progress >= 1f
                if (triggered) performClick()
                if (!refreshing) settle(hidden, show = false)
            }
        }
        return true
    }

    fun setScanning(active: Boolean) {
        refreshing = active
        indicator.animate().cancel()
        if (active) {
            progress = 1f
            indicator.contentDescription = "Refreshing videos"
            indicator.bringToFront()
            indicator.visibility = VISIBLE
            startSpin()
        } else {
            stopSpin()
            crossedThreshold = false
            indicator.contentDescription = "Pull to refresh"
        }
        settle(if (active) rest else hidden, show = active)
    }

    private fun settle(target: Float, show: Boolean) {
        val motion = context.motionStyle() != "Off"
        val targetAlpha = if (show) 1f else 0f
        val targetScale = if (show) 1f else 0.72f
        indicator.animate()
            .translationY(target)
            .alpha(targetAlpha)
            .scaleX(targetScale)
            .scaleY(targetScale)
            .setDuration(if (motion) 360L else 0L)
            .setInterpolator { t ->
                if (t >= 1f) 1f else 1f - exp(-7f * t) * (cos(10f * t) + .7f * sin(10f * t))
            }
            .withEndAction {
                if (!refreshing && !dragging) {
                    stopSpin()
                    indicator.visibility = GONE
                }
            }.start()
    }
}
