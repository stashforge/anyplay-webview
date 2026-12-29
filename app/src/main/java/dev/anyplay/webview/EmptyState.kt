package dev.anyplay.webview

import android.content.Context
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** Centred placeholder with a muted illustration and a small accent glyph. */
internal class EmptyState(ctx: Context, palette: Appearance, icon: Int, singleIcon:Boolean=false) : LinearLayout(ctx) {
    private val badge = ImageView(ctx).apply {
        background = ctx.sheetShape(palette.settingsBackground(),20)
        setColorFilter(palette.color(R.color.accent))
        val inset = ctx.px(4)
        setPadding(inset,inset,inset,inset)
    }
    private fun label(size: Float, weight: Int, ink: Int) = TextView(context).apply {
        gravity = Gravity.CENTER
        textSize = size
        useSettingsFont(weight)
        setTextColor(ink)
    }
    private val title = label(18f,500,palette.color(R.color.text_primary))
    private val hint = label(SettingsUi.support,400,palette.settingsMuted())
    private var showing = false

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        visibility = GONE
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
        setPadding(ctx.px(12),ctx.px(16),ctx.px(12),ctx.px(24))
        addView(FrameLayout(ctx).apply {
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            if(singleIcon) {
                background=ctx.sheetShape(palette.settingsControl(),48)
                badge.background=null
                badge.setColorFilter(palette.settingsMuted())
                addView(badge,FrameLayout.LayoutParams(ctx.px(56),ctx.px(56),Gravity.CENTER))
            } else {
                addView(ImageView(ctx).apply {
                    setImageResource(icon)
                    setColorFilter(palette.settingsMuted())
                    alpha = .65f
                },FrameLayout.LayoutParams(ctx.px(64),ctx.px(64)))
                addView(badge,FrameLayout.LayoutParams(ctx.px(36),ctx.px(36),Gravity.BOTTOM or Gravity.END))
            }
        },LayoutParams(ctx.px(if(singleIcon) 88 else 72),ctx.px(if(singleIcon) 88 else 72)))
        addView(title,LayoutParams(-1,-2).apply { topMargin = ctx.px(14) })
        addView(hint,LayoutParams(-1,-2).apply { topMargin = ctx.px(4) })
    }

    fun show(symbol: Int, heading: String, description: String) {
        badge.setImageResource(symbol)
        title.text = heading
        hint.text = description
        if (showing) return
        showing = true
        animate().cancel()
        visibility = VISIBLE
        alpha = 1f
    }

    fun hide(animateExit: Boolean) {
        if (!showing && animateExit) return
        showing = false
        animate().cancel()
        if (animateExit && isLaidOut && context.motionStyle() != "Off") {
            animate().alpha(0f).setDuration(180L).withEndAction { visibility = GONE }.start()
        } else visibility = GONE
    }
}
