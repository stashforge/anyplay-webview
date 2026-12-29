package dev.anyplay.webview

import android.app.Activity
import android.graphics.*
import android.graphics.drawable.ColorDrawable
import android.view.*
import android.widget.*

/** Player rows share the settings track, with a wider exact entry range than the drag range. */
internal class SliderReadout(val marker: Int?, val format: (Int) -> String,
                             val edit: (Int, (Int) -> Unit) -> Unit)

internal fun settingsSlider(host: Activity,palette: Appearance,title: String,range: IntRange,initial: Int,
                            unit: String="",step: Int=1,icon: Int=R.drawable.ms_music_note,commit: () -> Unit={},readout: SliderReadout?=null,change: (Int)->Unit): View {
    val accent = palette.color(R.color.accent)
    val muted = palette.color(R.color.text_secondary)
    val label = settingLabel(host,palette,title,icon)
    if (icon == 0 && readout != null) label.setPadding(0,0,0,0)
    val amount = TextView(host).apply {
        textSize = Ui.secondary
        useSettingsFont(400)
        fontFeatureSettings = "tnum"
        gravity = Gravity.END or Gravity.CENTER_VERTICAL
        setTextColor(android.content.res.ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_pressed),intArrayOf(android.R.attr.state_focused),intArrayOf()),
            intArrayOf(accent,accent,muted)))
        minHeight = host.px(Ui.touch)
        setSingleLine()
        if (readout!=null) {
            setAutoSizeTextTypeUniformWithConfiguration(10,Ui.secondary.toInt(),1,android.util.TypedValue.COMPLEX_UNIT_SP)
        }
        val maxSample = host.getString(R.string.subtitle_value, range.last, unit)
        val widthPx = kotlin.math.ceil(paint.measureText(maxSample)).toInt() + host.px(2)
        layoutParams = LinearLayout.LayoutParams(if (readout==null) widthPx else host.px(Ui.touch), -2).apply {
            marginStart = if (readout==null) host.px(8) else 0
        }
    }
    val bar = object : SeekBar(host) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private fun dp(n:Int) = host.px(n).toFloat()
        private var bubble: View? = null
        private val xy = IntArray(2)
        private val rootXY = IntArray(2)
        private val marker = Path()
        private val arcBox = RectF()
        private fun center(): Float {
            val f = progress.toFloat()/max
            return paddingLeft+(width-paddingLeft-paddingRight)*(if (layoutDirection==LAYOUT_DIRECTION_RTL) 1f-f else f)
        }
        fun showTip() {
            val root = rootView as? ViewGroup ?: return
            val bar = this
            val tip = bubble ?: object : View(host) {
                override fun onDraw(c: Canvas) {
                    val cx = width / 2f
                    val r1 = dp(15)
                    val r2 = r1 * 0.38f
                    val d = r1 * 2.55f
                    val bulbCy = dp(16)
                    val thumbCy = bulbCy + d
                    // Exact G1 circle-line-fillet-circle solution for alpha = 43 deg, waist half-width = 0.05 * r1.
                    val alpha = 43f
                    val rf = r1 * 0.804691f
                    val fx = r1 * 0.854691f
                    val fy = bulbCy + r1 * 1.729637f
                    val ang2 = 43.8260f
                    if (bar.isPressed || bar.isFocused) {
                        paint.color = palette.color(R.color.option_selected)
                        c.drawCircle(cx, thumbCy, dp(19), paint)
                    }
                    paint.color = accent
                    marker.rewind()
                    arcBox.set(cx - r1, bulbCy - r1, cx + r1, bulbCy + r1)
                    marker.arcTo(arcBox, 180f - alpha, 180f + 2f * alpha, true)
                    arcBox.set(cx + fx - rf, fy - rf, cx + fx + rf, fy + rf)
                    marker.arcTo(arcBox, 180f + alpha, -(alpha + ang2), false)
                    arcBox.set(cx - r2, thumbCy - r2, cx + r2, thumbCy + r2)
                    marker.arcTo(arcBox, -ang2, 180f + 2f * ang2, false)
                    arcBox.set(cx - fx - rf, fy - rf, cx - fx + rf, fy + rf)
                    marker.arcTo(arcBox, ang2, -(alpha + ang2), false)
                    marker.close()
                    c.drawPath(marker, paint)
                    paint.color = palette.color(R.color.on_accent)
                    paint.textAlign = Paint.Align.CENTER
                    paint.textSize = dp(12) + dp(1) / 2f
                    paint.fontFeatureSettings = "tnum"
                    val n = range.first+progress*step
                    val text = readout?.format?.invoke(n) ?: n.toString()
                    paint.textSize *= minOf(1f,dp(26)/paint.measureText(text))
                    c.drawText(text, cx, bulbCy-(paint.ascent()+paint.descent())/2, paint)
                }
            }.also {
                bubble = it
                it.layout(0,0,host.px(40),host.px(76))
                it.pivotX = it.width / 2f
                it.pivotY = dp(16) + dp(15) * 2.55f
                root.overlay.add(it)
                if (host.motionStyle()!="Off") {
                    it.scaleX = .15f
                    it.scaleY = .15f
                    it.alpha = 0f
                    it.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(160L).setInterpolator(Ui.ease).start()
                }
            }
            getLocationInWindow(xy)
            root.getLocationInWindow(rootXY)
            val thumbOffsetY = dp(16) + dp(15) * 2.55f
            tip.x = (xy[0]-rootXY[0]+center()-tip.width/2).coerceIn(0f,(root.width-tip.width).coerceAtLeast(0).toFloat())
            tip.y = (xy[1]-rootXY[1]+height/2f-thumbOffsetY).coerceAtLeast(0f)
            tip.invalidate()
            invalidate()
        }
        fun hideTip(instant: Boolean=false) {
            val tip = bubble ?: return
            bubble = null
            val layer = (rootView as? ViewGroup)?.overlay ?: return
            if (instant || host.motionStyle()=="Off") layer.remove(tip)
            else tip.animate().alpha(0f).scaleX(.2f).scaleY(.2f).setDuration(140L).withEndAction { layer.remove(tip) }.start()
            invalidate()
        }
        override fun onDetachedFromWindow() { hideTip(true); super.onDetachedFromWindow() }
        override fun onDraw(c: Canvas) {
            val x = center()
            val y = height/2f
            val start = paddingLeft.toFloat()
            val end = width-paddingRight.toFloat()
            val rtl = layoutDirection==LAYOUT_DIRECTION_RTL
            val r = dp(1)
            paint.color = (muted and 0xffffff) or 0xaa000000.toInt()
            c.drawRoundRect(start,y-r,end,y+r,r,r,paint)
            paint.color = accent
            c.drawRoundRect(if (rtl) x else start,y-r,if (rtl) end else x,y+r,r,r,paint)
            readout?.marker?.let {
                val fraction = (it-range.first).toFloat()/(range.last-range.first)
                val tick = start+(end-start)*(if (rtl) 1-fraction else fraction)
                paint.color = muted
                c.drawRect(tick-r/2,y-dp(4),tick+r/2,y+dp(4),paint)
            }
            if (max<=12) for (i in 0..max) {
                val tx = start+(end-start)*i/max
                paint.color = if ((tx<x)!=rtl) palette.color(R.color.on_accent) else muted
                c.drawCircle(tx,y,dp(1),paint)
            }
            if (bubble == null && (isPressed || isFocused)) {
                paint.color = palette.color(R.color.option_selected)
                c.drawCircle(x,y,dp(19),paint)
            }
            paint.color = accent
            c.drawCircle(x,y,dp(15) * 0.38f,paint)
        }
    }
    bar.apply {
        min = 0
        max = (range.last-range.first)/step
        progress = (initial.coerceIn(range)-range.first)/step
        background = null
        progressDrawable = ColorDrawable(Color.TRANSPARENT)
        thumb = null
        setPaddingRelative(host.px(8),0,host.px(8),0)
    }
    var current = initial
    fun display(n:Int) {
        current = n
        amount.text = readout?.let { it.format(n)+unit } ?: host.getString(R.string.subtitle_value,n,unit)
        bar.contentDescription = "$title, ${amount.text}"
        amount.contentDescription = "Edit $title, ${amount.text}"
    }
    display(initial)
    bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
        var tracking = false
        override fun onStartTrackingTouch(v:SeekBar) { tracking = true; bar.showTip() }
        override fun onStopTrackingTouch(v:SeekBar) { tracking = false; bar.hideTip(); commit() }
        override fun onProgressChanged(v:SeekBar,index:Int,user:Boolean) {
            if (!user && readout!=null) return
            val n = range.first+index*step
            display(n)
            change(n)
            bar.invalidate()
            if (tracking) bar.showTip() else commit()
        }
    })
    amount.setOnClickListener {
        if (readout!=null) {
            readout.edit(current) { n ->
                bar.progress = (n.coerceIn(range)-range.first)/step
                display(n)
                change(n)
                commit()
            }
            return@setOnClickListener
        }
        libraryDialog(host,title).prompt((range.first+bar.progress*step).toString(),"Apply",true,unit,
            if (step==1) "Allowed range: ${range.first}–${range.last}${if (unit.isNotEmpty()) " $unit" else ""}"
            else "Allowed values: ${range.step(step).joinToString()}",
            label = if (unit.isNotEmpty()) "Value ($unit)" else "Value",
            validate = { val n=it.toIntOrNull(); if(n==null || n !in range || (n-range.first)%step!=0) "Choose an allowed value" else null }) {
                bar.progress = (it.toInt()-range.first)/step
            }
    }
    val controls = LinearLayout(host).apply {
        gravity = Gravity.END or Gravity.CENTER_VERTICAL
        addView(bar,LinearLayout.LayoutParams(host.px(140),host.px(Ui.touch)))
        addView(amount)
    }
    return adaptiveRow(host,label,controls,compact=readout!=null)
}
