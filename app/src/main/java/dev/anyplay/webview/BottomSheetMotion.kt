package dev.anyplay.webview

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator

/** One clock for the surface, its contents and the background dim. */
internal class BottomSheetMotion(
    private val panel: ViewGroup,
    private val horizontal: () -> Boolean = { false },
    private val dim: (Float) -> Unit
) {
    private val extent get() = if (horizontal()) panel.width else panel.height
    private var offset: Float
        get() = if (horizontal()) panel.translationX else panel.translationY
        set(value) {
            if (horizontal()) panel.translationX = value else panel.translationY = value
        }
    private val style = panel.context.motionStyle()
    private var animator: ValueAnimator? = null
    private var brightness = 0f
    var closing = false
        private set

    private fun backdrop(amount: Float) {
        if (brightness == amount) return
        brightness = amount
        dim(amount)
    }

    private val slides = style == SLIDE || style == PARALLAX
    private fun depth(amount: Float) {
        val scale = if (style == ZOOM) 1f - amount * .07f else 1f
        panel.scaleX = scale
        panel.scaleY = scale
        if (style == PARALLAX) {
            val shift = -(amount * extent * .14f).toInt()
            if (horizontal()) panel.scrollTo(shift,0) else panel.scrollTo(0,shift)
        }
    }

    fun stop() {
        animator?.removeAllListeners()
        animator?.cancel()
        animator = null
    }

    private fun runMotion(ms: Long, end: () -> Unit = {}, frame: (Float) -> Unit) {
        stop()
        val clock = ValueAnimator.ofFloat(0f,1f).apply {
            duration = ms
            interpolator = LinearInterpolator()
            addUpdateListener { frame(it.animatedFraction) }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    animator = null
                    end()
                }
            })
        }
        animator = clock
        clock.start()
    }

    fun open() {
        if (style == "Off") {
            backdrop(1f)
            return
        }
        panel.alpha = 0f
        panel.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
            override fun onLayoutChange(v: View,l:Int,t:Int,r:Int,b:Int,ol:Int,ot:Int,or:Int,ob:Int) {
                panel.removeOnLayoutChangeListener(this)
                if (closing) return
                val duration = when (style) { PARALLAX -> 320L; ZOOM -> 280L; else -> 260L }
                runMotion(duration) { fraction ->
                    val ms = fraction * duration
                    val progress = Ui.ease.getInterpolation(fraction)
                    offset = if (slides) extent*(1f-progress) else 0f
                    panel.alpha = if (slides) 1f else progress
                    depth(1f-progress)
                    backdrop(Ui.ease.getInterpolation((ms/180f).coerceAtMost(1f)))
                }
            }
        })
    }

    fun drag(distance: Float) {
        stop()
        depth(0f)
        panel.alpha = 1f
        offset = distance.coerceIn(0f,extent.toFloat())
        backdrop(1f-offset/extent.coerceAtLeast(1))
    }

    fun settle() {
        val start = offset
        if (style == "Off") return drag(0f)
        val initial = brightness
        runMotion(200) {
            val progress = Ui.ease.getInterpolation(it)
            offset = start*(1f-progress)
            backdrop(initial+(1f-initial)*progress)
        }
    }

    fun close(finish: () -> Unit) {
        if (closing) return
        closing = true
        stop()
        if (style == "Off" || !panel.isLaidOut || !panel.isAttachedToWindow) return finish()
        val start = offset
        val distance = if (slides) extent-start else 0f
        val alpha = panel.alpha
        val initial = brightness
        val startDepth = if (style == ZOOM) 1f-alpha else 0f
        runMotion(200,finish) {
            depth(startDepth + (1f-startDepth)*it)
            offset = start+distance*SheetMotion.accelerate.getInterpolation(it)
            panel.alpha = alpha*(1f-it)
            backdrop(initial*(1f-it))
        }
    }
}
