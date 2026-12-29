package dev.anyplay.webview

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/** Main-thread, in-memory trial. No activity references and no preference writes before Save. */
internal object ThemeTrial {
    enum class Action { EDIT, DISCARD, SAVE }
    data class Session(val palette:ThemePalette,val light:Boolean,val editor:Bundle,val owner:String)
    var current:Session?=null
        private set
    var pending:Action?=null
        private set

    fun begin(session:Session) {
        check(current==null)
        current=session
    }
    fun end() {
        current=null
        pending=null
    }
    fun respond(host:Activity, action:Action) {
        val trial=current ?: return
        if(host is LaunchActivity && host.trialOwner==trial.owner) {
            if(action==Action.SAVE) CustomThemes(host).save(trial.palette,activate=true)
            end()
            host.returnFromTrial(if(action==Action.EDIT) trial.editor else null)
        } else {
            // Unwind player/Shorts screens through their regular lifecycle.
            pending=action
            host.finish()
        }
    }

    /** Keep recovery controls readable even with a low-contrast draft. */
    fun bar(host:Activity, onAction:(Action)->Unit={ respond(host,it) }):View? {
        val session=current ?: return null
        return LinearLayout(host).apply {
            gravity=Gravity.CENTER_VERTICAL
            setPadding(host.px(12),0,host.px(4),0)
            background=host.sheetShape(0xff25262b.toInt(),24,0xff565860.toInt())
            elevation=host.px(6).toFloat()
            addView(TextView(host).apply {
                text=host.getString(R.string.trying_theme,session.palette.label)
                setTextColor(Color.WHITE)
                textSize=13f
                isSingleLine=true
                ellipsize=TextUtils.TruncateAt.END
                useSettingsFont(500)
            },LinearLayout.LayoutParams(0,-2,1f))
            for((action,title) in listOf(Action.EDIT to "Edit",Action.DISCARD to "Discard",Action.SAVE to "Save")) {
                addView(TextView(host).apply {
                    text=title
                    setTextColor(if(action==Action.SAVE) 0xffb9dbff.toInt() else Color.WHITE)
                    useSettingsFont(500)
                    gravity=Gravity.CENTER
                    textSize=13f
                    minWidth=host.px(Ui.touch)
                    minHeight=host.px(Ui.touch)
                    setPadding(host.px(8),0,host.px(8),0)
                    pressFeedback(24)
                    setOnClickListener { if(current===session) onAction(action) }
                })
            }
        }
    }

    fun attachPlayer(host:Activity,layer:FrameLayout):View? = bar(host)?.also {
        layer.addView(it,FrameLayout.LayoutParams(-2,-2,Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin=host.px(if(host.resources.configuration.screenWidthDp<480) 108 else 60)
            marginStart=host.px(8)
            marginEnd=host.px(8)
        })
    }
}
