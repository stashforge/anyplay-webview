package dev.anyplay.webview

import android.graphics.drawable.GradientDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.view.View
import android.widget.ImageView
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

/** Shared layout for subpages. Keep the switch itself as the full accessibility target. */
internal class SettingsGroup(parent: LinearLayout, val colors: Appearance, heading: String, topSpace: Int? = null) :
    LinearLayout(parent.context) {
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private val ink = colors.color(R.color.text_primary)
    private val muted = colors.settingsMuted()

    init {
        orientation = VERTICAL
        dividerDrawable = GradientDrawable().apply {
            setColor(android.graphics.Color.TRANSPARENT)
            setSize(1,dp(SettingsUi.rowGap))
        }
        showDividers = SHOW_DIVIDER_MIDDLE
        dividerPadding = 0
        if (heading.isNotEmpty()) parent.addView(TextView(context).apply {
            text = heading
            isAccessibilityHeading = true
            useSettingsFont(500)
            textSize = SettingsUi.sectionLabel
            setTextColor(colors.color(R.color.accent))
            val top = topSpace ?: if (parent.childCount == 0) 20 else Ui.section
            setPadding(dp(12),dp(top),dp(12),dp(12))
        })
        parent.addView(this, LayoutParams(-1,-2).apply { if (parent !is SettingsGroup && heading.isEmpty() && parent.childCount > 0) topMargin = dp(Ui.gap) })
    }

    override fun onViewAdded(child: View) {
        super.onViewAdded(child)
        if (child is SettingsGroup) return
        // Every direct child is a row. Nested groups manage their own rows and
        // must remain free to collapse to zero height during expansion.
        child.minimumHeight = maxOf(child.minimumHeight,dp(SettingsUi.rowMinHeight))
        if (child is TextView) {
            child.gravity = (child.gravity and Gravity.VERTICAL_GRAVITY_MASK.inv()) or Gravity.CENTER_VERTICAL
        }
        val start = child.paddingStart
        val end = child.paddingEnd
        val top = child.paddingTop
        val bottom = child.paddingBottom
        child.background = RowShape()
        child.setPaddingRelative(start,top,end,bottom)
        child.clipToOutline = true
    }

    // Re-evaluate end caps when a dependent block opens or closes.
    override fun onLayout(changed: Boolean,l: Int,t: Int,r: Int,b: Int) {
        super.onLayout(changed,l,t,r,b)
        val first = (0 until childCount).firstOrNull { getChildAt(it).visibility!=GONE } ?: return
        val last = (childCount-1 downTo first).first { getChildAt(it).visibility!=GONE }
        for (i in first..last) {
            val child = getChildAt(i)
            if (child is SettingsGroup || child.visibility==GONE) continue
            val top = dp(if (i==first && parent !is SettingsGroup) SettingsUi.outerRadius else SettingsUi.joinRadius).toFloat()
            val bottom = dp(if (i==last && endsGroup()) SettingsUi.outerRadius else SettingsUi.joinRadius).toFloat()
            val fill = if (child.isSelected) colors.color(R.color.option_selected) else colors.settingsCard()
            (child.background as? RowShape)?.update(top,bottom,fill,child.foreground as? PressStates)
        }
    }

    private fun endsGroup(): Boolean {
        val group = parent as? SettingsGroup ?: return true
        return (group.indexOfChild(this)+1 until group.childCount).none {
            group.getChildAt(it).visibility!=GONE
        } && group.endsGroup()
    }

    private class RowShape : GradientDrawable() {
        private val radii = FloatArray(8)
        private var fill = 0
        fun update(top: Float, bottom: Float, color: Int, feedback: PressStates?) {
            if (radii[0]!=top || radii[4]!=bottom) {
                radii.fill(top,0,4)
                radii.fill(bottom,4,8)
                cornerRadii = radii
                feedback?.matchCorners(radii)
            }
            if (fill!=color) {
                fill = color
                setColor(color)
            }
        }
    }

    private class TitleGapSpan(private val extraPx: Int) : android.text.style.LineHeightSpan {
        override fun chooseHeight(
            text: CharSequence?, start: Int, end: Int, spanstartv: Int, lineHeight: Int,
            fm: android.graphics.Paint.FontMetricsInt,
        ) {
            fm.descent += extraPx
            fm.bottom += extraPx
        }
    }

    fun label(title: String, summary: String = "") = SpannableStringBuilder(title).apply {
        val flags = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        if (summary.isNotEmpty()) {
            val titleEnd = length
            append('\n')
            val start = length
            append(summary)
            // Unified breathing room between title and subtitle without adding extra gap to wrapped lines.
            setSpan(TitleGapSpan(dp(4)), 0, titleEnd + 1, flags)
            setSpan(ForegroundColorSpan(muted), start, length, flags)
            setSpan(RelativeSizeSpan(SettingsUi.support / SettingsUi.body), start, length, flags)
        }
    }

    fun option(title: String, summary: String, checked: Boolean, icon: Int = 0, change: (Boolean) -> Unit): AnyplaySwitch {
        val toggle = AnyplaySwitch(context,colors,rowFeedback=false).apply {
            text = label(title, summary)
            textSize = SettingsUi.body
            useSettingsFont(400)
            leading(icon,muted)
            setTextColor(ink)
            setLineSpacing(dp(2).toFloat(),1f)
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            setPadding(dp(16),dp(10),dp(16),dp(10))
            background = null
            pressFeedback(0,showPress=false)
            isChecked = checked
            setOnCheckedChangeListener { _, value -> change(value) }
        }
        addView(toggle, LayoutParams(-1,-2))
        return toggle
    }

    /** Compact rows stack the value in the label and omit the trailing text view. */
    fun updateEntry(row:LinearLayout,name:String,detail:String,value:String) {
        val fields=(0 until row.childCount).mapNotNull { row.getChildAt(it) as? TextView }
        val trailing=fields.getOrNull(1)
        fields.first().text=label(name,if(trailing==null) listOf(detail,value).filter { it.isNotBlank() }.joinToString("\n") else detail)
        trailing?.text=value
    }

    fun entry(name: String, value: String = "", icon: Int = 0, detail: String = "",
              arrow: Boolean = true, badge: Int = 0, click: () -> Unit): LinearLayout {
        val row = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            val category = badge!=0
            setPaddingRelative(dp(Ui.gutter),0,dp(16),0)
            if (category) addView(ImageView(context).apply {
                val tint = context.getColor(badge)
                val badgeAlpha = if (colors.light) 0x26000000 else 0x2E000000
                val isSquircle = colors.badgeShape == "Squircle"
                background = GradientDrawable().apply {
                    shape = if (isSquircle) GradientDrawable.RECTANGLE else GradientDrawable.OVAL
                    if (isSquircle) cornerRadius = dp(13).toFloat()
                    setColor((tint and 0xffffff) or badgeAlpha)
                }
                setImageResource(icon)
                setColorFilter(if (colors.light) android.graphics.Color.rgb(
                    android.graphics.Color.red(tint)/2,android.graphics.Color.green(tint)/2,android.graphics.Color.blue(tint)/2) else tint)
                setPadding(dp(9),dp(9),dp(9),dp(9))
            },LayoutParams(dp(40),dp(40)).apply { marginEnd = dp(16) })
            pressFeedback(0)
            val stacked = value.isNotBlank() && (resources.configuration.fontScale > 1.3f ||
                resources.configuration.screenWidthDp < 360 || value.length > 16)
            addView(TextView(context).apply {
                textSize = SettingsUi.body
                useSettingsFont(400)
                setTextColor(ink)
                text = label(name,if (stacked) listOf(detail,value).filter { it.isNotBlank() }.joinToString("\n") else detail)
                if (!category) leading(icon,muted)
                setLineSpacing(dp(2).toFloat(),1f)
                setPadding(0,dp(14),0,dp(14))
            },LayoutParams(0,-2,1f))
            if (!stacked && value.isNotBlank()) addView(TextView(context).apply {
                text = value
                textSize = Ui.secondary
                useSettingsFont(400)
                setTextColor(muted)
                maxWidth = dp(164)
                setSingleLine()
                ellipsize = android.text.TextUtils.TruncateAt.END
            },LayoutParams(-2,-2).apply { marginStart = dp(8) })
            if (arrow) addView(ImageView(context).apply {
                setImageResource(R.drawable.ms_chevron_right)
                setColorFilter(muted)
            },LayoutParams(dp(16),dp(16)).apply { marginStart = dp(8) })
            setOnClickListener { click() }
        }
        addView(row)
        return row
    }
}
