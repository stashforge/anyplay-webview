package dev.anyplay.webview

import android.animation.ValueAnimator
import android.view.View
import android.view.ViewGroup
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.animation.Animator
import android.animation.AnimatorListenerAdapter

internal const val PARALLAX = "Expressive Parallax"
internal const val ZOOM = "Depth Zoom"
internal const val SLIDE = "Classic Slide"
internal const val OFF = "Off"
internal val pageMotionStyles = listOf(PARALLAX, ZOOM, SLIDE, OFF)

internal fun normalizeMotionStyle(raw: String): String = when (raw) {
    "Slide" -> SLIDE
    "Fade" -> ZOOM
    in pageMotionStyles -> raw
    else -> PARALLAX
}

/** Clip to the old pane, including in the two-column settings layout. */
internal class OutgoingPage(view: View, image: Bitmap) : BitmapDrawable(view.resources,image) {
    var shift = 0f
    var reveal = 0f
    init { setBounds(view.left,view.top,view.right,view.bottom) }
    override fun draw(canvas: Canvas) {
        val save = canvas.save()
        canvas.clipRect(bounds.left + maxOf(0f,-reveal),bounds.top.toFloat(),
            bounds.right - maxOf(0f,reveal),bounds.bottom.toFloat())
        canvas.translate(shift,0f)
        super.draw(canvas)
        canvas.restoreToCount(save)
    }
}

/** Capture only the outgoing pane before rebuilding it. Never capture pairing details. */
internal fun View.outgoingPage(): OutgoingPage? {
    if (!isShown || width == 0 || height == 0 || context.motionStyle() != PARALLAX) return null
    val scale = minOf(1f,1440f / maxOf(width,height))
    val image = Bitmap.createBitmap(maxOf(1,(width*scale).toInt()),maxOf(1,(height*scale).toInt()),Bitmap.Config.ARGB_8888)
    draw(Canvas(image).apply {
        drawColor(Appearance(context).settingsBackground())
        scale(scale,scale)
    })
    return OutgoingPage(this,image)
}

internal fun View.enterPage(forward: Boolean, outgoing: OutgoingPage? = null) {
    val container = parent as? ViewGroup ?: return
    (container.getTag(R.id.page_motion) as? ValueAnimator)?.cancel()
    animate().cancel()
    fun settle() {
        translationX = 0f
        alpha = 1f
        scaleX = 1f
        scaleY = 1f
    }
    settle()
    val style = context.motionStyle()
    val distance = width.takeIf { it > 0 } ?: container.width
    if (distance == 0 || style == OFF) return
    val direction = if ((layoutDirection == View.LAYOUT_DIRECTION_RTL) == forward) -1f else 1f
    val travel = distance * direction * when (style) {
        PARALLAX -> if (!forward) .18f else if (outgoing != null) 1f else .34f
        SLIDE -> if (forward) .24f else .12f
        else -> 0f
    }
    val zoom = when (style) {
        PARALLAX -> if (outgoing != null) 0f else if (forward) -.015f else .015f
        ZOOM -> if (forward) -.07f else .05f
        else -> 0f
    }
    val layer = outgoing?.takeIf { style == PARALLAX }
    if (layer != null) container.overlay.add(layer)
    fun frame(progress: Float) {
        translationX = travel * (1f-progress)
        scaleX = 1f + zoom * (1f-progress)
        scaleY = scaleX
        alpha = if (layer == null) progress else 1f
        if (layer != null) {
            // The foreground covers the entire width. The rear pane travels only 18%.
            // Clip at the moving seam so transparent row gaps never show the other page.
            val displacement = layer.bounds.width() * direction * progress
            layer.shift = -displacement * if (forward) .18f else 1f
            layer.reveal = if (forward) displacement else 0f
            layer.invalidateSelf()
        }
    }
    val clock = ValueAnimator.ofFloat(0f,1f)
    val detach = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) = Unit
        override fun onViewDetachedFromWindow(v: View) = clock.cancel()
    }
    addOnAttachStateChangeListener(detach)
    container.setTag(R.id.page_motion,clock)
    frame(0f)
    clock.apply {
        duration = when (style) { PARALLAX -> 320L; ZOOM -> 280L; else -> 260L }
        interpolator = Ui.ease
        addUpdateListener { frame(it.animatedFraction) }
        addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                if (layer != null) container.overlay.remove(layer)
                removeOnAttachStateChangeListener(detach)
                container.setTag(R.id.page_motion,null)
                settle()
            }
        })
        start()
    }
}

internal fun android.content.Context.preferredMotionStyle(): String =
    normalizeMotionStyle(getSharedPreferences("library", 0).getString("motion", null).orEmpty())

internal fun android.content.Context.motionStyle(): String =
    if (!ValueAnimator.areAnimatorsEnabled()) "Off"
    else preferredMotionStyle()

internal fun afterEdit(action: () -> Unit) = object : android.text.TextWatcher {
    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
    override fun afterTextChanged(s: android.text.Editable?) = action()
}
