package dev.anyplay.webview

import android.app.Activity
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/** One dock for the library, the navigation rail and the scaled theme preview. */
internal class HomeDock(private val host:Activity, private val palette:Appearance, private val rail:Boolean) {
    private fun dp(value:Int)=host.px(value)
    private val accent=palette.color(R.color.accent)
    val nav = LinearLayout(host).apply {
        if (rail) orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        setBackgroundColor(if (rail) palette.settingsBackground() else palette.color(R.color.navigation_surface))
        setPadding(dp(12),dp(8),dp(12),dp(8))
    }
    private fun tab(label: String, icon: Int) = host.dockItem(label,icon,rail).apply {
        nav.addView(this, if (rail) LinearLayout.LayoutParams(dp(56),dp(68)) else LinearLayout.LayoutParams(0,dp(Ui.dock-16),1f))
    }
    private val videosTab = tab("Videos", R.drawable.ic_tab_video_library)
    val shortsTab = tab("Shorts", R.drawable.ic_shorts)
    val tabs = listOf(videosTab,tab("Connections", R.drawable.ic_tab_link),
        tab("Settings", R.drawable.ic_tab_settings),shortsTab)
    private val tabIcons = listOf(R.drawable.ic_tab_video_library, R.drawable.ic_tab_link, R.drawable.ic_tab_settings,R.drawable.ic_shorts)
    private val activeIcons = listOf(R.drawable.ic_tab_video_library_active, R.drawable.ic_tab_link_active,
        R.drawable.ic_tab_settings_active,R.drawable.ic_shorts)
    fun syncShorts() {
        shortsTab.visibility=if(host.getSharedPreferences("library",0).getBoolean("shorts",true)) View.VISIBLE else View.GONE
    }

    fun mount(root:LinearLayout,pages:View,trial:View?=null) {
        syncShorts()
        val content=if(trial==null) pages else LinearLayout(host).apply {
            orientation=LinearLayout.VERTICAL
            addView(pages,LinearLayout.LayoutParams(-1,0,1f))
            addView(trial,LinearLayout.LayoutParams(-1,-2).apply {
                setMargins(dp(12),dp(4),dp(12),dp(8))
            })
        }
        root.addView(content,if(rail) LinearLayout.LayoutParams(0,-1,1f) else LinearLayout.LayoutParams(-1,0,1f))
        if(rail) root.addView(nav,0,LinearLayout.LayoutParams(dp(80),-1)) else root.addView(nav)
    }

    fun select(index:Int) {
        tabs.forEachIndexed { i, tab ->
            val active = index == i
            tab.isSelected = active
            val glyph = tab.getChildAt(0) as android.widget.ImageView
            glyph.setImageResource(if (active) activeIcons[i] else tabIcons[i])
            glyph.background = if (active) GradientDrawable().apply {
                cornerRadius = dp(if (rail) 28 else 22).toFloat()
                setColor(palette.color(R.color.navigation_selected))
            } else null
            val color = if (active) accent else palette.color(R.color.navigation_muted)
            (tab.getChildAt(1) as TextView).setTextColor(color)
            glyph.setColorFilter(color)
        }
    }
}
