package dev.anyplay.webview

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.view.*
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.PathInterpolator
import android.widget.*

internal object SheetMotion {
    const val scrim = 200L
    const val slide = 260L
    const val stretch = 340L
    const val roll = 360L
    val rollEase = android.view.animation.AccelerateDecelerateInterpolator()
    const val fade = 150L
    const val check = 120L
    const val press = 80L
    val accelerate = PathInterpolator(.3f,0f,1f,1f)
    val glide = PathInterpolator(.3f,0f,0f,1f)
}

internal class SheetColors(context: Context) {
    private val palette = Appearance(context)
    val accent = palette.color(R.color.accent)
    val onAccent = palette.color(R.color.on_accent)
    val ink = palette.color(R.color.text_primary)
    val muted = palette.color(R.color.text_secondary)
    val surface = palette.color(R.color.dialog_surface)
    val track = palette.color(R.color.order_surface)
    // Flat darker tonal fill gives crisp recessed depth without inner/outer shadows.
    val groove = blendColor(surface,Color.BLACK,if (palette.light) .07f else .36f)
    val innerShadow = when {
        palette.light -> 0x38000000
        palette.black -> 0x85000000.toInt()
        else -> 0x68000000
    }
    val innerLight = when {
        palette.light -> 0x99ffffff.toInt()
        palette.black -> 0x18ffffff
        else -> 0x22ffffff
    }
    val border = (muted and 0xffffff) or 0x42000000
    val indicator = blendColor(track,Color.WHITE,if (palette.light) .94f else .14f)
    val selectedInk = ink
    val chip = blendColor(track,accent,.09f)
}

internal fun Context.sheetShape(fill: Int, radius: Int, stroke: Int? = null) = GradientDrawable().apply {
    setColor(fill)
    cornerRadius = px(radius).toFloat()
    if (stroke != null) setStroke(px(1),stroke)
}

// The listener never consumes events. View.onTouchEvent still performs the click.
@Suppress("ClickableViewAccessibility")
internal fun View.sheetPress() {
    setOnTouchListener { v,e ->
        val down = e.actionMasked == MotionEvent.ACTION_DOWN
        if ((down || e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL)
            && context.motionStyle() != "Off") {
            val scale = if (down) .97f else 1f
            v.animate().scaleX(scale).scaleY(scale).setDuration(SheetMotion.press).setInterpolator(Ui.ease).start()
        }
        false
    }
}

internal data class Segment(val title: String,val icon: Int = 0)

/** Draw one moving rectangle behind the real, measured child bounds. */
internal class SegmentedControl(ctx: Context, private val colors: SheetColors, items: List<Segment>,
    initial: Int, iconsOnly: Boolean = false,
    private val trackRadius: Int = 14,
    private val indicatorRadius: Int = 11,
    trackInsetDp: Int = 3,
    private val change: (Int) -> Unit) : LinearLayout(ctx) {
    private val indicator = RectF()
    private val density = resources.displayMetrics.density
    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = colors.indicator
        setShadowLayer(2f * density,0f,density,0x46000000)
    }
    private var current = initial
    private var motion: ValueAnimator? = null
    // 3dp top/bottom inset leaves a 48dp touch box around a 42dp track (36dp active pill).
    private val inset = ctx.px(3).toFloat()
    private val trackInsetY = ctx.px(trackInsetDp)
    private val pillInsetY = (trackInsetY + ctx.px(3)).toFloat()

    init {
        background = object : android.graphics.drawable.InsetDrawable(
            ctx.sheetShape(colors.groove,trackRadius),0,trackInsetY,0,trackInsetY) {
            override fun getPadding(padding: Rect): Boolean {
                padding.set(0,0,0,0)
                return false
            }
        }
        setPadding(0,0,0,0)
        isBaselineAligned = false
        items.forEachIndexed { i,item ->
            val button = SegmentButton(ctx,item,iconsOnly).apply {
                contentDescription = item.title
                isFocusable = true
                accessibilityDelegate = object : View.AccessibilityDelegate() {
                    override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                        super.onInitializeAccessibilityNodeInfo(host,info)
                        info.className = RadioButton::class.java.name
                        info.isCheckable = true
                        info.isChecked = host.isSelected
                    }
                }
                isSelected = i == initial
                setOnClickListener {
                    if (current != i) {
                        selectionPulse()
                        select(i)
                        change(i)
                    }
                }
            }
            button.tint(if (button.isSelected) colors.selectedInk else colors.muted)
            button.setWeight(button.isSelected)
            addView(button,LayoutParams(0,-1,1f))
        }
    }

    companion object { const val segmentTextSize = 13.5f }

    private class SegmentButton(ctx: Context, item: Segment, iconsOnly: Boolean) : FrameLayout(ctx) {
        private val icon = if (iconsOnly) ImageView(ctx).apply {
            setImageResource(item.icon)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        } else null
        private val label = if (iconsOnly) null else TextView(ctx).apply {
            text = item.title
            useSettingsFont(400)
            textSize = segmentTextSize
            gravity = Gravity.CENTER
            includeFontPadding = false
            // Use the full cell so fractional glyph widths cannot clip the last letter.
            setHorizontallyScrolling(false)
            setPadding(ctx.px(6),ctx.px(5),ctx.px(6),ctx.px(5))
            minimumHeight = ctx.px(48)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        var tintColor = 0
            private set

        init {
            minimumHeight = ctx.px(48)
            icon?.let { addView(it,LayoutParams(ctx.px(18),ctx.px(18),Gravity.CENTER)) }
            label?.let { addView(it,LayoutParams(-1,-2,Gravity.CENTER)) }
        }
        fun setWeight(active: Boolean) {
            label?.useSettingsFont(if (active) 500 else 400)
        }
        fun tint(color: Int) {
            if (color == tintColor) return
            tintColor = color
            label?.setTextColor(color)
            icon?.setColorFilter(color)
        }
    }
    private fun target(): RectF {
        val child = getChildAt(current)
        return RectF(child.left+inset,pillInsetY,child.right-inset,height-pillInsetY)
    }
    private fun snap() {
        motion?.cancel()
        indicator.set(target())
        for (i in 0 until childCount) {
            val button = getChildAt(i) as SegmentButton
            button.tint(if (i==current) colors.selectedInk else colors.muted)
            button.setWeight(i==current)
        }
        invalidate()
    }
    override fun onLayout(changed: Boolean,l:Int,t:Int,r:Int,b:Int) {
        super.onLayout(changed,l,t,r,b)
        if (changed || indicator.isEmpty) snap()
    }
    fun select(index: Int) {
        if (index == current) return
        current = index
        motion?.cancel()
        for (i in 0 until childCount) {
            val button = getChildAt(i) as SegmentButton
            button.isSelected = i == index
            button.setWeight(i == index)
        }
        if (!isLaidOut || context.motionStyle()=="Off") return snap()
        val start = RectF(indicator)
        val end = target()
        val travel = end.centerX()-start.centerX()
        val evaluator = ArgbEvaluator()
        motion = ValueAnimator.ofFloat(0f,1f).apply {
            duration = SheetMotion.stretch
            interpolator = SheetMotion.rollEase
            addUpdateListener {
                val f = it.animatedFraction
                val extra = segmentStretch(f,travel,end.width())
                val center = start.centerX()+travel*f
                // Retarget from the current width without accumulating stretch on rapid taps.
                val half = end.width()/2 + maxOf(extra,(start.width()-end.width())*.5f*(1f-f))
                indicator.left = (center-half).coerceAtLeast(inset)
                indicator.right = (center+half).coerceAtMost(width-inset)
                for (i in 0 until childCount) {
                    val button = getChildAt(i) as SegmentButton
                    val x = (button.left+button.right)/2f
                    val distance = minOf(x-indicator.left,indicator.right-x)
                    val blend = (.5f+distance/(button.width*.45f).coerceAtLeast(1f)).coerceIn(0f,1f)
                    button.tint(evaluator.evaluate(blend,colors.muted,colors.selectedInk) as Int)
                }
                invalidate()
            }
            start()
        }
    }
    override fun dispatchDraw(canvas: Canvas) {
        val radius = context.px(indicatorRadius).toFloat()
        canvas.drawRoundRect(indicator,radius,radius,shadow)
        super.dispatchDraw(canvas)
    }
}

/** Measure the final check slot before TagRow animates the new positions. */
internal class ToggleChip(ctx: Context, private val colors: SheetColors, name: String, initial: Boolean,
    change: (Boolean) -> Unit) : CheckedTextView(ctx) {
    private val fill = ctx.sheetShape(if (initial) colors.chip else colors.track,20)
    private val check = ctx.getDrawable(R.drawable.ic_check)!!.mutate().apply { setTint(colors.accent) }
    private val compact = ctx.resources.configuration.screenWidthDp < 370
    private val side = ctx.px(if (compact) 10 else 14)
    private val slot = ctx.px(if (compact) 16 else 20)
    private val checkHalf = ctx.px(if (compact) 6 else 7)
    private fun reserveCheck(on: Boolean) {
        val vertical = context.px(7)
        setPaddingRelative(side + if (on) slot else 0,vertical,side,vertical)
    }
    private var amount = if (initial) 1f else 0f
    private var motion: ValueAnimator? = null
    init {
        text = name
        useSettingsFont(400)
        textSize = if (compact) 12.5f else Ui.secondary
        includeFontPadding = false
        setTextColor(colors.ink)
        gravity = Gravity.CENTER_VERTICAL
        minHeight = ctx.px(48)
        // 34dp visible pill matching the active track pill while keeping a 48dp touch target.
        val insetY = ctx.px(7)
        background = android.graphics.drawable.InsetDrawable(fill,0,insetY,0,insetY)
        reserveCheck(initial)
        isChecked = initial
        isFocusable = true
        sheetPress()
        setOnClickListener {
            selectionPulse()
            update(!isChecked)
            change(isChecked)
        }
    }
    fun update(on: Boolean) {
        if (on == isChecked) return
        isChecked = on
        reserveCheck(on)
        motion?.cancel()
        val startAmount = amount
        val from = fill.color!!.defaultColor
        val to = if (on) colors.chip else colors.track
        val evaluator = ArgbEvaluator()
        val end = if (on) 1f else 0f
        if (context.motionStyle()=="Off") {
            amount = end
            fill.setColor(to)
            invalidate()
            return
        }
        motion = ValueAnimator.ofFloat(0f,1f).apply {
            duration = SheetMotion.fade
            interpolator = android.view.animation.LinearInterpolator()
            addUpdateListener {
                val f = it.animatedFraction
                amount = startAmount + (end-startAmount)*Ui.ease.getInterpolation((f*SheetMotion.fade/SheetMotion.check).coerceAtMost(1f))
                fill.setColor(evaluator.evaluate(f,from,to) as Int)
                invalidate()
            }
            start()
        }
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (isChecked && amount > 0f) {
            val half = checkHalf
            val center = if (layoutDirection == LAYOUT_DIRECTION_RTL) width-side-half else side+half
            val y = height/2
            check.setBounds(center-half,y-half,center+half,y+half)
            check.drawSelectionCheck(canvas,amount,layoutDirection == LAYOUT_DIRECTION_RTL)
        }
    }
}

internal class DirectionPill(ctx: Context, colors: SheetColors, initial: LibraryView,
    reverse: () -> Unit) : LinearLayout(ctx) {
    // 2dp top/bottom inset inside a 30dp row yields a 26dp visible pill with zero dead gap below.
    private val inset = ctx.px(2)
    private val border = ctx.px(1)
    private val viewport = Path()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w,h,oldw,oldh)
        val edge = border.toFloat()
        val top = inset + edge
        val radius = (h/2f - top).coerceAtLeast(0f)
        viewport.rewind()
        viewport.addRoundRect(edge,top,w-edge,h-top,radius,radius,Path.Direction.CW)
    }

    override fun dispatchDraw(canvas: Canvas) {
        val save = canvas.save()
        canvas.clipPath(viewport)
        super.dispatchDraw(canvas)
        canvas.restoreToCount(save)
    }

    private val arrow = ImageView(ctx).apply {
        setImageResource(R.drawable.ic_material_round_arrow_back)
        setColorFilter(colors.accent)
    }
    private val labels = Array(2) {
        TextView(ctx).apply {
            textSize = 11.5f
            useSettingsFont(500)
            isSingleLine = true
            includeFontPadding = false
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setTextColor(colors.accent)
        }
    }
    private val window = FrameLayout(ctx).apply {
        labels.forEach { addView(it,FrameLayout.LayoutParams(-2,-1,Gravity.END or Gravity.CENTER_VERTICAL)) }
    }
    private var previous = initial
    private var resize: ValueAnimator? = null
    private val rollAnims = mutableListOf<android.animation.Animator>()
    private var active = 0
    init {
        gravity = Gravity.CENTER
        background = android.graphics.drawable.InsetDrawable(
            ctx.sheetShape(0,22,colors.border),0,inset,0,inset)
        setPadding(ctx.px(8),0,ctx.px(9),0)
        addView(arrow,LayoutParams(ctx.px(13),ctx.px(13)))
        addView(window,LayoutParams(0,-1).apply { marginStart = ctx.px(3) })
        isFocusable = true
        setOnClickListener { selectionPulse(); reverse() }
        render(initial,false)
    }
    fun render(view: LibraryView, animate: Boolean = true) {
        val name = view.directionLabel()
        val order = if (view.descending) "descending" else "ascending"
        contentDescription = "Sort direction, $order, ${name.replace("–"," to ")}"
        val angle = if (view.descending) 270f else 90f
        val moving = animate && context.motionStyle() != "Off"
        arrow.animate().cancel()
        if (moving) arrow.animate().rotation(angle).setDuration(SheetMotion.scrim).setInterpolator(Ui.ease).start()
        else arrow.rotation = angle
        if (labels[active].text == name) return
        val forward = view.rollForwardFrom(previous)
        previous = view
        resize?.cancel()
        rollAnims.forEach { it.cancel() }
        rollAnims.clear()
        labels.forEach { it.animate().cancel() }
        // Reuse the fainter label during rapid switches, keeping the brighter one in motion.
        val other = 1-active
        if (labels[other].text == name || labels[other].alpha <= labels[active].alpha) active = other
        val old = labels[1-active]
        val next = labels[active]
        if (next.text != name) next.alpha = 0f
        next.text = name
        val target = kotlin.math.ceil(next.paint.measureText(name)).toInt() + context.px(4)
        // Both labels keep their natural width while the viewport expands or contracts.
        next.layoutParams = next.layoutParams.apply { width = target }
        fun setWidthTo(value: Int) {
            window.layoutParams = window.layoutParams.apply { width = value }
        }
        if (!moving || !isLaidOut) {
            setWidthTo(target)
            old.alpha = 0f
            next.alpha = 1f
            next.translationY = 0f
            return
        }
        // Reverse a partially visible label in place on a rapid second tap.
        val travel = (window.height - 2 * inset).coerceAtLeast(1) * .85f
        if (next.alpha == 0f) next.translationY = travel * (if (forward) 1f else -1f)
        val exit = travel * (if (forward) -1f else 1f)
        fun animate(view: View, prop: android.util.Property<View, Float>, to: Float,
                    dur: Long, interp: android.animation.TimeInterpolator, delay: Long = 0L) =
            android.animation.ObjectAnimator.ofFloat(view, prop, to).apply {
                duration = dur
                startDelay = delay
                interpolator = interp
                start()
            }.also { rollAnims.add(it) }
        animate(old, View.ALPHA, 0f, 200L, SheetMotion.accelerate)
        animate(old, View.TRANSLATION_Y, exit, SheetMotion.roll, SheetMotion.rollEase)
        animate(next, View.ALPHA, 1f, 280L, Ui.ease, 60L)
        animate(next, View.TRANSLATION_Y, 0f, SheetMotion.roll, SheetMotion.rollEase)
        if (window.width != target) resize = ValueAnimator.ofInt(window.width,target).apply {
            duration = SheetMotion.roll
            interpolator = SheetMotion.rollEase
            addUpdateListener { setWidthTo(it.animatedValue as Int) }
            start()
        } else setWidthTo(target)
    }
}
