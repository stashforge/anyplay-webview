package dev.anyplay.webview

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.text.InputType
import android.view.View
import android.view.Gravity
import android.widget.LinearLayout.LayoutParams
import android.view.KeyEvent
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

/** Centralized spacing, typography, and corner metrics for centered popovers. */
internal object DialogMetrics {
    const val padH = 24
    const val padTop = 24
    const val titleSize = 22f
    const val titleGap = 16
    const val rowMinHeight = 52
    const val optionSize = 16f
    const val secondarySize = 14f
    const val controlGap = 12
    const val sectionGap = 20
    const val footerHeight = 56
    const val cornerRadius = 24
}

internal fun Appearance.destructiveInk() = if(light) 0xffb83243.toInt() else 0xffff9692.toInt()

/** Shared footer for centered dialogs and docked sheets. */
internal class ConfirmationActions(ctx: Context, palette: Appearance, title: String,
                                   danger: Boolean, cancel: () -> Unit, accept: () -> Unit,
                                   textOnly: Boolean = false) {
    val row = LinearLayout(ctx)
    val primary: TextView
    init {
        row.isBaselineAligned = false
        if (textOnly) {
            row.gravity = Gravity.END or Gravity.CENTER_VERTICAL
            row.minimumHeight = ctx.px(DialogMetrics.footerHeight)
            fun textButton(name: String, ink: Int, click: () -> Unit) = TextView(ctx).apply {
                text = name
                textSize = DialogMetrics.secondarySize
                useSettingsFont(500)
                gravity = Gravity.CENTER
                minHeight = ctx.px(Ui.touch)
                setPadding(ctx.px(14),ctx.px(8),ctx.px(14),ctx.px(8))
                setTextColor(ink)
                background = null
                pressFeedback(22)
                setOnClickListener { click() }
            }
            val accent = palette.color(R.color.accent)
            val muted = palette.settingsMuted()
            val primaryColor = if (danger) palette.destructiveInk() else accent
            row.addView(textButton("Cancel",muted,cancel),LayoutParams(-2,-2))
            primary = textButton(title,primaryColor,accept)
            row.addView(primary,LayoutParams(-2,-2).apply { marginStart = ctx.px(4) })
        } else {
            fun button(name: String, fill: Int, ink: Int, click: () -> Unit) = TextView(ctx).apply {
                text = name
                textSize = Ui.secondary
                typeface = compactTitleFace
                gravity = Gravity.CENTER
                minimumHeight = ctx.px(Ui.touch)
                setPadding(ctx.px(8),ctx.px(6),ctx.px(8),ctx.px(6))
                setTextColor(ink)
                background = ctx.sheetShape(fill,100)
                pressFeedback(100)
                setOnClickListener { click() }
            }
            val ink = palette.color(R.color.text_primary)
            val neutral = palette.settingsControl()
            row.addView(button("Cancel",neutral,ink,cancel),LayoutParams(0,-1,1f))
            primary = button(title,if (danger) 0xffb83243.toInt() else palette.color(R.color.accent),
                if (danger) Color.WHITE else palette.color(R.color.on_accent),accept)
            row.addView(primary,LayoutParams(0,-1,1f).apply { marginStart = ctx.px(10) })
        }
    }
}

/** Filled Material 3 text-field container with top rounded corners and a bottom accent underline. */
internal fun Appearance.filledInputBackground(ctx: Context, focused: Boolean = true): android.graphics.drawable.Drawable {
    val fill = if (light) activeTheme.lightSearch else blendColor(activeTheme.darkCard, activeTheme.darkControl, 0.55f)
    val lineColor = if (focused) color(R.color.accent) else settingsMuted()
    val r = ctx.px(6).toFloat()
    val top = android.graphics.drawable.GradientDrawable().apply {
        shape = android.graphics.drawable.GradientDrawable.RECTANGLE
        cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        setColor(fill)
    }
    val line = android.graphics.drawable.GradientDrawable().apply {
        shape = android.graphics.drawable.GradientDrawable.RECTANGLE
        setColor(lineColor)
    }
    return android.graphics.drawable.LayerDrawable(arrayOf(top, line)).apply {
        setLayerGravity(1, Gravity.BOTTOM)
        setLayerHeight(1, ctx.px(if (focused) 2 else 1))
    }
}

internal fun blendColor(a: Int, b: Int, ratio: Float): Int {
    val inv = 1f - ratio
    val r = (Color.red(a) * inv + Color.red(b) * ratio).toInt().coerceIn(0, 255)
    val g = (Color.green(a) * inv + Color.green(b) * ratio).toInt().coerceIn(0, 255)
    val bl = (Color.blue(a) * inv + Color.blue(b) * ratio).toInt().coerceIn(0, 255)
    return Color.rgb(r, g, bl)
}

/** One editable value, with a persistent label and optional non-editable suffix. */
internal class PromptField(ctx: Context, palette: Appearance, initial: String, numeric: Boolean,
                           suffix: String, helper: String, label: String = "", decimal: Boolean = false) {
    val row = LinearLayout(ctx)
    private val field = EditText(ctx).apply {
        inputType = if (decimal) InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
            else if (numeric) InputType.TYPE_CLASS_NUMBER
            else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        setSingleLine()
        imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        setTextColor(palette.color(R.color.text_primary))
        setHintTextColor(palette.settingsMuted())
        textSize = DialogMetrics.optionSize
        background = null
        minimumHeight = ctx.px(48)
        setPadding(0,ctx.px(12),0,ctx.px(12))
        accentSelection(palette)
        setText(initial)
    }
    private val error = TextView(ctx).apply {
        textSize = Ui.caption
        setTextColor(if (palette.light) 0xffa62121.toInt() else 0xffffb4ab.toInt())
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        setPadding(0,ctx.px(4),0,0)
        visibility = View.GONE
    }
    val value get() = this.field.text.toString()

    init {
        row.orientation = LinearLayout.VERTICAL
        if (label.isNotBlank()) row.addView(TextView(ctx).apply {
            text = label
            textSize = 12f
            useSettingsFont(500)
            setTextColor(palette.color(R.color.accent))
            setPadding(0,0,0,ctx.px(6))
        },LayoutParams(-1,-2))
        row.addView(LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = palette.filledInputBackground(ctx, focused = true)
            setPadding(ctx.px(14),0,ctx.px(14),0)
            addView(field,LayoutParams(0,-2,1f))
            if (suffix.isNotEmpty()) addView(TextView(ctx).apply {
                text = suffix
                textSize = DialogMetrics.secondarySize
                useSettingsFont(500)
                setTextColor(palette.settingsMuted())
                maxEms = 6
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPaddingRelative(ctx.px(8),0,0,0)
            })
        },LayoutParams(-1,-2))
        if (helper.isNotBlank()) row.addView(TextView(ctx).apply {
            text = helper
            textSize = 13f
            setLineSpacing(ctx.px(2).toFloat(), 1f)
            setTextColor(palette.settingsMuted())
            setPadding(0,ctx.px(6),0,0)
        },LayoutParams(-1,-2))
        row.addView(error,LayoutParams(-1,-2))
    }

    fun bind(dialog: Dialog?, button: TextView, secondary: View?=null, validate: (String) -> String?) {
        fun refresh(edited: Boolean) {
            val message = validate(value)
            button.isEnabled = message == null
            button.alpha = if (button.isEnabled) 1f else .45f
            secondary?.isEnabled=button.isEnabled
            secondary?.alpha=button.alpha
            error.text = message
            error.visibility = if (edited && message != null) View.VISIBLE else View.GONE
        }
        refresh(false)
        field.addTextChangedListener(afterEdit { refresh(true) })
        if (dialog == null) return
        field.setOnEditorActionListener { _, action, event ->
            if (action != EditorInfo.IME_ACTION_DONE && event?.keyCode != KeyEvent.KEYCODE_ENTER) false
            else {
                if (event == null || event.action == KeyEvent.ACTION_UP) {
                    refresh(true)
                    if (button.isEnabled && dialog.isShowing) button.performClick()
                }
                true
            }
        }
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        field.requestFocus()
        dialog.setOnShowListener {
            field.requestFocus()
            field.selectAll()
            field.post {
                if (dialog.isShowing && field.hasFocus()) {
                    field.context.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                        ?.showSoftInput(field,0)
                }
            }
        }
    }
}

/** Shared treatment for floating dialogs only. Directly tinted from the active theme palette. */
internal fun Appearance.panelColor() = surface(Role.PANEL)

internal fun Appearance.floatingPanel(ctx: Context): android.graphics.drawable.Drawable {
    val bg = panelColor()
    val stroke = if (light) 0x14000000 else (color(R.color.accent) and 0x00FFFFFF) or 0x18000000
    return ctx.sheetShape(bg, DialogMetrics.cornerRadius, stroke)
}

internal fun android.view.Window.centerDialog(ctx: Context, availableWidth: Int) {
    setGravity(Gravity.CENTER)
    setDimAmount(.60f)
    setLayout(minOf(ctx.px(420),availableWidth-ctx.px(48)).coerceAtLeast(1),-2)
    setWindowAnimations(when (ctx.motionStyle()) {
        OFF -> 0
        ZOOM -> R.style.AnyplayZoom
        PARALLAX -> R.style.AnyplayParallaxDialog
        SLIDE -> R.style.AnyplaySlideDialog
        else -> R.style.AnyplayFade
    })
}

internal fun EditText.accentSelection(palette: Appearance) {
    val tint = palette.color(R.color.accent)
    highlightColor = (tint and 0xffffff) or 0x55000000
    if (android.os.Build.VERSION.SDK_INT >= 29) {
        // Use a crisp thin caret and fixed-size vector handles tinted to the active accent
        // so OEM/MIUI handle assets never render oversized or stretched inside dialogs.
        textCursorDrawable = android.graphics.drawable.ShapeDrawable(android.graphics.drawable.shapes.RectShape()).apply {
            paint.color = tint
            intrinsicWidth = context.px(2)
            intrinsicHeight = context.px(20)
        }
        fun tintedHandle(resId: Int) = context.getDrawable(resId)?.mutate()?.apply {
            setTint(tint)
            setBounds(0, 0, intrinsicWidth, intrinsicHeight)
        }
        tintedHandle(R.drawable.ic_text_handle_middle)?.let(::setTextSelectHandle)
        tintedHandle(R.drawable.ic_text_handle_left)?.let(::setTextSelectHandleLeft)
        tintedHandle(R.drawable.ic_text_handle_right)?.let(::setTextSelectHandleRight)
    }
}
