package dev.anyplay.webview

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.CompoundButton
import kotlin.math.abs

/** One accessible checkable row, with the switch painted at its trailing edge. */
internal class AnyplaySwitch @JvmOverloads constructor(context: Context, palette: Appearance = Appearance(context), rowFeedback: Boolean = true) :
    CompoundButton(context,null,0) {
    private val trackWidth = context.px(44)
    private val trackRadius = context.px(13).toFloat()
    private val thumbRadius = context.px(10).toFloat()
    private val travel = trackWidth - 2*trackRadius
    private val gap = context.px(12)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val off = palette.color(R.color.track_inactive)
    private val on = palette.color(R.color.accent)
    private val thumbOn = if (Color.luminance(on) > .8) Color.DKGRAY else Color.WHITE
    private var position = 0f
    private var blend = 0f
    private var motion: ValueAnimator? = null
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var origin = 0f
    private var tracking = false
    private var dragging = false
    private val rtl get() = layoutDirection == LAYOUT_DIRECTION_RTL
    private val leftEdge get() = if (rtl) paddingLeft else width-paddingRight-trackWidth
    private val reserved get() = trackWidth + if (text.isNullOrEmpty()) 0 else gap

    init {
        background = null
        buttonDrawable = null
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        minWidth = context.px(Ui.touch)
        minHeight = context.px(Ui.touch)
        isClickable = true
        isFocusable = true
        setTextColor(palette.color(R.color.text_primary))
        pressFeedback(12,showPress = rowFeedback)
    }

    override fun getAccessibilityClassName() = "android.widget.Switch"
    override fun getCompoundPaddingLeft() = super.getCompoundPaddingLeft() + if (rtl) reserved else 0
    override fun getCompoundPaddingRight() = super.getCompoundPaddingRight() + if (rtl) 0 else reserved

    override fun performClick(): Boolean {
        selectionPulse()
        super.performClick()
        return true
    }

    override fun setChecked(checked: Boolean) {
        val was = isChecked
        super.setChecked(checked)
        if (was != isChecked) settle()
    }

    private fun settle() {
        motion?.cancel()
        val target = if (isChecked) 1f else 0f
        if (!isLaidOut || !isAttachedToWindow || context.motionStyle() == "Off") {
            position = target
            blend = target
            invalidate()
            return
        }
        val start = position
        val colorStart = blend
        motion = ValueAnimator.ofFloat(0f,1f).apply {
            duration = Ui.change
            interpolator = android.view.animation.LinearInterpolator()
            addUpdateListener {
                val t = it.animatedFraction
                position = start + (target-start)*Ui.ease.getInterpolation(t)
                val colorTime = (t*Ui.change/Ui.quick).coerceAtMost(1f)
                blend = colorStart + (target-colorStart)*Ui.ease.getInterpolation(colorTime)
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        motion?.cancel()
        position = if (isChecked) 1f else 0f
        blend = position
        tracking = false
        dragging = false
        super.onDetachedFromWindow()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return super.onTouchEvent(event)
        val dx = event.x-downX
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                origin = position
                tracking = downX >= leftEdge-slop && downX <= leftEdge+trackWidth+slop
                dragging = false
            }
            MotionEvent.ACTION_MOVE -> if (tracking) {
                if (!dragging && abs(dx)>slop && abs(dx)>abs(event.y-downY)) {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    motion?.cancel()
                    dragging = true
                    val cancel = MotionEvent.obtain(event)
                    cancel.action = MotionEvent.ACTION_CANCEL
                    super.onTouchEvent(cancel)
                    cancel.recycle()
                }
                if (dragging) {
                    position = (origin + (if (rtl) -dx else dx)/travel).coerceIn(0f,1f)
                    blend = position
                    invalidate()
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                tracking = false
                if (dragging) {
                    dragging = false
                    if (event.actionMasked == MotionEvent.ACTION_UP && (position >= .5f) != isChecked) performClick()
                    else settle()
                    return true
                }
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val x = leftEdge.toFloat()
        val y = height/2f
        paint.color = mix(off,on,blend)
        canvas.drawRoundRect(x,y-trackRadius,x+trackWidth,y+trackRadius,trackRadius,trackRadius,paint)
        val cx = x+trackRadius+travel*(if (rtl) 1f-position else position)
        val stretch = thumbRadius*.12f*4f*position*(1f-position)
        val radius = if (isPressed) thumbRadius*1.06f else thumbRadius
        paint.color = mix(Color.WHITE,thumbOn,blend)
        canvas.drawOval(cx-radius-stretch,y-radius,cx+radius+stretch,y+radius,paint)
    }

    private fun mix(a: Int,b: Int,t: Float): Int {
        fun component(from: Int,to: Int) = (from+(to-from)*t).toInt()
        return Color.rgb(component(Color.red(a),Color.red(b)),component(Color.green(a),Color.green(b)),
            component(Color.blue(a),Color.blue(b)))
    }
}
