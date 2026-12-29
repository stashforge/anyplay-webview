package dev.anyplay.webview.player

import android.graphics.Color
import android.view.*
import android.widget.*
import dev.anyplay.webview.px
import kotlin.math.abs

/** Controls belong to the undimmed preview, leaving the whole panel for editing. */
internal class SubtitlePreview(private val area: PlaybackTouchLayer, private val buttons: View,
                               private val menu: MenuPlayback, accent: Int, private val time: (Double) -> String) {
    private val context = area.context
    private val footer = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(context.px(16),0,context.px(16),0)
    }
    private fun clock() = TextView(context).apply {
        setTextColor(Color.WHITE)
        setShadowLayer(4f,0f,1f,Color.BLACK)
        textSize = 12f
        fontFeatureSettings = "tnum"
    }
    private val elapsed = clock()
    private val total = clock()
    private val timeline = PlaybackTimeline(context,TimelineClock(),accent,true)
    private var target: Double? = null
    private var paused = true
    private val hide = Runnable {
        if (!paused && target==null) {
            buttons.visibility = View.INVISIBLE
            footer.visibility = View.INVISIBLE
        }
    }
    fun changed(value: Boolean) {
        paused = value
        buttons.visibility = View.VISIBLE
        footer.visibility = View.VISIBLE
        area.removeCallbacks(hide)
        if (!paused) area.postDelayed(hide,1800)
    }
    private fun toggleControls() {
        val visible = buttons.visibility == View.VISIBLE || footer.visibility == View.VISIBLE
        area.removeCallbacks(hide)
        if (visible) {
            buttons.visibility = View.INVISIBLE
            footer.visibility = View.INVISIBLE
        } else {
            buttons.visibility = View.VISIBLE
            footer.visibility = View.VISIBLE
            if (!paused && target == null) area.postDelayed(hide, 1800)
        }
    }
    private fun drawTime() {
        val duration = menu.duration
        val position = target ?: menu.position
        timeline.isEnabled = duration>0
        if (duration>0) timeline.progress = (position/duration*timeline.max).toInt()
        elapsed.text = time(position)
        total.text = time(duration)
    }
    private fun scrub(next: Double?,end: Boolean) {
        target = next
        changed(paused)
        drawTime()
        if (end) {
            next?.let(menu::seekTo)
            target = null
        }
    }
    private val refresh = object : Runnable {
        override fun run() {
            if (footer.isShown && target==null) drawTime()
            area.postDelayed(this,250)
        }
    }
    init {
        footer.addView(elapsed)
        footer.addView(timeline,LinearLayout.LayoutParams(0,-1,1f))
        footer.addView(total)
        area.addView(footer,FrameLayout.LayoutParams(-1,context.px(48),Gravity.BOTTOM))
        area.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) { area.post(refresh) }
            override fun onViewDetachedFromWindow(v: View) {
                area.removeCallbacks(refresh)
                area.removeCallbacks(hide)
            }
        })
        timeline.touchSeek = { fraction,end -> scrub(fraction?.times(menu.duration),end) }
        timeline.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar,value: Int,user: Boolean) {
                if (user) menu.seekTo(menu.duration*value/bar.max)
            }
            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })
        val slop = ViewConfiguration.get(context).scaledTouchSlop
        var start = 0f
        var y = 0f
        var origin = 0.0
        area.primaryAction = ::toggleControls
        area.setOnTouchListener { view,event ->
            val dx = event.x-start
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { start = event.x; y = event.y; origin = menu.position }
                MotionEvent.ACTION_MOVE -> if (target!=null || abs(dx)>maxOf(slop.toFloat(),abs(event.y-y)))
                    scrub(swipeTarget(origin,dx.toDouble(),menu.duration),false)
                MotionEvent.ACTION_UP -> if (target!=null) scrub(target,true)
                    else if (abs(event.y-y)<slop) view.performClick()
                MotionEvent.ACTION_CANCEL -> scrub(null,true)
            }
            true
        }
    }
}
