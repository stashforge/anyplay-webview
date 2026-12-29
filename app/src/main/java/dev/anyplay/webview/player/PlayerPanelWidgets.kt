package dev.anyplay.webview.player

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import dev.anyplay.webview.Appearance
import dev.anyplay.webview.R
import dev.anyplay.webview.menuAppearance
import dev.anyplay.webview.Ui
import dev.anyplay.webview.blendColor
import dev.anyplay.webview.motionStyle
import dev.anyplay.webview.pressFeedback
import dev.anyplay.webview.px

/** Compact rows share edges. Enlarge the layout itself for touch exploration. */
internal fun Context.panelTarget(compact: Int): Int =
    px(if (getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled == true)
        maxOf(compact, Ui.touch) else compact)

private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
private fun Int.withOpacityByte(alpha: Int) = (this and 0xffffff) or (alpha shl 24)

/** The line follows the measured tab bounds, including RTL and odd pixel widths. */
internal class PanelTabs(
    context: Context, labels: List<String>, palette: Appearance,
    pick: (Int) -> Unit
) : FrameLayout(context) {
    constructor(context: Context) : this(context, emptyList(), menuAppearance(context), {})

    private val accent = palette.color(R.color.player_accent)
    private val ink = palette.color(R.color.player_option_text)
    private val bar = LinearLayout(context)
    private val indicator = View(context)
    private var lineTarget = -1f
    private var selectedIndex = -1

    init {
        val line = context.px(2)
        addView(bar, LayoutParams(-1, context.px(Ui.touch)))
        addView(View(context).apply { setBackgroundColor(ink.withOpacityByte(26)) },
            LayoutParams(-1, context.px(1).coerceAtLeast(1), Gravity.BOTTOM).apply { bottomMargin = line })
        indicator.setBackgroundColor(accent)
        addView(indicator, LayoutParams(0, line, Gravity.BOTTOM or Gravity.START).apply { bottomMargin = line })
        labels.forEachIndexed { index, label ->
            val tab = TextView(context).apply {
                text = label
                textSize = Ui.secondary
                gravity = Gravity.CENTER
                maxLines = 1
                typeface = medium
                pressFeedback(8, verticalInset = context.px(4))
                setOnClickListener { pick(index) }
            }
            bar.addView(tab, LinearLayout.LayoutParams(0, -1, 1f))
        }
    }

    fun select(index: Int) {
        val animate = selectedIndex >= 0 && isLaidOut && context.motionStyle() != "Off"
        selectedIndex = index
        for (i in 0 until bar.childCount) {
            val tab = bar.getChildAt(i) as TextView
            tab.isSelected = i == index
            tab.setTextColor(if (i == index) accent else ink.withOpacityByte(166))
        }
        if (isLaidOut) moveLine(animate)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        if (selectedIndex >= 0) moveLine(false)
    }

    private fun moveLine(animate: Boolean) {
        val tab = bar.getChildAt(selectedIndex)
        val target = tab.left.toFloat()
        indicator.layout(0, indicator.top, tab.width, indicator.bottom)
        if (lineTarget == target) return
        lineTarget = target
        indicator.animate().cancel()
        if (animate) indicator.animate().translationX(target).setDuration(200).setInterpolator(Ui.ease).start()
        else indicator.translationX = target
    }
}

/** Shared wrapping layout for quick actions. Measure and layout use the same line breaks. */
internal class PanelChips(context: Context, private val ink: Int) : ViewGroup(context) {
    constructor(context: Context) : this(context, menuAppearance(context).color(R.color.player_option_text))

    private val gap = context.px(8)

    fun action(label: String, click: () -> Unit) {
        addView(TextView(context).apply {
            text = label
            textSize = 12.5f
            typeface = medium
            setTextColor(ink)
            gravity = Gravity.CENTER
            minimumHeight = context.panelTarget(0)
            setPaddingRelative(context.px(14), gap, context.px(14), gap)
            background = GradientDrawable().apply {
                setColor(Color.TRANSPARENT)
                cornerRadius = context.px(18).toFloat()
                setStroke(context.px(1).coerceAtLeast(1), ink.withOpacityByte(42))
            }
            pressFeedback(18)
            setOnClickListener { click() }
        })
    }

    override fun onMeasure(ws: Int, hs: Int) {
        val width = MeasureSpec.getSize(ws)
        for (i in 0 until childCount) getChildAt(i).measure(
            MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST), MeasureSpec.UNSPECIFIED)
        setMeasuredDimension(width, resolveSize(flow(width, false), hs))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        flow(r - l, true)
    }

    private fun flow(width: Int, place: Boolean): Int {
        var x = 0
        var y = 0
        var height = 0
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val w = child.measuredWidth
            if (x > 0 && x + w > width) {
                x = 0
                y += height + gap
                height = 0
            }
            if (place) {
                val left = if (layoutDirection == LAYOUT_DIRECTION_RTL) width - x - w else x
                child.layout(left, y, left + w, y + child.measuredHeight)
            }
            x += w + gap
            height = maxOf(height, child.measuredHeight)
        }
        return y + height
    }
}

internal class PanelInfo(private val rows: LinearLayout, surface: Int, private val ink: Int, private val accent: Int) {
    private val context = rows.context
    private fun dp(n: Int) = context.px(n)
    private val rim = ink.withOpacityByte(30)
    private val cardFill = blendColor(surface, ink, 0.045f)
    private val fields = mutableMapOf<String, TextView>()

    fun update(values: List<Pair<String, String>>) {
        for ((key, value) in values) fields[key]?.let { if (it.text != value) it.text = value }
    }

    fun section(section: String, items: List<Pair<String, String>>) {
        rows.addView(TextView(context).apply {
            text = section
            textSize = 12f
            typeface = medium
            setTextColor(accent)
            setPaddingRelative(dp(4), if (fields.isEmpty()) dp(4) else dp(12), dp(4), dp(6))
        })
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(cardFill)
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1).coerceAtLeast(1), rim)
            }
            setPaddingRelative(dp(14), dp(4), dp(14), dp(4))
        }
        rows.addView(card, LinearLayout.LayoutParams(-1, -2))
        items.forEachIndexed { idx, (key, value) ->
            if (idx > 0) {
                card.addView(View(context).apply {
                    setBackgroundColor(ink.withOpacityByte(18))
                }, LinearLayout.LayoutParams(-1, dp(1).coerceAtLeast(1)))
            }
            val row = LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(34)
                setPadding(0, dp(6), 0, dp(6))
            }
            card.addView(row)
            row.addView(TextView(context).apply {
                text = key
                textSize = 13f
                setTextColor(ink)
                alpha = .66f
                setPaddingRelative(0, 0, dp(8), 0)
            }, LinearLayout.LayoutParams(0, -2, .30f))
            fields[key] = TextView(context).apply {
                text = value
                textSize = 13f
                setTextColor(ink)
                fontFeatureSettings = "tnum"
                gravity = Gravity.END
                row.addView(this, LinearLayout.LayoutParams(0, -2, .70f))
            }
        }
    }
}
