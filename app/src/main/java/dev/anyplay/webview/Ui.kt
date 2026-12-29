package dev.anyplay.webview

import android.content.Context
import android.view.View
import android.view.animation.PathInterpolator
import kotlin.math.roundToInt

/** Design dimensions are dp, type sizes are sp, motion durations are milliseconds. */
internal object Ui {
    const val gutter = 16
    const val inset = 20
    const val gap = 12
    const val section = 24
    const val glyph = 24
    const val touch = 48
    const val header = 64
    const val dock = 76
    const val smallRadius = 12
    const val cardRadius = 16
    const val sheetRadius = 24
    const val title = 26f
    const val compact = 20f
    const val body = 16f
    const val secondary = 14f
    const val caption = 12f
    const val subtitleMotion = 310L
    val subtitleEase = PathInterpolator(.33f,0f,.2f,1f)
    const val quick = 180L
    const val change = 220L
    const val page = 280L
    val ease = PathInterpolator(.2f,0f,0f,1f)
}

internal fun Context.px(dp: Int) = (dp * resources.displayMetrics.density).roundToInt()

/** Animate only the incoming controls. Their container already owns the final bounds. */
internal fun View.revealControls(fromBottom: Boolean = false) {
    animate().cancel()
    alpha = 1f
    translationY = 0f
    if (!isLaidOut && !parentIsReady()) return
    val style = context.motionStyle()
    if (style == "Off") return
    if (style == SLIDE || style == PARALLAX) translationY = context.px(if (fromBottom) 12 else -8).toFloat()
    alpha = 0f
    animate().alpha(1f).translationY(0f).setStartDelay(0).setDuration(Ui.change).setInterpolator(Ui.ease).start()
}

private fun View.parentIsReady() = (parent as? View)?.isLaidOut == true

internal fun Context.dockItem(label: String, icon: Int, rail: Boolean = false) = android.widget.LinearLayout(this).apply {
    orientation = android.widget.LinearLayout.VERTICAL
    gravity = android.view.Gravity.CENTER
    contentDescription = label
    isFocusable = true
    addView(android.widget.ImageView(context).apply {
        setImageResource(icon)
        scaleType = android.widget.ImageView.ScaleType.CENTER
    }, if (rail) android.widget.LinearLayout.LayoutParams(px(56),px(56)) else android.widget.LinearLayout.LayoutParams(px(64), px(32)))
    addView(android.widget.TextView(context).apply {
        text = label
        setSingleLine()
        if (rail) visibility = View.GONE
        gravity = android.view.Gravity.CENTER
        textSize = 12f
        setAutoSizeTextTypeUniformWithConfiguration(9,12,1,android.util.TypedValue.COMPLEX_UNIT_SP)
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        setPadding(0,px(4),0,0)
    })
}

internal fun Context.iconButton(icon: Int, label: String, tint: Int, click: () -> Unit) =
    android.widget.ImageButton(this).apply {
        setImageResource(icon)
        contentDescription = label
        tooltipText = label
        background = null
        setColorFilter(tint)
        pressFeedback(Ui.touch / 2)
        setOnClickListener { selectionPulse(); click() }
    }
