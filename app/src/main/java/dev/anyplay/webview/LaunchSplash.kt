package dev.anyplay.webview

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageView

/** Branded cold-start splash overlay with a smooth scale-bloom + crossfade exit. */
internal class LaunchSplash(
    private val host: Activity,
    palette: Appearance,
    private val target: View,
    private val onDone: () -> Unit = {},
) : FrameLayout(host) {

    companion object {
        const val HOLD_MIN_MS = 260L
        const val HOLD_MAX_MS = 620L
        const val EXIT_DURATION_MS = 320L
        val EASE = PathInterpolator(0.22f, 0f, 0.18f, 1f)
    }

    private val handler = Handler(Looper.getMainLooper())
    private val startedAt = SystemClock.elapsedRealtime()
    private val mark: View
    private var animator: ValueAnimator? = null
    private var exiting = false
    private var disposed = false

    private val timeout = Runnable { beginExit() }
    private val delayedExit = Runnable { beginExit() }

    init {
        isClickable = true
        isFocusable = true
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        val initialBg = host.getColor(R.color.app_background)
        val targetBg = palette.color(R.color.app_background)
        setBackgroundColor(initialBg)
        if (initialBg != targetBg && host.motionStyle() != "Off") {
            val eval = android.animation.ArgbEvaluator()
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 160L
                interpolator = EASE
                addUpdateListener {
                    if (!disposed) setBackgroundColor(eval.evaluate(it.animatedFraction, initialBg, targetBg) as Int)
                }
                start()
            }
        } else {
            setBackgroundColor(targetBg)
        }

        val markSize = host.px(144)
        val icon = ImageView(host).apply {
            setImageResource(R.drawable.anyplay_mark)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        mark = if (palette.light) {
            // Frame the pale mint mark on a dark-teal squircle so it pops cleanly in Light mode.
            FrameLayout(host).apply {
                background = GradientDrawable().apply {
                    setColor(host.getColor(R.color.launcher_background))
                    cornerRadius = host.px(22).toFloat()
                }
                addView(icon, LayoutParams(markSize, markSize, Gravity.CENTER))
            }.also {
                addView(it, LayoutParams(host.px(78), host.px(78), Gravity.CENTER))
            }
        } else {
            icon.also {
                addView(it, LayoutParams(markSize, markSize, Gravity.CENTER))
            }
        }

        // Compensate for the status bar inset so frame 0 (full-window splash_window.xml)
        // and frame 1 (below-status-bar LaunchSplash) keep the mark at the exact same screen Y.
        val resId = host.resources.getIdentifier("status_bar_height", "dimen", "android")
        val statusBarPx = if (resId > 0) host.resources.getDimensionPixelSize(resId) else 0
        if (statusBarPx > 0) {
            addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                val loc = IntArray(2)
                getLocationOnScreen(loc)
                mark.translationY = if (loc[1] > 0) -loc[1] / 2f else 0f
            }
        }

        // Start target gently recessed so it breathes forward as the splash fades out.
        applyFrame(0f)
        if (host.motionStyle() == "Off") {
            target.scaleX = 1f
            target.scaleY = 1f
        }
        handler.postDelayed(timeout, HOLD_MAX_MS)
    }

    /** Called when initial library indexing completes (or permission state is known). */
    fun markReady() {
        if (exiting || disposed) return
        val elapsed = SystemClock.elapsedRealtime() - startedAt
        val wait = (HOLD_MIN_MS - elapsed).coerceAtLeast(0L)
        handler.removeCallbacks(delayedExit)
        if (wait == 0L) beginExit() else handler.postDelayed(delayedExit, wait)
    }

    /** Single-source-of-truth progress hook (`0f` = solid logo, `1f` = fully revealed). */
    fun applyFrame(progress: Float) {
        val t = progress.coerceIn(0f, 1f)
        val e = EASE.getInterpolation(t)
        alpha = 1f - e
        val markScale = 1f + 0.18f * e
        mark.scaleX = markScale
        mark.scaleY = markScale
        mark.alpha = (1f - t * 1.25f).coerceIn(0f, 1f)
        val targetScale = 0.965f + 0.035f * e
        target.scaleX = targetScale
        target.scaleY = targetScale
    }

    private fun beginExit() {
        if (exiting || disposed) return
        exiting = true
        handler.removeCallbacks(timeout)
        handler.removeCallbacks(delayedExit)
        if (host.motionStyle() == "Off" || !isAttachedToWindow) {
            finishNow()
            return
        }
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = EXIT_DURATION_MS
            interpolator = android.view.animation.LinearInterpolator()
            addUpdateListener { applyFrame(it.animatedValue as Float) }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (!disposed) finishNow()
                }
            })
            start()
        }
    }

    private fun finishNow() {
        disposed = true
        target.scaleX = 1f
        target.scaleY = 1f
        (parent as? ViewGroup)?.removeView(this)
        onDone()
    }

    fun dispose() {
        disposed = true
        handler.removeCallbacksAndMessages(null)
        animator?.cancel()
        animator = null
        target.scaleX = 1f
        target.scaleY = 1f
        (parent as? ViewGroup)?.removeView(this)
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacksAndMessages(null)
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }
}
