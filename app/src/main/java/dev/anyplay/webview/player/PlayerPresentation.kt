package dev.anyplay.webview.player

import android.animation.ValueAnimator
import android.graphics.*
import android.graphics.drawable.Drawable
import android.widget.ImageView
import dev.anyplay.webview.Ui
import dev.anyplay.webview.motionStyle
import kotlin.math.roundToInt

internal fun decoderBadge(active: String?) = when (active) {
    "mediacodec" -> "HW+"
    null, "", "no" -> "SW"
    else -> "HW"
}

private fun String?.trackName() = this?.trim()?.takeUnless {
    it.isEmpty() || it.equals("und",true) || it.equals("unknown",true)
}

internal fun unknownStreamTrack(language: String?, title: String?): Boolean =
    language.trackName() == null && title.trackName() == null &&
        (title?.trim().equals("unknown",true) || language?.trim().equals("unknown",true))

internal fun trackLabel(language: String?, title: String?, kind: String, index: Int): String {
    val name = title.trackName() ?: "$kind Track #$index"
    return listOfNotNull(language.trackName(),name)
        .distinct().joinToString(" · ")
}

internal fun dismissPanel(distance: Float, extent: Int, speed: Float, fling: Int) =
    speed > fling || (distance > extent*.32f && speed > -fling)

/** Two halves of one triangle separate into pause bars. Retarget from the current frame. */
internal class TransportGlyph(private val target: ImageView) : Drawable() {
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    // Separate, untinted silhouette so player and Shorts image tints cannot create a halo.
    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x60000000
        maskFilter = BlurMaskFilter(.72f,BlurMaskFilter.Blur.NORMAL)
    }
    private val shape = Path()
    private var progress = 0f
    private var animator: ValueAnimator? = null
    init {
        target.setLayerType(android.view.View.LAYER_TYPE_SOFTWARE,null)
        target.setImageDrawable(this)
    }
    override fun getIntrinsicWidth() = (48 * target.resources.displayMetrics.density).roundToInt()
    override fun getIntrinsicHeight() = intrinsicWidth
    fun update(paused: Boolean, animate: Boolean) {
        animator?.cancel()
        val end = if (paused) 0f else 1f
        if (!animate || !target.isShown || target.context.motionStyle() == "Off") {
            progress = end
            invalidateSelf()
            return
        }
        animator = ValueAnimator.ofFloat(progress,end).apply {
            duration = Ui.quick
            interpolator = Ui.ease
            addUpdateListener { progress = it.animatedValue as Float; invalidateSelf() }
            start()
        }
    }

    override fun draw(canvas: Canvas) {
        val t = progress
        canvas.save()
        canvas.translate(bounds.left.toFloat(),bounds.top.toFloat())
        canvas.scale(bounds.width()/24f,bounds.height()/24f)
        shape.rewind()
        // Split the triangle at its midpoint. All corners are explicit and symmetric.
        if (t == 0f) {
            shape.moveTo(7f,6.4f)
            shape.quadTo(7f,4.6f,8.55f,5.5f)
            shape.lineTo(18.3f,11.1f)
            shape.quadTo(19.85f,12f,18.3f,12.9f)
            shape.lineTo(8.55f,18.5f)
            shape.quadTo(7f,19.4f,7f,17.6f)
            shape.close()
        } else {
            val r = .95f
            val left = 7f-t
            val inner = 13f-3*t
            val h = 3.5f+3.5f*t
            shape.moveTo(left,5f+r)
            shape.quadTo(left,5f,left+r,5f+.54f*(1-t))
            shape.lineTo(inner-r,12-h-.54f*(1-t))
            shape.quadTo(inner,12-h,inner,12-h+r*t)
            shape.lineTo(inner,12+h-r*t)
            shape.quadTo(inner,12+h,inner-r,12+h+.54f*(1-t))
            shape.lineTo(left+r,19f-.54f*(1-t))
            shape.quadTo(left,19f,left,19f-r)
            shape.close()
            val x = 13+t
            val right = 19-t
            val end = 7*t
            shape.moveTo(x,12-h+r*t)
            shape.quadTo(x,12-h,x+r,12-h+.54f*(1-t))
            shape.lineTo(right-r,12-end-.54f*(1-t))
            shape.quadTo(right,12-end,right,12-end+r*t)
            shape.lineTo(right,12+end-r*t)
            shape.quadTo(right,12+end,right-r,12+end+.54f*(1-t))
            shape.lineTo(x+r,12+h-.54f*(1-t))
            shape.quadTo(x,12+h,x,12+h-r*t)
            shape.close()
        }
        canvas.translate(0f,.35f)
        canvas.drawPath(shape,shadow)
        canvas.translate(0f,-.35f)
        canvas.drawPath(shape,brush)
        canvas.restore()
    }
    override fun setAlpha(alpha: Int) { brush.alpha = alpha; shadow.alpha = alpha*96/255; invalidateSelf() }
    override fun setColorFilter(filter: ColorFilter?) { brush.colorFilter = filter; invalidateSelf() }
    @Deprecated("Drawable opacity is no longer used")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** Full-bleed shading. Control insets never alter the gradient stops. */
internal fun playbackShade(context: android.content.Context) = android.graphics.drawable.PaintDrawable().apply {
    shape = android.graphics.drawable.shapes.RectShape()
    shaderFactory = object : android.graphics.drawable.ShapeDrawable.ShaderFactory() {
        override fun resize(width: Int, height: Int) = LinearGradient(0f,0f,0f,height.coerceAtLeast(1).toFloat(),
            intArrayOf(context.getColor(dev.anyplay.webview.R.color.video_scrim),
                0x8c000000.toInt(),0x2e000000,0,0,0x38000000,0xa6000000.toInt(),
                context.getColor(dev.anyplay.webview.R.color.video_bottom_scrim)),
            floatArrayOf(0f,.095f,.195f,.27f,.67f,.77f,.90f,1f), Shader.TileMode.CLAMP)
    }
}

// Some displays stop dimming before reaching the bottom of Android's range.
internal fun videoDimAlpha(level: Float) = .55f * (1f - level/.02f).coerceIn(0f,1f)
