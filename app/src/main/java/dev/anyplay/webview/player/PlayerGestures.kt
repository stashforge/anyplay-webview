package dev.anyplay.webview.player

import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.abs

// Preview frames stay keyframe-only. Final seeks default to the requested timestamp.
internal const val DEFAULT_PRECISE_SEEKING = true
internal fun interactiveSeekMode(duration: Double, origin: Double, target: Double, precise: Boolean = DEFAULT_PRECISE_SEEKING): String =
    if (precise || duration < 120.0 || abs(target-origin) <= 3.0 || target >= duration)
        "absolute+exact"
    else "absolute+keyframes"

internal fun swipeTarget(origin: Double, pixels: Double, duration: Double, secondsPerPixel: Double = .05): Double {
    val target = origin + pixels * secondsPerPixel
    return target.coerceIn(0.0, if (duration > 0) duration else Double.MAX_VALUE)
}

/** Only the empty video area receives these touches. Buttons and the timeline own theirs. */
internal class PlayerGestures(
    private val view: View,
    private val position: () -> Double,
    private val duration: () -> Double,
    private val preview: (Double, Double) -> Unit,
    private val finish: (Boolean) -> Unit,
    private val adjust: (Boolean, Float, Boolean) -> Unit,
    private val toggle: () -> Unit,
    private val hold: (Boolean) -> Unit,
    private val pinch: (MotionEvent) -> Unit,
    private val skip: (Boolean) -> Unit
) : GestureDetector.SimpleOnGestureListener() {
    private val prefs = view.context.getSharedPreferences("library",0)
    private val detector = GestureDetector(view.context, this)
    private val threshold = ViewConfiguration.get(view.context).scaledTouchSlop
    private var origin = 0.0
    private var pending: Double? = null
    private var vertical = false
    private var verticalStart = 0f
    private val edgePadding = 40f * view.resources.displayMetrics.density

    // Use the initial touch so a system swipe stays reserved even after it moves inward.
    private fun startsAtSystemEdge(y: Float): Boolean {
        if (y <= edgePadding || view.height - y <= edgePadding) return true
        if (android.os.Build.VERSION.SDK_INT < 29) return false
        val insets = view.rootWindowInsets?.mandatorySystemGestureInsets ?: return false
        return y <= insets.top || view.height - y <= insets.bottom
    }
    private var ignore = false

    override fun onDown(e: MotionEvent): Boolean {
        origin = position()
        return true
    }

    private var lastSeek = -TAP_WINDOW
    override fun onSingleTapConfirmed(e: MotionEvent) =
        e.eventTime - lastSeek in 0 until TAP_WINDOW || view.performClick()

    override fun onLongPress(e: MotionEvent) {
        if (!ignore && !vertical && pending == null) hold(true)
    }

    override fun onDoubleTap(e: MotionEvent) = true

    override fun onDoubleTapEvent(e: MotionEvent): Boolean {
        if (e.actionMasked != MotionEvent.ACTION_DOWN) return true
        if (!prefs.getBoolean("double",true)) return view.performClick()
        ignore = true
        if (e.x in view.width*.35f..view.width*.65f) {
            toggle()
            return true
        }
        lastSeek = e.eventTime
        skip(e.x >= view.width / 2f)
        return true
    }

    override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
        if (!prefs.getBoolean("swipe",true) || ignore || e1 == null || view.width == 0) return false
        val dx = e2.x - e1.x
        val dy = e1.y - e2.y
        val first = !vertical && pending == null
        if (first) {
            if (maxOf(abs(dx), abs(dy)) < threshold) return false
            if (abs(dy) > abs(dx) && startsAtSystemEdge(e1.y)) {
                ignore = true
                return false
            }
            vertical = abs(dy) > abs(dx)
            verticalStart = dy
        }
        if (vertical) {
            val volume = e1.x >= view.width / 2f
            adjust(volume, (dy-verticalStart) / (view.height.coerceAtLeast(1) * 1.2f), first)
            return true
        }
        val end = duration()
        if (end <= 0) return false
        val target = swipeTarget(origin,dx.toDouble(),end)
        pending = target
        preview(origin,target)
        return true
    }

    private var multi = false
    fun handle(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            ignore = false
            multi = false
        }
        if (!multi && event.pointerCount > 1) {
            multi = true
            ignore = true
            val cancel = MotionEvent.obtain(event)
            cancel.action = MotionEvent.ACTION_CANCEL
            detector.onTouchEvent(cancel)
            cancel.recycle()
            hold(false)
            vertical = false
            if (pending!=null) finish(false)
            pending = null
        }
        if (multi) {
            if (prefs.getBoolean("pinch",true)) pinch(event)
            return true
        }
        detector.onTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_CANCEL || event.actionMasked == MotionEvent.ACTION_UP) {
            hold(false)
            vertical = false
            val target = pending
            pending = null
            if (target != null) {
                finish(!ignore && event.actionMasked == MotionEvent.ACTION_UP)
            }
        }
        return true
    }
}
