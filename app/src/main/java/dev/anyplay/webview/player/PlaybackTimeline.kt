package dev.anyplay.webview.player

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.widget.SeekBar
import android.view.MotionEvent
import dev.anyplay.webview.R
import dev.anyplay.webview.px

/** Native seeking and accessibility with frame interpolation between decoder samples. */
internal class PlaybackTimeline(context: Context, private val timelineClock: TimelineClock,
    private val accent: Int, private val compact: Boolean = false) : SeekBar(context) {
    var buffered = emptyList<BufferSpan>()
        set(value) { if (field != value) { field = value; invalidate() } }
    var marks = emptyList<Float>()
    var minimal = false
        set(value) { field = value; invalidate() }
    private val white = context.getColor(R.color.player_text)
    private fun dp(n: Int) = context.px(n)
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG)
    init {
        max = 1_000_000
        progressDrawable = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
        thumb = null
        background = null
        contentDescription = context.getString(R.string.position)
        setPadding(dp(10), 0, dp(10), 0)
    }

    // The compact timeline claims the entire touch target, including taps away
    // from the thumb. Leave keyboard, accessibility and regular player input native.
    var touchSeek: ((Double?, Boolean) -> Unit)? = null
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val handle = touchSeek ?: return super.onTouchEvent(event)
        if (!isEnabled) return false
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN) {
            parent?.requestDisallowInterceptTouchEvent(true)
            isPressed = true
        } else if (!isPressed) return false
        val cancel = action == MotionEvent.ACTION_CANCEL || event.pointerCount > 1
        val end = cancel || action == MotionEvent.ACTION_UP
        val fraction = seekFraction(event.x,paddingLeft,width-paddingRight)
        handle(if (cancel) null else fraction,end)
        if (end) {
            isPressed = false
            parent?.requestDisallowInterceptTouchEvent(false)
            if (!cancel) performClick()
        }
        invalidate()
        return true
    }

    override fun performClick(): Boolean = super.performClick()

    override fun onDraw(canvas: Canvas) {
        val left = paddingLeft.toFloat()
        val right = (width - paddingRight).toFloat()
        if (right <= left) return
        val mid = height / 2f
        val now = android.os.SystemClock.uptimeMillis()
        val moving = !isPressed && timelineClock.moving(now)
        val ratio = if (!isPressed && timelineClock.predicting) timelineClock.fraction(now) else progress.toFloat() / max
        val x = left + (right - left) * ratio
        if (moving && isShown) postInvalidateOnAnimation()
        val radius = dp(if (compact) (if (isPressed) 2 else 1) else if (isPressed) 3 else 2).toFloat()
        val cap = dp(if (compact) (if (isPressed) 7 else 5) else if (isPressed) 10 else 8).toFloat()
        val gap = if (compact) 0 else dp(5)
        brush.color = if (compact) 0x66ffffff else context.getColor(R.color.player_timeline)
        if (x + gap < right) canvas.drawRoundRect(x + gap, mid - radius, right, mid + radius, radius, radius, brush)
        brush.color = 0x99ffffff.toInt()
        for (span in buffered) {
            val a = maxOf(x + gap, left + (right-left)*span.start)
            val b = left + (right-left)*span.end
            if (b > a) canvas.drawRoundRect(a, mid-radius, b, mid+radius, radius, radius, brush)
        }
        brush.color = accent
        if (x - gap > left) canvas.drawRoundRect(left, mid - radius, x - gap, mid + radius, radius, radius, brush)
        var lastMarker = left - dp(8)
        for (mark in marks) {
            val marker = left + (right-left) * mark
            if (kotlin.math.abs(marker-x) < cap || marker - lastMarker < dp(6)) continue
            lastMarker = marker
            val tick = dp(if (isPressed) 8 else 6).toFloat()
            val half = dp(1).toFloat()
            brush.color = Color.BLACK
            canvas.drawRoundRect(marker-2*half,mid-tick-half,marker+2*half,mid+tick+half,2*half,2*half,brush)
            brush.color = if (marker < x) accent else white
            canvas.drawRoundRect(marker-half,mid-tick,marker+half,mid+tick,half,half,brush)
        }
        if (minimal && !isPressed) return
        brush.color = if (compact) accent else white
        canvas.drawCircle(x,mid,cap,brush)
    }
}
