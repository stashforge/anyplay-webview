package dev.anyplay.webview.player

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.*
import dev.anyplay.webview.motionStyle
import dev.anyplay.webview.Appearance
import dev.anyplay.webview.R
import kotlin.math.roundToInt

internal fun nextPlaybackRate(current: Double): Double =
    listOf(1.0,1.25,1.5,1.75,2.0,2.5,3.0).firstOrNull { it > current + .001 } ?: 1.0

internal class PlayerFeedback(private val overlay: PlayerChrome) : FrameLayout(overlay.context) {
    private val palette = Appearance(context,player = true)
    private fun dp(n: Int) = (n * resources.displayMetrics.density).roundToInt()
    private fun shape(color: Int, r: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(r).toFloat()
    }
    val tap = TapSeekFeedback(context).also { addView(it, LayoutParams(-1,-1)) }
    private val spinner = BufferingRing(context).also {
        val diameter = dp(overlay.playDiameterDp)
        addView(it,LayoutParams(diameter,diameter,Gravity.CENTER))
    }
    private var waiting = false
    private var buffering = false
    private val showSpinner = Runnable {
        buffering = true
        updateCenter()
    }

    fun loading(active: Boolean) {
        if (waiting == active) return
        waiting = active
        if (active) postDelayed(showSpinner,160)
        else {
            removeCallbacks(showSpinner)
            buffering = false
            updateCenter()
        }
    }

    private fun updateCenter() {
        spinner.show(buffering && label.visibility != VISIBLE)
        overlay.centerBusy(label.visibility == VISIBLE)
    }

    /** Keep the buffering indicator centered on the video frame when docked for subtitle styling. */
    fun followVideo(tx: Float, ty: Float, durationMs: Long, interpolator: android.animation.TimeInterpolator? = null) {
        spinner.animate().cancel()
        if (durationMs <= 0L) {
            spinner.translationX = tx
            spinner.translationY = ty
        } else {
            spinner.animate().translationX(tx).translationY(ty).setDuration(durationMs)
                .setInterpolator(interpolator ?: dev.anyplay.webview.Ui.ease).start()
        }
    }

    private val label = TextView(context).apply {
        gravity = Gravity.CENTER
        textSize = 28f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(Color.WHITE)
        setShadowLayer(dp(5).toFloat(),0f,1f,Color.BLACK)
        visibility = GONE
    }.also { addView(it, LayoutParams(-2,-2,Gravity.CENTER)) }
    private val fast = TextView(context).apply {
        text = "2×"
        textSize = 15f
        setTextColor(Color.WHITE)
        setPadding(dp(16),dp(8),dp(16),dp(8))
        background = shape(palette.color(R.color.player_menu),24)
        visibility = GONE
    }.also { addView(it,LayoutParams(-2,-2,Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(24) }) }

    private val amount = TextView(context).apply {
        textSize = 14f
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
    }
    private val glyph = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER
        setColorFilter(Color.WHITE)
    }
    private val fill = View(context).apply { setBackgroundColor(palette.color(R.color.player_accent)) }
    private val bar = FrameLayout(context).apply {
        clipToOutline = true
        background = shape(palette.color(R.color.order_surface),12)
        addView(fill,LayoutParams(-1,-1,Gravity.BOTTOM))
    }
    private val meter = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(8),dp(8),dp(8),dp(8))
        background = shape(palette.color(R.color.player_menu),24)
        addView(amount,LinearLayout.LayoutParams(-1,dp(36)))
        addView(bar,LinearLayout.LayoutParams(-1,0,1f))
        addView(glyph,LinearLayout.LayoutParams(-1,dp(36)))
        visibility = GONE
    }.also { addView(it,LayoutParams(dp(48),dp(250))) }

    private val flash = ImageView(context).apply {
        setColorFilter(Color.WHITE)
        setPadding(dp(14),dp(14),dp(14),dp(14))
        background=shape(0x99000000.toInt(),32)
        visibility=GONE
    }.also { addView(it,LayoutParams(dp(64),dp(64),Gravity.CENTER)) }
    private val reset = TextView(context).apply {
        setText(R.string.reset_video_zoom)
        gravity=Gravity.CENTER
        setTextColor(Color.WHITE)
        background=shape(0xbb000000.toInt(),24)
        visibility=GONE
    }.also { addView(it,LayoutParams(dp(128),dp(48),Gravity.CENTER).apply { topMargin=dp(56) }) }
    fun transport(paused:Boolean) {
        clear()
        flash.setImageResource(if(paused) R.drawable.ic_material_round_pause else R.drawable.ic_material_round_play_arrow)
        flash.alpha=1f
        flash.visibility=VISIBLE
        overlay.centerBusy(true)
        flash.animate().alpha(0f).setStartDelay(350).setDuration(if(context.motionStyle()=="Off") 0 else 150)
            .withEndAction { flash.visibility=GONE; updateCenter() }.start()
    }
    fun zoom(value:VideoZoom,restore:()->Unit) {
        message(value.message,if(value.factor>1) 1600 else 850)
        if(value.factor>1) {
            reset.visibility=VISIBLE
            reset.setOnClickListener { restore() }
        }
    }
    private val clearText = Runnable {
        flash.animate().cancel()
        flash.visibility=GONE
        reset.visibility=GONE
        label.visibility = GONE
        updateCenter()
    }
    val showingLevel get() = meter.visibility == VISIBLE
    private val clearLevel = Runnable {
        meter.animate().alpha(0f).setDuration(160).withEndAction { meter.visibility = GONE }.start()
    }
    fun message(text: String, timeout: Long = 850) {
        removeCallbacks(clearText)
        flash.animate().cancel()
        flash.visibility=GONE
        reset.visibility=GONE
        tap.clear()
        label.text = text
        label.visibility = VISIBLE
        updateCenter()
        if (timeout > 0) postDelayed(clearText,timeout)
    }
    fun clear() {
        tap.clear()
        removeCallbacks(clearText)
        clearText.run()
    }
    fun boost(enabled: Boolean) {
        fast.visibility = if (enabled) VISIBLE else GONE
    }
    fun level(volume: Boolean, fraction: Float, ceiling: Int = 100) {
        overlay.visibility = GONE
        clear()
        removeCallbacks(clearLevel)
        meter.animate().cancel()
        if (meter.visibility != VISIBLE || meter.tag != volume) {
            meter.tag = volume
            val edge = dp(24)
            val meterHeight = minOf(dp(250),(height-2*edge).coerceAtLeast(dp(112)))
            meter.layoutParams = LayoutParams(dp(48),meterHeight,
                Gravity.CENTER_VERTICAL or if (volume == (layoutDirection == LAYOUT_DIRECTION_LTR)) Gravity.START else Gravity.END).apply {
                leftMargin = edge + overlay.paddingLeft
                rightMargin = edge + overlay.paddingRight
            }
            glyph.setImageResource(if (volume) R.drawable.ic_material_round_volume_up else R.drawable.ic_material_round_light_mode)
            meter.visibility = VISIBLE
        }
        meter.alpha = 1f
        amount.text = context.getString(R.string.number,(fraction*100).roundToInt())
        fill.pivotY = bar.height.toFloat()
        val boost = ((fraction-1f)*4).coerceIn(0f,1f)
        val amber = 0xffffb74d.toInt()
        fun tint(from: Int) = android.animation.ArgbEvaluator().evaluate(boost,from,amber) as Int
        fill.setBackgroundColor(tint(palette.color(R.color.player_accent)))
        glyph.setColorFilter(tint(Color.WHITE))
        amount.setTextColor(tint(Color.WHITE))
        fill.scaleY = (fraction*100/ceiling).coerceIn(0f,1f)
        if (bar.height == 0) bar.post { fill.pivotY = bar.height.toFloat() }
        postDelayed(clearLevel,700)
    }
}
