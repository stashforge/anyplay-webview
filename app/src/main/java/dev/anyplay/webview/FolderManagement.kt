package dev.anyplay.webview

import android.app.Activity
import android.view.Gravity
import android.view.View
import android.widget.*
import android.widget.LinearLayout.LayoutParams

/** Shared saved-list layout. Only the inner list is rebuilt when indexing finishes. */
internal abstract class FolderManagement(host:Activity,key:String,title:String,description:String,
                                         finish:(Boolean)->Unit):SettingsEditor(host,key,title,finish) {
    protected val actions=LinearLayout(host)
    private val list=LinearLayout(host).apply { orientation=LinearLayout.VERTICAL }
    private val page=LinearLayout(host).apply { orientation=LinearLayout.VERTICAL }
    init {
        val back=header.getChildAt(0)
        header.removeView(back)
        view.removeAllViews()
        view.addView(page,LayoutParams(-1,-1))
        scroll.isFillViewport=true
        SettingsScaffold(page,palette,back,actions,scroll,body).title(title)
        body.addView(label(description,muted,Ui.secondary).apply {
            setPadding(0,dp(16),0,dp(16))
        })
        body.addView(list,LayoutParams(-1,-2,1f))
        footer.orientation=LinearLayout.VERTICAL
        footer.setPadding(0,dp(8),0,dp(16))
        page.addView(footer,LayoutParams(-1,-2))
    }

    protected fun switchPicker(picker:View?,animate:Boolean=true) {
        val outgoing=if(animate) view.outgoingPage() else null
        if(view.childCount>1) view.removeViewAt(1)
        page.visibility=if(picker==null) View.VISIBLE else View.GONE
        if(picker!=null) view.addView(picker,LayoutParams(-1,-1))
        if(animate) view.enterPage(picker!=null,outgoing)
    }

    protected fun action(text:String,icon:Int,outline:Boolean=false,tonal:Boolean=false,click:()->Unit) {
        val fill=when {
            outline -> android.graphics.Color.TRANSPARENT
            tonal -> blendColor(palette.settingsBackground(),accent,.2f)
            else -> accent
        }
        val tint=when {
            outline -> palette.color(R.color.text_secondary)
            tonal -> accent
            else -> palette.color(R.color.on_accent)
        }
        footer.addView(actionButton(text,icon,tint,click).apply {
            val radius=if(tonal) Ui.cardRadius else 36
            background=host.sheetShape(fill,radius,if(outline) blendColor(palette.settingsBackground(),muted,.45f) else null)
            pressFeedback(radius)
        },LayoutParams(-1,-2).apply { if(footer.childCount>0) topMargin=dp(8) })
    }

    protected fun resetList(empty:Boolean,icon:Int,title:String,hint:String) {
        list.removeAllViews()
        if(empty) list.addView(EmptyState(host,palette,icon,singleIcon=true).apply {
            show(icon,title,hint)
            gravity=Gravity.CENTER
        },LayoutParams(-1,-2,1f))
    }

    protected fun card(path:String,remove:()->Unit,details:(()->Unit)?=null) {
        val name=path.substringAfterLast('/')
        val row=LinearLayout(host).apply {
            gravity=Gravity.CENTER_VERTICAL
            background=host.sheetShape(palette.settingsControl(),Ui.cardRadius)
            setPaddingRelative(dp(16),dp(12),dp(8),dp(12))
            if(details!=null) {
                pressFeedback(Ui.cardRadius)
                setOnClickListener { details() }
            }
        }
        row.addView(LinearLayout(host).apply {
            orientation=LinearLayout.VERTICAL
            addView(label(name,palette.color(R.color.text_secondary),Ui.body))
            if(path!=name) addView(label(path,muted,Ui.caption).apply {
                setPaddingRelative(0,dp(4),dp(8),0)
            })
        },LayoutParams(0,-2,1f))
        val danger=if(palette.light) 0xffa84343.toInt() else 0xffe79991.toInt()
        row.addView(host.iconButton(R.drawable.folder_remove,"Remove $path",danger,remove),LayoutParams(dp(48),dp(48)))
        list.addView(row,LayoutParams(-1,-2).apply { bottomMargin=dp(8) })
    }
}
