package dev.anyplay.webview

import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.widget.LinearLayout.LayoutParams
import android.view.*
import android.widget.*

/** Same strip, custom editor and selection behaviour in Appearance and both subtitle editors. */
internal fun colourControls(ctx: Context, palette: Appearance, title: String, choices: Map<String,Int>,
                            selected: String, current: Int, validate:(Int)->String? = { null },
                            allowReselect:Boolean=false, choose: (String,Int) -> Unit): View {
    fun dp(value: Int) = ctx.px(value)
    val row = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
    val names = if (selected in choices) choices.keys.toList() else choices.keys + selected
    val quick = quickColours(names.toList(),selected).map { it to (choices[it] ?: current) }
    val dots = swatches(ctx,palette,title,quick,selected,Gravity.START) { name,value ->
        if (allowReselect || name != selected) choose(name,value)
    }
    row.addView(dots,LayoutParams(0,-2,1f))
    val editorBtn = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPaddingRelative(dp(8), dp(2), dp(2), dp(2))
        addView(TextView(ctx).apply {
            setText(R.string.picker_custom)
            textSize = 13f
            useSettingsFont(400)
            setTextColor(palette.settingsMuted())
            setPaddingRelative(0, 0, dp(8), 0)
        })
        addView(FrameLayout(ctx).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                gradientType = GradientDrawable.SWEEP_GRADIENT
                colors = intArrayOf(
                    Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, Color.MAGENTA, Color.RED
                )
            }
            addView(ImageView(ctx).apply {
                setImageResource(R.drawable.pref_brush)
            }, FrameLayout.LayoutParams(dp(12), dp(12), Gravity.CENTER))
        }, LayoutParams(dp(22), dp(22)))
        pressFeedback(18, showPress = false)
        setOnClickListener {
            ColorPicker(ctx,palette,current,title,choices).show(validate) { picked ->
                choose(choices.entries.firstOrNull { it.value == picked }?.key ?: "Custom",picked)
            }
        }
    }
    row.addView(editorBtn,LayoutParams(-2,dp(44)))
    return row
}

internal fun quickColours(names: List<String>, selected: String?): List<String> {
    val slots = SettingsUi.quickPresets
    val quick = names.take(slots)
    return if (selected in names && selected !in quick) quick.dropLast(1)+requireNotNull(selected) else quick
}

internal fun swatches(ctx: Context, palette: Appearance, title: String, options: List<Pair<String,Int>>,
                      selected: String?, alignment: Int = android.view.Gravity.END, choose: (String,Int)->Unit): ViewGroup {
    val cells = object : ViewGroup(ctx) {
        private var span = 1
        override fun onMeasure(w:Int,h:Int) {
            val width = MeasureSpec.getSize(w)
            if (childCount==0) { setMeasuredDimension(width,0); return }
            val capacity = (width/ctx.px(30)).coerceIn(1,childCount)
            val rows = (childCount+capacity-1)/capacity
            span = (childCount+rows-1)/rows
            setMeasuredDimension(width,rows*ctx.px(34))
            for (i in 0 until childCount) getChildAt(i).measure(MeasureSpec.makeMeasureSpec(cellWidth(width),MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(ctx.px(34),MeasureSpec.EXACTLY))
        }
        private fun cellWidth(width: Int) =
            minOf(width/span,ctx.px(34))
        override fun onLayout(changed:Boolean,l:Int,t:Int,r:Int,b:Int) {
            val cell = cellWidth(width)
            for (i in 0 until childCount) {
                val col = if (layoutDirection==LAYOUT_DIRECTION_RTL) span-1-i%span else i%span
                val space = width-cell*span
                val x = col*cell + when {
                    alignment==Gravity.CENTER_HORIZONTAL -> space/2
                    (alignment==Gravity.END) != (layoutDirection==LAYOUT_DIRECTION_RTL) -> space
                    else -> 0
                }
                val y = i/span*ctx.px(34)
                getChildAt(i).layout(x,y,x+cell,y+ctx.px(34))
            }
        }
    }
    for ((name,color) in options) {
        cells.addView(object : View(ctx) {
            val brush = Paint(Paint.ANTI_ALIAS_FLAG)
            private val tick = Path().apply {
                moveTo(-4f,0f)
                lineTo(-1.3f,2.6f)
                lineTo(4f,-2.7f)
            }
            init {
                isSelected = selected==name
                contentDescription = if (name=="Custom") "Custom $title" else name
                tooltipText = contentDescription
                pressFeedback(24,showPress=false)
                setOnClickListener {
                    selectionPulse()
                    if (!isSelected) {
                        for (i in 0 until cells.childCount) {
                            val sibling = cells.getChildAt(i)
                            sibling.isSelected = sibling === this
                        }
                        if (ctx.motionStyle()!="Off") {
                            animate().cancel()
                            scaleX = .88f
                            scaleY = .88f
                            animate().scaleX(1f).scaleY(1f).setDuration(180L).setInterpolator(Ui.ease).start()
                        }
                    }
                    choose(name,color)
                }
            }
            override fun onDraw(canvas: Canvas) {
                canvas.translate(width/2f,height/2f)
                val scale = resources.displayMetrics.density
                val factor = if (isPressed && ctx.motionStyle()!="Off") .9f else 1f
                canvas.scale(scale*factor,scale*factor)
                brush.style = Paint.Style.FILL
                fun disk(r:Float,c:Int) { brush.color=c; canvas.drawCircle(0f,0f,r,brush) }
                if (isSelected) {
                    brush.style = Paint.Style.STROKE
                    brush.strokeWidth = 1.5f
                    disk(14f,if (color == Color.BLACK || color == Color.WHITE) palette.color(R.color.text_secondary) else color or Color.BLACK)
                    brush.style = Paint.Style.FILL
                }
                disk(11.5f,palette.color(R.color.track_inactive))
                disk(11f,color)
                if (isSelected) {
                    brush.color = ThemeContrast.onColor(color)
                    brush.style = Paint.Style.STROKE
                    brush.strokeWidth = 1.65f
                    brush.strokeCap = Paint.Cap.ROUND
                    brush.strokeJoin = Paint.Join.ROUND
                    canvas.drawPath(tick,brush)
                }
            }
        })
    }
    return cells
}
