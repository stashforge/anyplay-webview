package dev.anyplay.webview

import android.app.Activity
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import android.widget.LinearLayout.LayoutParams
import android.widget.LinearLayout.VERTICAL

/** Full-width child of PreferencesPage. Parent retains its search and scroll state. */
internal abstract class SettingsEditor(
    protected val host: Activity, val route: String, title: String,
    protected val finishPage: (Boolean) -> Unit
) {
    protected val resources get()=host.resources
    val view=object:LinearLayout(host) {
        override fun onMeasure(widthMeasureSpec:Int,heightMeasureSpec:Int) {
            beforeMeasure(View.MeasureSpec.getSize(heightMeasureSpec))
            super.onMeasure(widthMeasureSpec,heightMeasureSpec)
        }
    }
    protected open fun beforeMeasure(height:Int) {}
    protected val palette = Appearance(host)
    protected val ink = palette.color(R.color.text_primary)
    protected val muted = palette.settingsMuted()
    protected val accent = palette.color(R.color.accent)
    protected fun dp(n:Int) = host.px(n)
    protected fun label(value:String, color:Int=ink, size:Float=SettingsUi.body) = TextView(host).apply {
        text=value
        textSize=size
        useSettingsFont()
        gravity=Gravity.CENTER_VERTICAL
        setTextColor(color)
    }
    protected fun command(value:String, click:()->Unit) = label(value,accent).apply {
        gravity=Gravity.CENTER
        useSettingsFont(500)
        minHeight=dp(Ui.touch)
        minWidth=dp(Ui.touch)
        setPaddingRelative(dp(8),0,dp(8),0)
        pressFeedback(16)
        setOnClickListener { click() }
    }
    protected fun actionButton(text:String,icon:Int,tint:Int,click:()->Unit) = LinearLayout(host).apply {
        gravity=Gravity.CENTER
        minimumHeight=dp(52)
        setPadding(dp(12),dp(8),dp(12),dp(8))
        addView(label(text,tint,Ui.secondary).apply { leading(icon,tint) })
        setOnClickListener { click() }
    }
    protected val header=LinearLayout(host).apply { gravity=Gravity.CENTER_VERTICAL }
    protected val pinned=LinearLayout(host).apply { orientation=VERTICAL }
    protected val body=LinearLayout(host).apply { orientation=VERTICAL; setPadding(0,0,0,dp(20)) }
    protected val scroll=ScrollView(host).apply { addView(body); isVerticalScrollBarEnabled=false }
    protected val footer=LinearLayout(host).apply { gravity=Gravity.CENTER }
    open val dirty get()=false
    open fun picked(uri:Uri) {}
    open fun refresh() {}
    fun restoreScroll(y:Int) { scroll.scrollTo(0,y) }
    open fun snapshot(state:Bundle) {
        state.putString("editor",route)
        state.putInt("editorScroll",scroll.scrollY)
    }
    open fun back() {
        if (!dirty) finishPage(false)
        else libraryDialog(host,"Discard changes?","Your unsaved changes will be lost.").apply {
            confirm("Discard",true) { finishPage(false); true }
        }.show()
    }
    init {
        view.orientation=VERTICAL
        view.setBackgroundColor(palette.settingsBackground())
        view.isFocusableInTouchMode=true
        view.accessibilityPaneTitle=title
        header.addView(host.iconButton(R.drawable.pref_back,"Back",ink) { back() }.apply {
            background=android.graphics.drawable.InsetDrawable(host.sheetShape(palette.settingsControl(),24),dp(5))
            pressFeedback(24, inset = dp(5))
        },LayoutParams(dp(48),dp(48)))
        header.addView(label(title,accent,Ui.compact).apply {
            useSettingsFont(500)
            setPaddingRelative(dp(12),dp(8),dp(4),dp(8))
            isAccessibilityHeading=true
        },LayoutParams(0,-2,1f))
        header.minimumHeight=dp(Ui.header)
        view.addView(header,LayoutParams(-1,-2))
        view.addView(pinned,LayoutParams(-1,-2))
        view.addView(scroll,LayoutParams(-1,0,1f))
        view.addView(footer,LayoutParams(-1,-2))
    }
}
