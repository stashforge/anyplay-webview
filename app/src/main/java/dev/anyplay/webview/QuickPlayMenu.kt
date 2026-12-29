package dev.anyplay.webview

import android.animation.ValueAnimator
import android.app.Activity
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import android.widget.*

/** Smooth reversible cross-fade + rotate + scale morph between the play and close icons. */
private class MorphFabDrawable(
    private val play: Drawable,
    private val close: Drawable,
    tint: Int,
) : Drawable() {
    var progress: Float = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidateSelf()
        }

    init {
        play.setTint(tint)
        close.setTint(tint)
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        play.bounds = bounds
        close.bounds = bounds
    }

    override fun draw(canvas: Canvas) {
        val cx = bounds.exactCenterX()
        val cy = bounds.exactCenterY()
        val p = progress

        val playT = (p / 0.65f).coerceIn(0f, 1f)
        if (playT < 1f) {
            val inv = 1f - playT
            val scale = 0.6f + 0.4f * inv
            play.alpha = (inv * 255f).toInt().coerceIn(0, 255)
            canvas.save()
            canvas.scale(scale, scale, cx, cy)
            play.draw(canvas)
            canvas.restore()
        }

        val closeT = ((p - 0.35f) / 0.65f).coerceIn(0f, 1f)
        if (closeT > 0f) {
            val scale = 0.6f + 0.4f * closeT
            close.alpha = (closeT * 255f).toInt().coerceIn(0, 255)
            canvas.save()
            canvas.scale(scale, scale, cx, cy)
            close.draw(canvas)
            canvas.restore()
        }
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {
        play.colorFilter = colorFilter
        close.colorFilter = colorFilter
    }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/** One reversible timeline keeps the morphing FAB and sliding actions smoothly in sync. */
@android.annotation.SuppressLint("ViewConstructor") // Created in code with its owning controls, never inflated.
internal class QuickPlayMenu(host: Activity, palette: Appearance, private val button: ImageButton,
                            browse: () -> Unit, resume: () -> Unit) : FrameLayout(host) {
    private val stack = LinearLayout(host).apply {
        orientation = LinearLayout.VERTICAL
        clipChildren = false
        clipToPadding = false
    }
    // Rounded scrim matching the library card bounds (8,0,8,8dp, 24dp radius) tinted to the outer app_background.
    private val scrim = android.view.View(host).apply {
        val outer = palette.color(R.color.app_background)
        val scrimAlpha = if (palette.light) 0xC2 else 0xC7
        background = GradientDrawable().apply {
            setColor((outer and 0x00FFFFFF) or (scrimAlpha shl 24))
            cornerRadius = host.px(24).toFloat()
        }
        alpha = 0f
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val iconMorph = MorphFabDrawable(
        host.getDrawable(R.drawable.ic_material_round_play_arrow)!!.mutate(),
        host.getDrawable(R.drawable.ic_fab_close)!!.mutate(),
        palette.color(R.color.on_accent),
    )
    private val fabBackground = button.background?.mutate() as? GradientDrawable
    private val fabStartRadius = context.px(16).toFloat()
    private val fabCircleRadius = context.px(28).toFloat()
    private val openEase = PathInterpolator(0.16f, 1f, 0.3f, 1f)
    private val closeEase = PathInterpolator(0.4f, 0f, 0.8f, 0.2f)
    private var expanded = false
    private var progress = 0f
    private var animationDriver: ValueAnimator? = null

    init {
        visibility = GONE
        clipChildren = false
        clipToPadding = false
        setOnClickListener { close() }
        addView(scrim, LayoutParams(-1, -1).apply {
            setMargins(host.px(8), 0, host.px(8), host.px(8))
        })
        button.setImageDrawable(iconMorph)
        val scroll = ScrollView(host).apply {
            clipChildren = false
            clipToPadding = false
            overScrollMode = OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
            addView(stack)
        }
        addView(scroll,LayoutParams(-2,-2,Gravity.BOTTOM or Gravity.END).apply {
            marginEnd = host.px(20)
            bottomMargin = host.px(88)
        })
        fun action(label: String, icon: Int, run: () -> Unit) {
            val tint = palette.color(R.color.text_primary)
            val rim = if (palette.light) 0x1A000000 else (palette.color(R.color.accent) and 0x00FFFFFF) or 0x26000000
            val item = LinearLayout(host).apply {
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = host.px(Ui.touch)
                elevation = host.px(8).toFloat()
                background = GradientDrawable().apply {
                    cornerRadius = host.px(24).toFloat()
                    setColor(palette.color(R.color.dialog_surface))
                    setStroke(host.px(1), rim)
                }
                pressFeedback(24)
                setPaddingRelative(host.px(20),0,host.px(16),0)
                addView(TextView(host).apply {
                    text = label
                    textSize = Ui.body
                    useSettingsFont(500)
                    setTextColor(tint)
                })
                addView(ImageView(host).apply {
                    setImageResource(icon)
                    setColorFilter(palette.color(R.color.accent))
                },LinearLayout.LayoutParams(host.px(Ui.glyph),host.px(Ui.glyph)).apply { marginStart = host.px(Ui.gap) })
                setOnClickListener { if (close()) run() }
            }
            stack.addView(item,LinearLayout.LayoutParams(-2,-2).apply {
                gravity = Gravity.END
                topMargin = host.px(8)
            })
        }
        action("Recently played",R.drawable.ms_history,resume)
        action("Open link",R.drawable.ic_tab_link,host::openStream)
        action("Open file",R.drawable.ic_video_file,browse)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) parent.requestDisallowInterceptTouchEvent(true)
        if (event.actionMasked == MotionEvent.ACTION_MOVE && isPressed) close()
        return super.dispatchTouchEvent(event)
    }

    fun toggle() = show(!expanded)
    fun close(): Boolean {
        if (!expanded) return false
        show(false)
        return true
    }

    private fun show(open: Boolean) {
        expanded = open
        animationDriver?.cancel()
        visibility = VISIBLE
        button.contentDescription = if (open) "Close play menu" else "Play options"
        val target = if (open) 1f else 0f
        if (context.motionStyle() == OFF) {
            render(target)
            return
        }
        render(progress)
        animationDriver = ValueAnimator.ofFloat(progress,target).apply {
            interpolator = LinearInterpolator()
            duration = if (open) 340L else 220L
            addUpdateListener { render(it.animatedValue as Float) }
            start()
        }
    }

    /** Exposed for deterministic transition previews. */
    fun previewProgress(value: Float, open: Boolean = value > 0f) {
        expanded = open
        visibility = if (value > 0f || open) VISIBLE else GONE
        render(value.coerceIn(0f, 1f))
    }

    private fun render(value: Float) {
        progress = value
        if (!expanded && value == 0f) visibility = GONE
        val curve = if (expanded) openEase else closeEase
        val e = curve.getInterpolation(value)
        // Rotate the whole button smoothly around its center while morphing its rounded square (16dp) into a circle (28dp).
        fabBackground?.let { bg ->
            bg.cornerRadius = fabStartRadius + (fabCircleRadius - fabStartRadius) * e
            bg.invalidateSelf()
        }
        if (button.width > 0 && button.height > 0) {
            button.pivotX = button.width / 2f
            button.pivotY = button.height / 2f
        }
        button.rotation = 90f * e
        button.invalidateOutline()
        iconMorph.progress = e
        scrim.alpha = e
        val slideDir = if (layoutDirection == LAYOUT_DIRECTION_RTL) -1f else 1f
        val maxSlide = context.px(24).toFloat() * slideDir
        val count = stack.childCount
        for (i in 0 until count) {
            val rank = count - 1 - i // bottom item (nearest FAB) leads in
            val start = rank * 0.08f
            val local = ((value - start) / 0.80f).coerceIn(0f, 1f)
            val eased = curve.getInterpolation(local)
            stack.getChildAt(i).apply {
                alpha = eased
                pivotX = if (layoutDirection == LAYOUT_DIRECTION_RTL) 0f else width.toFloat()
                pivotY = height / 2f
                val scale = 0.95f + 0.05f * eased
                scaleX = scale
                scaleY = scale
                translationX = maxSlide * (1f - eased)
                translationY = 0f
            }
        }
    }
}
