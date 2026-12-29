package dev.anyplay.webview

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.View

/** Fixed bounds, independent of the touch hotspot. Only the overlay opacity changes. */
internal fun View.pressFeedback(radiusDp: Int, tint: Int = R.color.press_control, showPress: Boolean = true,
                                verticalInset: Int = 0, inset: Int = 0) {
    stateListAnimator = null
    val radius = radiusDp * resources.displayMetrics.density
    val states = PressStates()
    fun highlight(): android.graphics.drawable.Drawable = GradientDrawable().apply {
        states.highlights.add(this)
        cornerRadius = radius
        setColor(context.getColor(tint))
    }.let {
        if (inset > 0) android.graphics.drawable.InsetDrawable(it, inset, inset, inset, inset)
        else if (verticalInset == 0) it
        else android.graphics.drawable.InsetDrawable(it, 0, verticalInset, 0, verticalInset)
    }
    foregroundGravity = Gravity.FILL
    foreground = states.apply {
        if (showPress) addState(intArrayOf(android.R.attr.state_enabled, android.R.attr.state_pressed), highlight())
        addState(intArrayOf(android.R.attr.state_focused), highlight())
        addState(intArrayOf(), ColorDrawable(Color.TRANSPARENT))
        setExitFadeDuration(110)
    }
}

// Match the background even when Android cannot clip an asymmetric outline.
internal class PressStates : StateListDrawable() {
    val highlights = mutableListOf<GradientDrawable>()
    fun matchCorners(radii: FloatArray) {
        highlights.forEach { it.cornerRadii = radii }
    }
}

/** Keep the hit area stable and the playback surface unobstructed. */
internal fun android.widget.ImageButton.transportFeedback() {
    pressFeedback(48,showPress = false)
    val states = android.animation.StateListAnimator()
    fun state(pressed: Boolean) {
        val scale = if (pressed) .91f else 1f
        val animation = android.animation.ObjectAnimator.ofPropertyValuesHolder(this,
            android.animation.PropertyValuesHolder.ofFloat(View.SCALE_X,scale),
            android.animation.PropertyValuesHolder.ofFloat(View.SCALE_Y,scale),
            android.animation.PropertyValuesHolder.ofInt("imageAlpha",if (pressed) 185 else 255))
        animation.duration = if (context.motionStyle()=="Off") 0 else if (pressed) 80 else 150
        animation.interpolator = Ui.ease
        states.addState(if (pressed) intArrayOf(android.R.attr.state_pressed) else intArrayOf(),animation)
    }
    state(true)
    state(false)
    stateListAnimator = states
}
