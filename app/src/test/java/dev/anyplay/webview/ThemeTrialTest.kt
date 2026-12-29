package dev.anyplay.webview

import android.os.Bundle
import android.view.View
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.TextView
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w320dp-h600dp")
class ThemeTrialTest {
    class OfflineHost:LaunchActivity() {
        override fun bindService(service:android.content.Intent,connection:android.content.ServiceConnection,flags:Int)=false
    }
    @After fun cleanup() { ThemeTrial.end() }

    private fun View.walk():Sequence<View> = sequence {
        yield(this@walk)
        if(this@walk is ViewGroup) for(i in 0 until childCount) yieldAll(getChildAt(i).walk())
    }

    @Test fun realEditorTrialAndRestore() {
        val controller=Robolectric.buildActivity(OfflineHost::class.java)
        val host=controller.get()
        val prefs=host.getSharedPreferences("appearance",0)
        prefs.edit().putString("accent","Coral").putBoolean("amoled",true).apply()
        val before=prefs.all
        host.getSharedPreferences("library",0).edit().putString("motion","Off").apply()
        controller.create(Bundle().apply {
            putInt("page",2)
            putString("preference","Appearance")
            putString("editor","create")
            putString("name","Plum")
            putBoolean("previewLight",true)
        }).start().resume().visible()
        fun tap(title:String) {
            check(host.window.decorView.walk().filterIsInstance<TextView>().first { it.text.toString()==title && it.isShown }.performClick())
        }
        try {
            tap("Try in app")
            check(ThemeTrial.current?.palette?.label=="Plum")
            check(Appearance(host).light && !Appearance(host,true).light)
            check(!Appearance(host).hasAccentOverride)
            check(before==prefs.all)
            tap("Edit")
            check(ThemeTrial.current==null && Appearance(host).black)
            tap("Try in app")
            tap("Discard")
            check(ThemeTrial.current==null && before==prefs.all)
        } finally { controller.pause().stop().destroy() }
    }

    @Test fun recreationKeepsTrialAndFinishDiscards() {
        val controller=Robolectric.buildActivity(OfflineHost::class.java).setup()
        val host=controller.get()
        val original=Appearance(host).activeTheme
        val draft=original.copy(id="custom:rose",label="Rose")
        host.tryTheme(draft,false,Bundle())
        controller.recreate()
        val restored=controller.get()
        check(ThemeTrial.current?.owner==restored.trialOwner)
        check(Appearance(restored).activeTheme==draft)
        restored.finish()
        controller.pause().stop().destroy()
        check(ThemeTrial.current==null)
        check(Appearance(restored.applicationContext).activeTheme==original)
    }

    @Test fun previewDoesNotInterceptInputOrConnectToTransfers() {
        val host=Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val callback=TransferService.complete
        for (mode in PreviewMode.entries) {
            val preview=homePreview(host,Appearance(host).activeTheme,true,mode)
            host.setContentView(preview)
            check(TransferService.complete===callback)
            fun exact(dp:Int)=View.MeasureSpec.makeMeasureSpec(host.px(dp),View.MeasureSpec.EXACTLY)
            preview.measure(exact(360),exact(264))
            preview.layout(0,0,preview.measuredWidth,preview.measuredHeight)
            val frame=(preview as ViewGroup).getChildAt(0)
            val horizontal=mode==PreviewMode.LANDSCAPE
            val start=0
            check(preview.scrollY==start && preview.scrollX==0)
            fun gesture(action:Int,delta:Int) {
                val x=if(horizontal) 180-delta else 180
                val y=when(mode) {
                    PreviewMode.PORTRAIT -> 132-delta
                    PreviewMode.LANDSCAPE -> 132
                }
                val event=MotionEvent.obtain(0,delta.toLong(),action,host.px(x).toFloat(),host.px(y).toFloat(),0)
                try {
                    check(!frame.dispatchTouchEvent(event))
                    preview.dispatchTouchEvent(event)
                } finally { event.recycle() }
            }
            gesture(MotionEvent.ACTION_DOWN,0)
            gesture(MotionEvent.ACTION_MOVE,42)
            gesture(MotionEvent.ACTION_MOVE,92)
            gesture(MotionEvent.ACTION_CANCEL,92)
            if(horizontal) check(preview.scrollX>0 && preview.scrollY==0)
            else check(preview.scrollY!=start && preview.scrollX==0)
        }
    }

    @Test fun playerReturnAndSave() {
        val controller=Robolectric.buildActivity(OfflineHost::class.java).setup()
        val host=controller.get()
        val draft=Appearance(host).activeTheme.copy(id="custom:test",label="Plum",darkBg=0xff200929.toInt(),accent=0xffefbcff.toInt())
        try {
            host.tryTheme(draft,false,Bundle())
            check(Appearance(host,true).settingsBackground()==draft.darkBg)
            check(CustomThemes(host).list().isEmpty())
            val child=Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
            ThemeTrial.respond(child,ThemeTrial.Action.SAVE)
            check(child.isFinishing && ThemeTrial.current!=null)
            controller.pause().resume()
            check(ThemeTrial.current==null && Appearance(host).activeTheme==draft)
            check(CustomThemes(host).list().single()==draft)
        } finally { controller.pause().stop().destroy() }
    }
}
