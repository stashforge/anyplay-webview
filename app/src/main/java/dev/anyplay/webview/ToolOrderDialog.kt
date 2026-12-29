package dev.anyplay.webview

import android.app.Activity
import android.view.Gravity
import android.view.View
import android.widget.*
import dev.anyplay.webview.player.PlayerLayout
import dev.anyplay.webview.player.PlayerTool

internal fun editToolOrder(host:Activity, refresh:()->Unit) {
    val prefs=host.getSharedPreferences("library",0)
    val order=PlayerLayout(prefs).order.toMutableList()
    val palette=Appearance(host)
    val accent=palette.color(R.color.accent)
    val muted=palette.color(R.color.text_secondary)
    val list=LinearLayout(host).apply { orientation=LinearLayout.VERTICAL }
    fun dp(n:Int)=host.px(n)
    fun render() {
        list.removeAllViews()
        order.forEachIndexed { index,tool ->
            val isDivider = tool == PlayerTool.DIVIDER
            val tint = if (isDivider) accent else palette.color(R.color.text_primary)
            val row=LinearLayout(host).apply {
                gravity=Gravity.CENTER_VERTICAL
                minimumHeight=dp(Ui.touch)
                setPaddingRelative(dp(0),0,dp(4),0)
                if (isDivider) {
                    val line = View(host).apply { setBackgroundColor((accent and 0x00FFFFFF) or 0x55000000) }
                    val label = TextView(host).apply {
                        text = "Right side below"
                        textSize = 12f
                        useSettingsFont(500)
                        setTextColor(accent)
                        setPadding(dp(8),0,dp(8),0)
                    }
                    addView(LinearLayout(host).apply {
                        gravity=Gravity.CENTER_VERTICAL
                        addView(line,LinearLayout.LayoutParams(0,dp(1),1f))
                        addView(label)
                        addView(View(host).apply { setBackgroundColor((accent and 0x00FFFFFF) or 0x55000000) },
                            LinearLayout.LayoutParams(0,dp(1),1f))
                    },LinearLayout.LayoutParams(0,-2,1f).apply { marginEnd = dp(4) })
                } else {
                    addView(TextView(host).apply {
                        text=tool.label
                        textSize=SettingsUi.body
                        useSettingsFont(400)
                        setTextColor(tint)
                    },LinearLayout.LayoutParams(0,-2,1f))
                }
            }
            val handlePad = dp(14)
            row.addView(ReorderHandle(list,row) { from,to ->
                order.add(to,order.removeAt(from))
                render()
            }.apply {
                setImageResource(R.drawable.ic_drag_dots)
                setColorFilter(muted)
                scaleType=ImageView.ScaleType.FIT_CENTER
                setPadding(handlePad,handlePad,handlePad,handlePad)
                contentDescription = "Drag ${tool.label} to reorder"
            },0,LinearLayout.LayoutParams(dp(Ui.touch),dp(Ui.touch)))
            for(delta in listOf(-1,1)) row.addView(ImageButton(host).apply {
                background=null
                setImageResource(R.drawable.ms_chevron_right)
                setColorFilter(muted)
                scaleType=ImageView.ScaleType.FIT_CENTER
                val pad=dp(14)
                setPadding(pad,pad,pad,pad)
                rotation=90f*delta
                contentDescription="Move ${tool.label} "+if(delta<0) "up" else "down"
                isEnabled=index+delta in order.indices
                if(!isEnabled) alpha=.25f
                pressFeedback(24)
                setOnClickListener {
                    java.util.Collections.swap(order,index,index+delta)
                    render()
                }
            },LinearLayout.LayoutParams(dp(Ui.touch),dp(Ui.touch)))
            list.addView(row)
        }
    }
    render()
    libraryDialog(host,"Control order","In split mode, controls below the divider appear on the right.").apply {
        content(list)
        confirm("Save") {
            prefs.edit().putString("toolOrder",order.joinToString(",") { it.name }).apply()
            refresh()
            true
        }
    }.show()
}
