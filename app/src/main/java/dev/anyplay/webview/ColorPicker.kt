package dev.anyplay.webview

import android.app.Dialog
import android.content.Context
import android.graphics.*
import android.text.InputFilter
import android.text.InputType
import android.view.*
import android.view.inputmethod.EditorInfo
import android.widget.*
import android.widget.LinearLayout.LayoutParams

/** Shared opaque colour picker. Text edits and gestures update one canonical sRGB value. */
internal class ColorPicker(
    private val ctx: Context,
    private val palette: Appearance,
    initial: Int = palette.custom,
    private val heading: String = ctx.getString(R.string.custom_color),
    private val presets: Map<String, Int> = emptyMap(),
) {
    private val original = initial or Color.BLACK
    private var current = original
    private val hsv = FloatArray(3).also { Color.colorToHSV(original,it) }
    private val ink = palette.color(R.color.text_primary)
    private val muted = palette.settingsMuted()
    private val accent = palette.color(R.color.accent)
    private fun dp(n:Int) = ctx.px(n)
    private fun dpf(n:Float) = n * ctx.resources.displayMetrics.density
    private val history = ColorHistory(ctx)

    private fun underlineDrawable(color: Int, heightPx: Int) = object : android.graphics.drawable.Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        override fun draw(canvas: Canvas) {
            val b = bounds
            canvas.drawRect(b.left.toFloat(), (b.bottom - heightPx).toFloat(), b.right.toFloat(), b.bottom.toFloat(), p)
        }
        override fun setAlpha(alpha: Int) { p.alpha = alpha }
        override fun setColorFilter(cf: ColorFilter?) { p.colorFilter = cf }
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    fun show(validate: (Int) -> String? = { null }, applyColor: (Int) -> Unit) {
        val dialog = Dialog(ctx)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val config = ctx.resources.configuration
        val wide = config.screenWidthDp >= 640 && config.screenWidthDp > config.screenHeightDp
        var activeFormat = ColorFormat.HEX
        val body = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            setPadding(dp(20), dp(16), dp(20), 0)
        }
        body.addView(TextView(ctx).apply {
            text = heading
            textSize = Ui.compact
            typeface = compactTitleFace
            setTextColor(ink)
        })

        val choices = mutableMapOf<ViewGroup, List<Int>>()

        // Left-side format selector ("HEX ▾") sharing one continuous bottom underline with the input field.
        val formatLabel = TextView(ctx).apply {
            minimumHeight=dp(Ui.touch)
            textSize = Ui.secondary
            useSettingsFont(500)
            setTextColor(muted)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(8), dp(10), dp(8))
            pressFeedback(8)
            contentDescription = "Choose color format"
        }

        val input = EditText(ctx).apply {
            minimumHeight=dp(Ui.touch)
            accentSelection(palette)
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_DONE
            filters = arrayOf(InputFilter.LengthFilter(128))
            typeface = Typeface.MONOSPACE
            textSize = SettingsUi.body
            setTextColor(ink)
            setHintTextColor(muted)
            hint = ColorFormat.HEX.hint
            contentDescription = "Color value"
            background = null
            setPadding(dp(4), dp(8), dp(2), dp(8))
            setSelectAllOnFocus(true)
        }

        val restore = ctx.iconButton(R.drawable.pref_reset,"Restore original colour",muted) {}
        val inputRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = underlineDrawable(blendColor(palette.settingsBackground(), ink, 0.28f), dp(1).coerceAtLeast(1))
            addView(formatLabel, LayoutParams(-2, -2))
            addView(input, LayoutParams(0, -2, 1f))
            addView(restore, LayoutParams(dp(40), dp(Ui.touch)))
        }

        input.setOnFocusChangeListener { _, focused ->
            inputRow.background = underlineDrawable(
                if (focused) accent else blendColor(palette.settingsBackground(), ink, 0.28f),
                if (focused) dp(2) else dp(1).coerceAtLeast(1)
            )
        }

        var syncing = false
        val plane = ColorSurface(false)
        val hue = ColorSurface(true)

        fun refresh(updateText: Boolean) {
            val color = current
            restore.visibility = if (color == original) View.GONE else View.VISIBLE
            var marked = false
            choices.forEach { (strip, values) ->
                values.forEachIndexed { index, rgb ->
                    strip.getChildAt(index).isSelected = !marked && rgb == color
                    if (rgb == color) marked = true
                }
            }
            plane.invalidate()
            hue.invalidate()
            formatLabel.text = ctx.getString(R.string.picker_format,activeFormat.name)
            input.hint = activeFormat.hint
            if (updateText) {
                syncing = true
                input.setText(ColorParser.format(color, activeFormat))
                input.setSelection(input.length())
                input.error = null
                syncing = false
            }
        }

        fun selectColor(color:Int) {
            current=color
            Color.colorToHSV(color,hsv)
            refresh(true)
        }
        restore.setOnClickListener { selectColor(original) }
        formatLabel.setOnClickListener {
            radioChoices(ctx as android.app.Activity,"Colour format",
                ColorFormat.entries.associate { it.name to it.title },activeFormat.name) {
                activeFormat=ColorFormat.valueOf(it)
                refresh(true)
            }
        }

        val errorLabel=TextView(ctx).apply {
            textSize=SettingsUi.support
            setTextColor(ink)
            accessibilityLiveRegion=View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        var valid=true
        fun picked() {
            current=Color.HSVToColor(hsv)
            refresh(true)
        }
        plane.onPick = ::picked
        hue.onPick = ::picked

        val columns = LinearLayout(ctx).apply {
            orientation = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
        }
        body.addView(columns, LayoutParams(-1, -2).apply { topMargin = dp(14) })

        val controls = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
        }
        val details = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
        }
        fun column() = if (wide) LayoutParams(0, -2, 1f) else LayoutParams(-1, -2)
        columns.addView(controls, column())
        columns.addView(details, column().apply {
            if (wide) marginStart = dp(18) else topMargin = dp(12)
        })

        // Full-width gradient plane & 14dp hue pill aligned with dialog padding.
        controls.addView(plane, LayoutParams(-1, dp(if (wide) 144 else 184)))
        controls.addView(hue, LayoutParams(-1, dp(Ui.touch)).apply { topMargin = dp(6) })

        // Single clean underline row: [HEX ▾] [#CBA6F7]
        details.addView(inputRow, LayoutParams(-1, -2).apply { bottomMargin = dp(14) })

        val recentWrap = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        fun addStrip(parent: LinearLayout, title: String, hintText: String?, values: List<Int>, removable: Boolean) {
            if (values.isEmpty()) return
            parent.addView(LinearLayout(ctx).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(TextView(ctx).apply {
                    text = title
                    textSize = SettingsUi.support
                    useSettingsFont(500)
                    setTextColor(muted)
                }, LayoutParams(0, -2, 1f))
                if (hintText != null) {
                    addView(TextView(ctx).apply {
                        text = hintText
                        textSize = Ui.caption
                        useSettingsFont()
                        setTextColor(muted)
                        alpha = 0.75f
                    })
                }
            }, LayoutParams(-1, -2).apply { bottomMargin = dp(4) })

            val options = values.map { ColorParser.format(it) to it }
            val strip = swatches(ctx, palette, heading, options, null, Gravity.START) { _, color ->
                selectColor(color)
            }
            choices[strip] = values
            parent.addView(strip, LayoutParams(-1, -2))
            if (removable) values.forEachIndexed { index, color ->
                strip.getChildAt(index).apply {
                    tooltipText = "Hold to remove"
                    setOnLongClickListener {
                        history.forget(color)
                        recentWrap.removeAllViews()
                        choices.remove(strip)
                        addStrip(recentWrap, "Recent", "Hold to remove", history.colors, true)
                        refresh(false)
                        true
                    }
                }
            }
        }

        val defaults = listOf(0xFFFFFF, 0x000000, 0xFF6676, 0xFFB55C, 0xFFDF66, 0x64D79B, 0x64AAFF, 0xB79AFF)
        val presetValues = (presets.values + defaults.map { it or Color.BLACK }).distinct().take(8)
        addStrip(details, "Presets", null, presetValues, false)
        details.addView(recentWrap, LayoutParams(-1, -2).apply { topMargin = dp(10) })
        addStrip(recentWrap, "Recent", "Hold to remove", history.colors, true)

        fun commit() {
            if (!valid || validate(current)!=null) return
            history.remember(current)
            dialog.dismiss()
            applyColor(current)
        }
        input.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_DONE) { commit(); true } else false
        }
        val actions = ConfirmationActions(ctx,palette,"Apply",false,dialog::dismiss,::commit,textOnly=true)
        input.addTextChangedListener(afterEdit {
            var error:String? = null
            if (!syncing) {
                val parsed=ColorParser.parse(input.text.toString(),activeFormat)
                if (parsed==null) error="Enter ${activeFormat.hint}"
                else {
                    activeFormat=parsed.first
                    current=parsed.second
                    Color.colorToHSV(current,hsv)
                    refresh(false)
                }
            }
            val problem=error ?: validate(current)
            valid=problem==null
            errorLabel.text=problem
            errorLabel.visibility=if(valid) View.GONE else View.VISIBLE
            actions.primary.isEnabled=valid
            actions.primary.alpha=if(valid) 1f else .45f
        })
        refresh(true)
        val scroll=ScrollView(ctx).apply {
            isVerticalScrollBarEnabled=false
            isFocusableInTouchMode=true
            addView(body)
            requestFocus()
        }
        dialog.setContentView(LinearLayout(ctx).apply {
            orientation=LinearLayout.VERTICAL
            addView(scroll,LayoutParams(-1,-2,1f))
            addView(errorLabel,LayoutParams(-1,-2).apply { setMargins(dp(20),dp(4),dp(20),0) })
            addView(actions.row,LayoutParams(-1,-2).apply { setMargins(dp(8),dp(4),dp(8),dp(8)) })
        })
        dialog.window?.apply {
            setBackgroundDrawable(palette.floatingPanel(ctx))
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        dialog.show()
        body.isFocusableInTouchMode = true
        body.requestFocus()
        dialog.window?.apply {
            centerDialog(ctx, dp(config.screenWidthDp))
            if (wide) setLayout(minOf(dp(680), dp(config.screenWidthDp - 40)), -2)
        }
    }

    private inner class ColorSurface(private val hueBar: Boolean) : View(ctx) {
        var onPick: () -> Unit = {}
        private val brush = Paint(Paint.ANTI_ALIAS_FLAG)
        private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dpf(1f)
            color = if (palette.light) 0x22000000 else 0x28FFFFFF
        }
        private val ramp = IntArray(7) { Color.HSVToColor(floatArrayOf(it * 60f, 1f, 1f)) }
        private val barHalf = dpf(7f)
        private val planeRadius = dpf(14f)
        private val thumbR = dpf(8f)
        private var lastHue = -1f
        private var gradient: Shader? = null
        private var shade: Shader? = null

        init {
            contentDescription = if (hueBar) "Hue" else "Saturation and brightness"
            isClickable = true
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            gradient = if (hueBar) LinearGradient(0f, 0f, w.toFloat(), 0f, ramp, null, Shader.TileMode.CLAMP) else null
            shade = LinearGradient(0f, 0f, 0f, h.toFloat(), Color.TRANSPARENT, Color.BLACK, Shader.TileMode.CLAMP)
        }

        override fun onDraw(canvas: Canvas) {
            val mid = height * 0.5f
            brush.style = Paint.Style.FILL
            if (hueBar) {
                brush.shader = gradient
                canvas.drawRoundRect(0f, mid - barHalf, width.toFloat(), mid + barHalf, barHalf, barHalf, brush)
                brush.shader = null
                canvas.drawRoundRect(0f, mid - barHalf, width.toFloat(), mid + barHalf, barHalf, barHalf, borderPaint)
            } else {
                if (gradient == null || lastHue != hsv[0]) {
                    lastHue = hsv[0]
                    gradient = LinearGradient(
                        0f, 0f, width.toFloat(), 0f,
                        Color.WHITE,
                        Color.HSVToColor(floatArrayOf(lastHue, 1f, 1f)),
                        Shader.TileMode.CLAMP
                    )
                }
                for (layer in listOf(gradient, shade)) {
                    brush.shader = layer
                    canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), planeRadius, planeRadius, brush)
                }
                brush.shader = null
                canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), planeRadius, planeRadius, borderPaint)
            }

            val tx = (width * (if (hueBar) hsv[0] / 360f else hsv[1])).coerceIn(thumbR, width - thumbR)
            val ty = if (hueBar) mid else (height * (1f - hsv[2])).coerceIn(thumbR, height - thumbR)
            val thumbFill = if (hueBar) Color.HSVToColor(floatArrayOf(hsv[0], 1f, 1f)) else Color.HSVToColor(hsv)
            brush.style = Paint.Style.FILL
            brush.color = thumbFill
            canvas.drawCircle(tx, ty, thumbR, brush)
            brush.style = Paint.Style.STROKE
            brush.strokeWidth = dpf(3.2f)
            brush.color = 0x66000000
            canvas.drawCircle(tx, ty, thumbR, brush)
            brush.strokeWidth = dpf(2f)
            brush.color = Color.WHITE
            canvas.drawCircle(tx, ty, thumbR, brush)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> parent.requestDisallowInterceptTouchEvent(true)
                MotionEvent.ACTION_UP -> performClick()
                MotionEvent.ACTION_CANCEL -> return true
            }
            val x = (event.x / width.coerceAtLeast(1)).coerceIn(0f, 1f)
            if (hueBar) hsv[0] = x * 359.99f
            else {
                hsv[1] = x
                hsv[2] = 1f - (event.y / height.coerceAtLeast(1)).coerceIn(0f, 1f)
            }
            onPick()
            return true
        }

        override fun performClick(): Boolean = super.performClick()
    }
}
