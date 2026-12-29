package dev.anyplay.webview

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import kotlin.math.roundToInt

/** Only expose the clipped portion, keeping the controlling switch on screen. */
internal fun revealDistance(top: Int, bottom: Int, viewport: Int, inset: Int): Int {
    if (bottom <= viewport) return 0
    return minOf(bottom - viewport + inset, top.coerceAtLeast(0))
}

internal class SettingsScroll(context: Context) : ScrollView(context) {
    private var reveal: ValueAnimator? = null

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) reveal?.cancel()
        return super.dispatchTouchEvent(event)
    }

    override fun onDetachedFromWindow() {
        reveal?.cancel()
        super.onDetachedFromWindow()
    }

    fun expose(anchor: View, bodyHeight: Int, motion: Boolean) {
        reveal?.cancel()
        val rect = Rect()
        anchor.getDrawingRect(rect)
        offsetDescendantRectToMyCoords(anchor,rect)
        val start = scrollY
        val delta = revealDistance(rect.top-start,rect.bottom-start+bodyHeight,height,context.px(16))
        if (delta == 0) return
        if (!motion) {
            post { if (anchor.isAttachedToWindow) scrollTo(0,start+delta) }
            return
        }
        reveal = ValueAnimator.ofInt(start,start+delta).apply {
            duration = 320
            interpolator = Ui.ease
            addUpdateListener {
                if (anchor.isAttachedToWindow) scrollTo(0,it.animatedValue as Int) else it.cancel()
            }
            start()
        }
    }
}

/** Keep sibling views and their focus alive. Measure the target at the actual panel width. */
internal class ExpandableSettings(parent: SettingsGroup, initial: Boolean,
                                 private val content: SettingsGroup.() -> Unit) {
    private val anchor = parent.getChildAt(parent.childCount-1)
    private val body = SettingsGroup(parent,parent.colors,"")
    private var motion: ValueAnimator? = null
    private var expanded = initial

    init {
        if (initial) body.content() else body.visibility = View.GONE
        body.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) {
                motion?.cancel()
                finish()
            }
        })
    }

    private fun finish() {
        body.visibility = if (expanded) View.VISIBLE else View.GONE
        body.alpha = 1f
        body.layoutParams = body.layoutParams.apply { height = ViewGroup.LayoutParams.WRAP_CONTENT }
    }

    fun show(open: Boolean, reveal: Boolean = true) {
        if (expanded == open) return
        expanded = open
        motion?.cancel()
        val hidden = body.visibility == View.GONE
        val startHeight = if (hidden) 0 else body.height
        val startAlpha = if (hidden) 0f else body.alpha
        if (open && hidden) {
            body.removeAllViews()
            body.content()
        }
        val width = (body.parent as View).width
        if (width == 0 || !anchor.isAttachedToWindow) {
            finish()
            return
        }
        body.visibility = View.VISIBLE
        body.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.UNSPECIFIED)
        val target = if (open) body.measuredHeight else 0
        val animate = body.context.motionStyle()!="Off" && ValueAnimator.areAnimatorsEnabled()
        if (open && reveal) {
            val scroll = generateSequence(anchor.parent) { it.parent }.filterIsInstance<SettingsScroll>().firstOrNull()
            scroll?.expose(anchor,target,animate)
        }
        if (!animate) {
            finish()
            return
        }
        val endAlpha = if (open) 1f else 0f
        motion = ValueAnimator.ofFloat(0f,1f).apply {
            duration = if (open) 300L else 250L
            interpolator = android.view.animation.LinearInterpolator()
            addUpdateListener {
                val t = Ui.ease.getInterpolation(it.animatedFraction)
                val fade = Ui.ease.getInterpolation((it.currentPlayTime/180f).coerceAtMost(1f))
                body.alpha = startAlpha+(endAlpha-startAlpha)*fade
                body.layoutParams.height = (startHeight+(target-startHeight)*t).roundToInt()
                body.requestLayout()
                if (it.animatedFraction >= 1f) finish()
            }
            start()
        }
    }
}
