package dev.anyplay.webview

import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/** Settings typography and dimensions. Shared in full pages and embedded panels. */
internal object SettingsUi {
    const val body = 15f
    const val sectionLabel = 14f
    const val rowMinHeight = 72
    const val rowGap = 4
    const val outerRadius = 24
    const val joinRadius = 5
    const val expandedTitle = 32f
    const val support = 13f
    const val icon = 20
    const val column = 192
    const val header = 56
    const val title = 22f
    const val quickPresets = 6
    const val searchHeight = 52
    const val searchRadius = 26
}

internal fun Appearance.settingsMuted(): Int {
    val base = color(R.color.text_secondary)
    return if (light || activeTheme.style(light).secondary != null) base else (base and 0x00FFFFFF) or 0xCC000000.toInt()
}

internal fun TextView.leading(icon: Int, tint: Int) {
    if (icon == 0) return
    val size = context.px(SettingsUi.icon)
    val drawable = context.getDrawable(icon)?.mutate() ?: return
    drawable.setTint(tint)
    drawable.setBounds(0,0,size,size)
    compoundDrawablePadding = context.px(14)
    setCompoundDrawablesRelative(drawable,null,null,null)
}

// A shared breakpoint prevents adjacent tracks drifting as labels and values change.
internal fun sliderInline(widthDp: Int, fontScale: Float) =
    widthDp >= SettingsUi.column + 2*Ui.gutter + 104 && fontScale <= 1.3f

/** A single trailing column for sliders, swatches and formatting. */
internal fun adaptiveRow(ctx: android.content.Context, label: TextView, control: View, compact: Boolean = false): LinearLayout =
    object : LinearLayout(ctx) {
        init {
            gravity = Gravity.CENTER_VERTICAL
            if (!compact) setPaddingRelative(ctx.px(Ui.gutter),ctx.px(4),ctx.px(Ui.gutter),ctx.px(4))
            addView(label,LayoutParams(0,-2))
            addView(control,LayoutParams(-2,-2))
        }

        override fun onMeasure(w: Int,h: Int) {
            val width = MeasureSpec.getSize(w)
            val room = width-paddingLeft-paddingRight
            val density = resources.displayMetrics.density
            val column = ctx.px(if (compact) 188 else SettingsUi.column)
            val slot = (room-column).coerceAtLeast(0)
            val scale = resources.configuration.fontScale
            val inline = if (compact) {
                // Relative drawables can be unresolved until the first child measurement.
                val leading = label.compoundDrawablesRelative[0]?.let {
                    it.bounds.width() + label.compoundDrawablePadding
                } ?: 0
                val textWidth = android.text.Layout.getDesiredWidth(label.text, label.paint)
                slot >= leading + label.paddingStart + label.paddingEnd + maxOf(ctx.px(72) * scale, textWidth)
            } else sliderInline(kotlin.math.round(width/density).toInt(), scale)
            orientation = if (inline) HORIZONTAL else VERTICAL
            label.layoutParams.width = if (inline) slot else -1
            label.minimumHeight = if (inline) 0 else ctx.px(36)
            control.layoutParams.width = if (inline) column else -1
            super.onMeasure(w,h)
        }
    }

internal fun settingLabel(ctx: android.content.Context, palette: Appearance, name: String, icon: Int) =
    TextView(ctx).apply {
        text = name
        textSize = SettingsUi.body
        useSettingsFont(400)
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        setTextColor(palette.color(R.color.text_primary))
        leading(icon,palette.color(R.color.text_secondary))
        if (icon == 0) setPaddingRelative(ctx.px(SettingsUi.icon+Ui.gap),0,0,0)
    }
