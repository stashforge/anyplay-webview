package dev.anyplay.webview

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.TextView

/** The check grows from the lower leading corner while the label makes room. */
internal fun Drawable.drawSelectionCheck(canvas: Canvas, amount: Float, rtl: Boolean) {
    if (amount <= 0f) return
    alpha = (255*amount).toInt()
    val anchor = if (rtl) bounds.right else bounds.left
    canvas.save()
    canvas.scale(amount,amount,anchor.toFloat(),bounds.bottom.toFloat())
    draw(canvas)
    canvas.restore()
}

/** The cell stays full width. Its wrap-content children are centred as one group. */
internal fun Context.checkedSegment(label: String, accent: Int, ink: Int, tint: Int,
                                    choose: () -> Unit): Pair<View,(Boolean) -> Unit> {
    val cell = LinearLayout(this).apply {
        gravity = Gravity.CENTER
        isBaselineAligned = false
        isFocusable = true
        contentDescription = label
        accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View,info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host,info)
                info.className = RadioButton::class.java.name
                info.isCheckable = true
                info.isChecked = host.isSelected
            }
        }
        pressFeedback(0)
        setOnClickListener { if (!isSelected) { selectionPulse(); choose() } }
    }
    val size = px(18)
    val gap = px(8)
    val icon = getDrawable(R.drawable.ic_check)!!.mutate().apply {
        setTint(accent)
        setBounds(0,0,size,size)
    }
    var progress = 0f
    val check = object : View(this) {
        override fun onDraw(canvas: Canvas) {
            icon.drawSelectionCheck(canvas,progress,layoutDirection == LAYOUT_DIRECTION_RTL)
        }
    }
    val text = TextView(this).apply {
        text = label
        typeface = compactTitleFace
        textSize = Ui.secondary
        includeFontPadding = false
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        gravity = Gravity.CENTER
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    cell.addView(check,LinearLayout.LayoutParams(size,size).apply { marginEnd = gap })
    cell.addView(text,LinearLayout.LayoutParams(-2,-2))
    val colors = ArgbEvaluator()
    fun render(value: Float) {
        progress = value
        val sign = if (cell.layoutDirection == View.LAYOUT_DIRECTION_RTL) 1 else -1
        text.translationX = sign*(size+gap)*.5f*(1f-value)
        text.setTextColor(colors.evaluate(value,ink,accent) as Int)
        cell.setBackgroundColor(colors.evaluate(value,tint and 0xffffff,tint) as Int)
        check.invalidate()
    }
    var running: ValueAnimator? = null
    cell.addOnLayoutChangeListener { _,_,_,_,_,_,_,_,_ -> render(progress) }
    val select: (Boolean) -> Unit = { active ->
        cell.isSelected = active
        running?.cancel()
        val end = if (active) 1f else 0f
        if (!cell.isLaidOut || motionStyle() == "Off" || progress == end) render(end)
        else running = ValueAnimator.ofFloat(progress,end).apply {
            duration = Ui.quick
            interpolator = Ui.ease
            addUpdateListener { render(it.animatedValue as Float) }
            start()
        }
    }
    return cell to select
}
