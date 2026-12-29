package dev.anyplay.webview

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.*
import android.widget.LinearLayout.LayoutParams

internal class AppearanceOptions(
    private val container: LinearLayout,
    private val palette: Appearance,
    private val changed: (theme: Boolean) -> Unit,
    private val editTheme: (ThemePalette?) -> Unit
) {
    companion object {
        // Preserves the App Theme carousel scroll offset across in-place theme/mode rebuilds.
        internal var carouselScrollX: Int = 0
    }

    private val ctx = container.context
    private val accent = palette.color(R.color.accent)
    private val onAccent = palette.color(R.color.on_accent)
    private val ink = palette.color(R.color.text_primary)
    private val muted = palette.settingsMuted()
    private val controlFill = palette.settingsControl()
    private fun dp(n: Int) = ctx.px(n)

    private fun subLabel(textValue: String, topDp: Int = 18, bottomDp: Int = 10) = TextView(ctx).apply {
        text = textValue
        textSize = 13f
        useSettingsFont(500)
        setTextColor(accent)
        setPadding(dp(2), dp(topDp), dp(2), dp(bottomDp))
    }

    /**
     * Connected Material 3 Expressive pill group with smooth corner-radius, fill, text-color,
     * and lower-leading-corner checkmark transitions matching Player's connected tabs.
     */
    private fun pillRow(
        options: List<String>,
        selected: String,
        tagName: String,
        heightDp: Int = 46,
        showCheck: Boolean = false,
        onPick: (String) -> Unit
    ): LinearLayout = LinearLayout(ctx).apply {
        tag = tagName
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        val full = dp(heightDp / 2).toFloat()
        val inner = dp(8).toFloat()
        val checkSize = dp(16)
        val checkGap = dp(6)
        val argb = ArgbEvaluator()
        var current = selected
        var pendingCommit: Runnable? = null

        class PillState(
            val label: String,
            val first: Boolean,
            val last: Boolean,
            val view: LinearLayout,
            val shape: GradientDrawable,
            val text: TextView,
            val check: View?,
            val checkIcon: android.graphics.drawable.Drawable?,
            var progress: Float,
            var anim: ValueAnimator? = null,
        ) {
            fun render(p: Float) {
                progress = p
                val tl = if (first) full else inner + (full - inner) * p
                val tr = if (last) full else inner + (full - inner) * p
                val br = if (last) full else inner + (full - inner) * p
                val bl = if (first) full else inner + (full - inner) * p
                shape.cornerRadii = floatArrayOf(tl, tl, tr, tr, br, br, bl, bl)
                shape.setColor(argb.evaluate(p, controlFill, accent) as Int)
                text.setTextColor(argb.evaluate(p, ink, onAccent) as Int)
                if (check != null && checkIcon != null) {
                    val sign = if (view.layoutDirection == View.LAYOUT_DIRECTION_RTL) 1 else -1
                    text.translationX = sign * (checkSize + checkGap) * 0.5f * (1f - p)
                    check.invalidate()
                }
            }
            fun animateTo(active: Boolean) {
                view.isSelected = active
                anim?.cancel()
                val end = if (active) 1f else 0f
                if (!view.isLaidOut || ctx.motionStyle() == "Off" || progress == end) {
                    render(end)
                    return
                }
                anim = ValueAnimator.ofFloat(progress, end).apply {
                    duration = Ui.quick
                    interpolator = Ui.ease
                    addUpdateListener { render(it.animatedValue as Float) }
                    start()
                }
            }
        }

        val states = mutableListOf<PillState>()
        addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) {
                pendingCommit?.let { removeCallbacks(it) }
                pendingCommit = null
                states.forEach { it.anim?.cancel() }
            }
        })

        options.forEachIndexed { index, label ->
            val active = label == selected
            val first = index == 0
            val last = index == options.lastIndex
            val shape = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
            }
            val checkIcon = if (showCheck) ctx.getDrawable(R.drawable.ic_check)!!.mutate().apply {
                setTint(onAccent)
                setBounds(0, 0, checkSize, checkSize)
            } else null
            lateinit var stateRef: PillState
            val checkView = if (showCheck && checkIcon != null) object : View(ctx) {
                override fun onDraw(canvas: Canvas) {
                    checkIcon.drawSelectionCheck(canvas, stateRef.progress, layoutDirection == View.LAYOUT_DIRECTION_RTL)
                }
            } else null
            val textView = TextView(ctx).apply {
                text = label
                textSize = 14f
                useSettingsFont(500)
                setSingleLine()
            }
            val pill = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                isSelected = active
                contentDescription = label
                background = shape
                minimumHeight = dp(Ui.touch)
                if (checkView != null) {
                    addView(checkView, LayoutParams(checkSize, checkSize).apply { marginEnd = checkGap })
                }
                addView(textView, LayoutParams(-2, -2))
                pressFeedback(if (active) heightDp / 2 else 10, showPress = false)
                setOnClickListener {
                    if (label == current) return@setOnClickListener
                    selectionPulse()
                    current = label
                    states.forEach { it.animateTo(it.label == label) }
                    pendingCommit?.let { removeCallbacks(it) }
                    pendingCommit = null
                    onPick(label)
                }
            }
            stateRef = PillState(label, first, last, pill, shape, textView, checkView, checkIcon, if (active) 1f else 0f)
            stateRef.render(stateRef.progress)
            pill.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> stateRef.render(stateRef.progress) }
            states.add(stateRef)
            addView(pill, LayoutParams(0, dp(heightDp), 1f).apply {
                if (index > 0) marginStart = dp(3)
            })
        }
    }

    init {
        val group = SettingsGroup(container, palette, "Theme")

        // Single cohesive Rex-style Theme card containing Mode pills, App Theme carousel, AMOLED switch, and Badge shape pills.
        val themeCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(16))
        }

        // 1. Dark / Light / System pill switcher
        themeCard.addView(pillRow(palette.modes, palette.mode, "theme", heightDp = 46, showCheck = true) { mode ->
            palette.chooseTheme(mode)
            changed(true)
        }, LayoutParams(-1, -2))

        // 2. App Theme horizontal portrait phone-mockup carousel
        themeCard.addView(subLabel("App Theme", topDp = 18, bottomDp = 10))
        val strip = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
            setPadding(dp(2), dp(2), dp(2), dp(2))
        }
        val carousel = HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            addView(strip)
        }
        var carouselReady = false
        var pendingThemeCommit: Runnable? = null
        carousel.viewTreeObserver.addOnScrollChangedListener {
            if (carouselReady && carousel.isLaidOut) carouselScrollX = carousel.scrollX
        }
        carousel.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) {
                pendingThemeCommit?.let { carousel.removeCallbacks(it) }
                pendingThemeCommit = null
            }
        })
        palette.themePresets.forEachIndexed { index, preset ->
            val active = preset.id == palette.themePreset
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                isSelected = active
                contentDescription = preset.label
                addView(FrameLayout(ctx).apply {
                    addView(ThemeMockup(preset,active),FrameLayout.LayoutParams(-1,-1))
                    if(preset.id.startsWith("custom:")) {
                        addView(ctx.iconButton(R.drawable.lib_edit,"Edit ${preset.label}",ink) {
                            editTheme(preset)
                        }.apply {
                            background=android.graphics.drawable.InsetDrawable(ctx.sheetShape(palette.settingsControl(),16),dp(8))
                            setPadding(dp(15),dp(15),dp(15),dp(15))
                            scaleType=ImageView.ScaleType.FIT_CENTER
                            pressFeedback(16,inset=dp(8))
                        }, FrameLayout.LayoutParams(dp(Ui.touch),dp(Ui.touch),Gravity.TOP or Gravity.END))
                    }
                },LayoutParams(dp(86),dp(126)))
                setOnLongClickListener {
                    themeActions(ctx as android.app.Activity,palette,preset,{ editTheme(it) }) { changed(true) }
                    true
                }
                addView(TextView(ctx).apply {
                    text = preset.label
                    maxWidth = dp(86)
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    textSize = 12f
                    useSettingsFont(if (active) 500 else 400)
                    setTextColor(if (active) accent else muted)
                    gravity = Gravity.CENTER
                    setSingleLine()
                    setPadding(0, dp(8), 0, 0)
                })
                pressFeedback(14, showPress = false)
                setOnClickListener {
                    if (active) return@setOnClickListener
                    selectionPulse()
                    // Keep scroll position untouched if already visible; otherwise smoothly reveal just enough.
                    val viewW = carousel.width
                    val margin = dp(12)
                    val targetX = when {
                        left < carousel.scrollX + margin -> (left - margin).coerceAtLeast(0)
                        right > carousel.scrollX + viewW - margin -> (right - viewW + margin).coerceAtLeast(0)
                        else -> carousel.scrollX
                    }
                    carouselScrollX = targetX
                    if (targetX != carousel.scrollX && ctx.motionStyle() != "Off") {
                        carousel.smoothScrollTo(targetX, 0)
                    }
                    palette.chooseThemePreset(preset.id)
                    pendingThemeCommit?.let { carousel.removeCallbacks(it) }
                    pendingThemeCommit = null
                    changed(true)
                }
            }
            strip.addView(card, LayoutParams(-2, -2).apply {
                if (index > 0) marginStart = dp(10)
            })
        }
        // Restore exact previous carousel scroll offset before frame 0 (never clobbering it on initial layout).
        val savedCarouselX = carouselScrollX
        carousel.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
            override fun onLayoutChange(v: View, l: Int, t: Int, r: Int, b: Int, ol: Int, ot: Int, or: Int, ob: Int) {
                v.removeOnLayoutChangeListener(this)
                carousel.scrollTo(savedCarouselX, 0)
                carouselReady = true
            }
        })
        carousel.post {
            if (!carousel.isAttachedToWindow) return@post
            if (!carouselReady) {
                carousel.scrollTo(savedCarouselX, 0)
                carouselReady = true
            }
        }
        themeCard.addView(carousel, LayoutParams(-1, -2))

        // 3. AMOLED black toggle (keeps Anyplay's own AnyplaySwitch style and lets thumb animate!)
        var pendingAmoled: Runnable? = null
        val amoledRow = AnyplaySwitch(ctx, palette, rowFeedback = false).apply {
            tag = "amoled"
            text = group.label("AMOLED black", "Use pure black background for dark themes")
            textSize = SettingsUi.body
            useSettingsFont(400)
            setTextColor(ink)
            setLineSpacing(dp(2).toFloat(), 1f)
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            minHeight = dp(SettingsUi.rowMinHeight)
            setPadding(dp(2), dp(12), dp(2), dp(6))
            background = null
            pressFeedback(0, showPress = false)
            isChecked = palette.amoled
            setOnCheckedChangeListener { _, enabled ->
                palette.chooseAmoled(enabled)
                pendingAmoled?.let { removeCallbacks(it) }
                pendingAmoled = null
                changed(true)
            }
            addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {}
                override fun onViewDetachedFromWindow(v: View) {
                    pendingAmoled?.let { removeCallbacks(it) }
                    pendingAmoled = null
                }
            })
        }
        themeCard.addView(amoledRow, LayoutParams(-1, -2).apply { topMargin = dp(8) })

        // 4. Settings badge shape switcher (Squircle / Circle)
        themeCard.addView(subLabel("Settings badge shape", topDp = 12, bottomDp = 10))
        themeCard.addView(pillRow(palette.badgeShapes, palette.badgeShape, "badgeShape", heightDp = 44, showCheck = true) { shape ->
            palette.chooseBadgeShape(shape)
            changed(true)
        }, LayoutParams(-1, -2))

        group.addView(themeCard)
        group.entry("Create theme",icon=R.drawable.ms_palette,detail="Start with your current colours") {
            editTheme(null)
        }.tag="customThemes"
        val accentGroup = SettingsGroup(container, palette, "Accent")
        val accentChoices = palette.accentChoices
        val selectedAccent = if (palette.hasAccentOverride) palette.choice else "Theme"
        accentGroup.addView(buildAccentRow(accentChoices, selectedAccent))

        val transitions = SettingsGroup(container, palette, "Navigation")
        val prefs = ctx.getSharedPreferences("library", 0)
        val styles = pageMotionStyles
        fun populate() {
            transitions.removeAllViews()
            val current = ctx.preferredMotionStyle()
            transitions.entry("Screen transitions", current, R.drawable.pref_slide, detail = "Animation between pages") {
                radioChoices(ctx as android.app.Activity, "Screen transitions", styles.associateWith { it }, current) {
                    prefs.edit().putString("motion", it).apply()
                    populate()
                    transitions.enterPage(true,transitions.outgoingPage())
                }
            }.tag = "motion"
            transitions.entry("Preview transition", icon = R.drawable.pref_play_badge, arrow = false) {
                transitions.enterPage(true,transitions.outgoingPage())
            }
        }
        populate()
    }

    /** Compact swatches placed below the label with a Custom rainbow wheel button on the right. */
    private fun buildAccentRow(choices: Map<String, Int>, selected: String): LinearLayout {
        return LinearLayout(ctx).apply {
            tag = "accent"
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            addView(TextView(ctx).apply {
                text = "App colour"
                textSize = 14f
                useSettingsFont(500)
                setTextColor(ink)
                setPadding(dp(2), 0, dp(2), dp(10))
            })
            addView(colourControls(ctx,palette,"Accent colour",choices,selected,choices[selected] ?: palette.custom) { name,value ->
                palette.chooseAccent(name,if (name == "Custom") value else null)
                changed(false)
            })
        }
    }

    /** Miniature Anyplay UI preview card showing each theme's real surfaces, accent, and secondary tint. */
    private inner class ThemeMockup(private val preset: ThemePalette, private val active: Boolean) : View(ctx) {
        private val brush = Paint(Paint.ANTI_ALIAS_FLAG)
        private val borderStroke = (ink and 0x00FFFFFF) or 0x20000000

        private val preview = Appearance(ctx,preview=preset,previewLight=palette.light)
        override fun onDraw(canvas: Canvas) {
            val d = resources.displayMetrics.density
            val pad = if (active) 2f * d else 1f * d
            val w = width.toFloat()
            val h = height.toFloat()
            val bg=preview.settingsBackground()
            val card=preview.settingsCard()
            val search=preview.settingsSearch()
            val bar=preview.settingsControl()
            val fg=preview.color(R.color.text_primary)
            val sampleAccent=preview.color(R.color.accent)
            fun inkAlpha(a: Int) = (fg and 0x00FFFFFF) or (a shl 24)
            fun rect(l: Float, t: Float, r: Float, b: Float, rad: Float, col: Int) {
                brush.color = col
                canvas.drawRoundRect(w * l, h * t, w * r, h * b, rad * d, rad * d, brush)
            }

            // Outer phone frame background
            brush.style = Paint.Style.FILL
            brush.color = bg
            canvas.drawRoundRect(pad, pad, w - pad, h - pad, 14f * d, 14f * d, brush)

            // Subtle header bar + search pill
            rect(0.11f, 0.085f, 0.42f, 0.135f, 3f, sampleAccent)
            brush.color = search
            canvas.drawCircle(w * 0.83f, h * 0.11f, 4.2f * d, brush)

            // Mini search field
            rect(0.11f, 0.175f, 0.89f, 0.255f, 6f, search)
            brush.color = inkAlpha(70)
            canvas.drawCircle(w * 0.20f, h * 0.215f, 2.2f * d, brush)
            rect(0.28f, 0.206f, 0.62f, 0.224f, 2f, inkAlpha(55))

            // Card 1: mini category/media row with accent badge + 2 skeleton text lines
            rect(0.11f, 0.305f, 0.89f, 0.505f, 9f, card)
            brush.color = (sampleAccent and 0x00FFFFFF) or 0x38000000
            canvas.drawCircle(w * 0.26f, h * 0.405f, 8.5f * d, brush)
            brush.color = sampleAccent
            canvas.drawCircle(w * 0.26f, h * 0.405f, 3.8f * d, brush)
            rect(0.42f, 0.365f, 0.78f, 0.393f, 2f, inkAlpha(175))
            rect(0.42f, 0.420f, 0.66f, 0.442f, 2f, inkAlpha(80))

            // Card 2: mini toggle row with secondary badge + pill switch
            rect(0.11f, 0.545f, 0.89f, 0.725f, 9f, card)
            brush.color = (preset.secondaryDot and 0x00FFFFFF) or 0x40000000
            canvas.drawCircle(w * 0.24f, h * 0.635f, 6.2f * d, brush)
            brush.color = preset.secondaryDot
            canvas.drawCircle(w * 0.24f, h * 0.635f, 2.8f * d, brush)
            rect(0.37f, 0.606f, 0.57f, 0.630f, 2f, inkAlpha(155))
            rect(0.37f, 0.652f, 0.50f, 0.670f, 2f, inkAlpha(75))
            // Mini Anyplay switch
            rect(0.625f, 0.602f, 0.825f, 0.668f, 5f, sampleAccent)
            brush.color = ThemeContrast.onColor(sampleAccent)
            canvas.drawCircle(w * 0.775f, h * 0.635f, 3.2f * d, brush)

            // Mini bottom navigation dock
            rect(0.08f, 0.815f, 0.92f, 0.945f, 8f, bar)
            brush.color = inkAlpha(65)
            canvas.drawCircle(w * 0.24f, h * 0.880f, 2.4f * d, brush)
            canvas.drawCircle(w * 0.46f, h * 0.880f, 2.4f * d, brush)
            // Active dock pill
            rect(0.62f, 0.852f, 0.82f, 0.908f, 5f, (sampleAccent and 0x00FFFFFF) or 0x55000000)
            brush.color = sampleAccent
            canvas.drawCircle(w * 0.72f, h * 0.880f, 2.3f * d, brush)

            // Outer frame border (accent highlight when selected)
            brush.style = Paint.Style.STROKE
            brush.strokeWidth = if (active) 2.2f * d else 1f * d
            brush.color = if (active) accent else borderStroke
            canvas.drawRoundRect(pad, pad, w - pad, h - pad, 14f * d, 14f * d, brush)
            brush.style = Paint.Style.FILL
        }
    }
}
