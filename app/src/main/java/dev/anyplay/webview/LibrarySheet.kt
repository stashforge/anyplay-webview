package dev.anyplay.webview

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.Window
import android.widget.*

internal fun View.selectionPulse() {
    if (context.getSharedPreferences("library",0).getBoolean("haptics",false))
        performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
}

internal fun libraryDialog(host: Activity, title: String, subtitle: String = "", titleEnd: View? = null) =
    LibrarySheet(host,title,subtitle,centered = true,titleEnd=titleEnd)

internal enum class ActionTone { NORMAL, PRIMARY, DESTRUCTIVE }

internal class LibrarySheet(private val host: Activity, title: String, subtitle: String = "",
                            private val centered: Boolean = false, titleEnd: View? = null) {
    private val palette = menuAppearance(host)
    private val accent = palette.color(R.color.accent)
    private val ink = palette.color(R.color.text_primary)
    private val muted = palette.settingsMuted()
    private fun dp(v: Int) = host.px(v)
    private val dock = if (centered) null else AnyplayBottomSheet(host,title,subtitle)
    private val dialog: Dialog = dock ?: Dialog(host).apply { requestWindowFeature(Window.FEATURE_NO_TITLE) }
    private var subtitleView: TextView? = null
    val isShowing get() = dialog.isShowing
    fun dismiss() { if (dialog.isShowing) dialog.dismiss() }
    fun updateSubtitle(text: String) { subtitleView?.text = text }
    private val headerSlot = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
    private val pinnedSlot = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
    private val body = dock?.body ?: LinearLayout(host).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0,0,0,0)
    }
    private val scrollView by lazy {
        ScrollView(host).apply {
            isVerticalScrollBarEnabled = false
            isVerticalFadingEdgeEnabled = true
            setFadingEdgeLength(dp(20))
            addView(body)
        }
    }
    private val panel by lazy {
        object : LinearLayout(host) {
            override fun onMeasure(widthMeasureSpec: Int,heightMeasureSpec: Int) {
                // Respect the actual space left by IME, cutouts and multi-window.
                val windowHeight = host.window.decorView.height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
                val limit = (windowHeight * .9f).toInt()
                val cap = if (View.MeasureSpec.getMode(heightMeasureSpec) == View.MeasureSpec.UNSPECIFIED) limit
                    else minOf(limit,View.MeasureSpec.getSize(heightMeasureSpec))
                super.onMeasure(widthMeasureSpec,View.MeasureSpec.makeMeasureSpec(cap,View.MeasureSpec.AT_MOST))
            }
        }.apply {
            orientation = LinearLayout.VERTICAL
            background = palette.floatingPanel(host)
            clipToOutline = true
        }
    }
    fun closeSheet(after: () -> Unit = {}) {
        if (dock != null) dock.closeSheet(after) else {
            dialog.dismiss()
            if (!host.isFinishing && !host.isDestroyed) after()
        }
    }
    private fun label(s: String, size: Int, color: Int) = TextView(host).apply {
        text = s
        textSize = size.toFloat()
        setTextColor(color)
        setPadding(dp(Ui.gap),dp(4),dp(Ui.gap),dp(4))
    }
    init {
        if (centered) setupDialog(title,subtitle,titleEnd)
    }
    private fun setupDialog(title: String, subtitle: String, titleEnd: View?) {
        val heading = LinearLayout(host).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(
                dp(DialogMetrics.padH),
                dp(DialogMetrics.padTop),
                dp(DialogMetrics.padH),
                dp(if (subtitle.isNotBlank()) 6 else DialogMetrics.titleGap),
            )
        }
        heading.addView(TextView(host).apply {
            text = title
            textSize = DialogMetrics.titleSize
            setTextColor(ink)
            useSettingsFont(500)
            isAccessibilityHeading = true
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        },LinearLayout.LayoutParams(0,-2,1f))
        if (titleEnd!=null) heading.addView(titleEnd, LinearLayout.LayoutParams(-2,-2).apply { marginStart=dp(Ui.gap) })
        if (title.isNotEmpty()) headerSlot.addView(heading)
        if (subtitle.isNotBlank()) {
            subtitleView = TextView(host).apply {
                text = subtitle
                textSize = DialogMetrics.secondarySize
                useSettingsFont(400)
                setTextColor(muted)
                setLineSpacing(dp(2).toFloat(),1f)
                setPadding(dp(DialogMetrics.padH),0,dp(DialogMetrics.padH),dp(DialogMetrics.titleGap))
            }
            headerSlot.addView(subtitleView)
        }
        if (headerSlot.childCount > 0) panel.addView(headerSlot,LinearLayout.LayoutParams(-1,-2))
        panel.addView(pinnedSlot,LinearLayout.LayoutParams(-1,-2))
        panel.addView(scrollView,LinearLayout.LayoutParams(-1,0,1f))
        dialog.setContentView(panel)
        dialog.setCanceledOnTouchOutside(true)
        dialog.window?.apply {
            setGravity(Gravity.CENTER)
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            val width = host.window.decorView.width.takeIf { it > 0 } ?: host.resources.displayMetrics.widthPixels
            centerDialog(host,width)
        }
    }
    /** Keep a view (e.g. search or comma-separated input) fixed above the scrolling body. */
    fun pinned(view: View) {
        if (centered) pinnedSlot.addView(view,LinearLayout.LayoutParams(-1,-2))
        else body.addView(view,LinearLayout.LayoutParams(-1,-2))
    }
    /** Replace the default ScrollView with a recycled scrolling view (e.g. ListView). */
    fun replaceScrollContent(view: View) {
        if (!centered) { body.addView(view,LinearLayout.LayoutParams(-1,-2)); return }
        val index = panel.indexOfChild(scrollView)
        if (index >= 0) {
            panel.removeViewAt(index)
            panel.addView(view,index,LinearLayout.LayoutParams(-1,0,1f))
        }
    }
    /** Reusable single-select (radio) or multi-select (checkbox) row aligned to DialogMetrics. */
    fun choiceRow(
        title: String,
        selected: Boolean,
        multiSelect: Boolean = false,
        trailing: String = "",
        badge: String = "",
        close: Boolean = !multiSelect,
        action: () -> Unit,
    ): LinearLayout {
        val control: CompoundButton = if (multiSelect) CheckBox(host) else RadioButton(host)
        control.apply {
            isChecked = selected
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            buttonTintList = android.content.res.ColorStateList.valueOf(if (selected) accent else muted)
            background = null
        }
        val row = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(DialogMetrics.rowMinHeight)
            setPaddingRelative(dp(DialogMetrics.padH - 4),dp(4),dp(DialogMetrics.padH),dp(4))
            isClickable = true
            isFocusable = true
            background = if (selected && !multiSelect) GradientDrawable().apply {
                setColor(palette.color(R.color.option_selected))
            } else null
            pressFeedback(0)
            addView(control,LinearLayout.LayoutParams(-2,-2))
            addView(TextView(host).apply {
                text = title
                textSize = DialogMetrics.optionSize
                useSettingsFont(if (selected) 500 else 400)
                setTextColor(if (selected && !multiSelect) accent else ink)
                setPaddingRelative(dp(DialogMetrics.controlGap),dp(8),dp(8),dp(8))
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
            },LinearLayout.LayoutParams(0,-2,1f))
            if (trailing.isNotBlank()) addView(TextView(host).apply {
                text = trailing
                textSize = DialogMetrics.secondarySize
                useSettingsFont(400)
                setTextColor(muted)
                setPaddingRelative(dp(8),0,if (badge.isNotBlank()) dp(8) else 0,0)
            },LinearLayout.LayoutParams(-2,-2))
            if (badge.isNotBlank()) addView(TextView(host).apply {
                text = badge
                textSize = 12f
                useSettingsFont(600)
                gravity = Gravity.CENTER
                minWidth = dp(22)
                setPadding(dp(6),dp(2),dp(6),dp(2))
                setTextColor(palette.color(R.color.on_accent))
                background = host.sheetShape(accent,100)
            },LinearLayout.LayoutParams(-2,-2))
            contentDescription = buildString {
                append(title)
                if (trailing.isNotBlank()) append(", ").append(trailing)
                if (badge.isNotBlank()) append(", priority ").append(badge)
            }
            setOnClickListener {
                selectionPulse()
                if (close) closeSheet(action) else action()
            }
        }
        body.addView(row,LinearLayout.LayoutParams(-1,-2))
        return row
    }
    fun cancelAction() {
        val cancel = TextView(host).apply {
            text = host.getString(android.R.string.cancel)
            textSize = 14f
            setTextColor(accent)
            useSettingsFont(500)
            gravity = Gravity.CENTER
            minHeight = dp(40)
            setPadding(dp(12),dp(8),dp(12),dp(8))
            background = null
            pressFeedback(20)
            setOnClickListener { closeSheet() }
        }
        panel.addView(cancel,LinearLayout.LayoutParams(-2,-2).apply {
            gravity = Gravity.END
            topMargin = dp(8)
            marginEnd = dp(DialogMetrics.padH - 12)
            bottomMargin = dp(12)
        })
    }
    fun onDismiss(action: () -> Unit) {
        dialog.setOnDismissListener { if (!host.isDestroyed && !host.isFinishing) action() }
    }

    fun content(view: View) { body.addView(view,LinearLayout.LayoutParams(-1,-2)) }

    fun divider() {
        body.addView(View(host).apply {
            setBackgroundColor(muted)
            alpha = .18f
        },LinearLayout.LayoutParams(-1,dp(1)).apply {
            val h = if (centered) dp(DialogMetrics.padH) else dp(Ui.gap)
            setMargins(h,dp(8),h,dp(8))
        })
    }

    fun group(s: String) {
        body.addView(label(if (centered) s else s.uppercase(),if (centered) 14 else 12,accent).apply {
            isAccessibilityHeading = true
            if (centered) typeface = compactTitleFace else letterSpacing = .09f
            setPadding(dp(Ui.gap),dp(if (centered) 12 else Ui.section),0,dp(4))
        })
    }
    fun row(s: String, icon: Int, selected: Boolean = false, close: Boolean = true,
            tone: ActionTone = ActionTone.NORMAL, action: () -> Unit) {
        val foreground = when (tone) {
            ActionTone.DESTRUCTIVE -> palette.destructiveInk()
            ActionTone.PRIMARY -> accent
            ActionTone.NORMAL -> if (selected) accent else ink
        }
        body.addView(LinearLayout(host).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(if (centered) DialogMetrics.rowMinHeight else Ui.touch)
            val pad = if (centered) dp(DialogMetrics.padH) else 0
            setPadding(pad,dp(4),pad,dp(4))
            pressFeedback(16)
            addView(ImageView(host).apply {
                setImageResource(icon)
                setColorFilter(if (tone==ActionTone.NORMAL && !selected) muted else foreground)
            },LinearLayout.LayoutParams(dp(Ui.glyph),dp(Ui.glyph)))
            addView(label(s,if (centered) DialogMetrics.optionSize.toInt() else 15,foreground).apply {
                if (tone==ActionTone.PRIMARY) useSettingsFont(500)
                setPaddingRelative(dp(DialogMetrics.controlGap),dp(4),0,dp(4))
            },LinearLayout.LayoutParams(0,-2,1f))
            if (selected) {
                background = GradientDrawable().apply { setColor(palette.color(R.color.option_selected)); cornerRadius = dp(16).toFloat() }
                addView(ImageView(host).apply {
                    setImageResource(R.drawable.ic_check)
                    setColorFilter(accent)
                },LinearLayout.LayoutParams(dp(20),dp(20)))
            }
            setOnClickListener { selectionPulse(); if (close) closeSheet(action) else action() }
        })
    }
    fun check(s: String,initial: Boolean,change: (Boolean) -> Unit) {
        body.addView(AnyplaySwitch(host,palette).apply {
            text = s
            textSize = if (centered) 14f else 15f
            isChecked = initial
            minimumHeight = dp(Ui.touch)
            setPadding(if (centered) dp(12) else 0,dp(8),dp(12),dp(8))
            background = null
            pressFeedback(16)
            setOnCheckedChangeListener { _,on -> change(on) }
        },LinearLayout.LayoutParams(-1,-2))
    }

    fun confirm(title: String,danger: Boolean = false,action: () -> Boolean): TextView =
        actions(title, danger, { closeSheet() }) { if (action()) closeSheet() }

    /** Standard dialog footer with custom Cancel/primary handlers (e.g. outside-tap keeps state alive). */
    fun actions(title: String, danger: Boolean = false, onCancel: () -> Unit, onPrimary: () -> Unit): TextView {
        val buttons = ConfirmationActions(host,palette,title,danger,onCancel,onPrimary, textOnly = centered)
        if (dock != null) dock.footer(buttons.row) else panel.addView(buttons.row,LinearLayout.LayoutParams(-1,-2).apply {
            setMargins(dp(DialogMetrics.padH - 12),dp(4),dp(DialogMetrics.padH - 14),dp(10))
        })
        return buttons.primary
    }

    fun prompt(initial: String, action: String, numeric: Boolean = false, suffix: String = "", helper: String = "",
               validate: (String) -> String?, label: String = "", decimal: Boolean = false, submit: (String) -> Unit) {
        check(centered)
        val input = PromptField(host,palette,initial,numeric,suffix,helper,label = label,decimal = decimal)
        body.addView(input.row,LinearLayout.LayoutParams(-1,-2).apply {
            setMargins(dp(DialogMetrics.padH),dp(4),dp(DialogMetrics.padH),dp(8))
        })
        val button = confirm(action) {
            val value = input.value
            if (validate(value) != null) false else {
                submit(value)
                true
            }
        }
        input.bind(dialog,button,validate=validate)
        show()
    }

    fun show() {
        dialog.show()
    }
}
