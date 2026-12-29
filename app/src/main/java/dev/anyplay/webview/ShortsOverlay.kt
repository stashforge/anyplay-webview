package dev.anyplay.webview

import android.animation.ValueAnimator
import android.app.Activity
import dev.anyplay.webview.player.PlaybackTimeline
import android.graphics.Color
import dev.anyplay.webview.player.playbackShade
import dev.anyplay.webview.player.TransportGlyph
import android.os.SystemClock
import android.text.TextUtils
import android.text.format.DateUtils
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.TransitionDrawable
import android.view.Gravity
import android.view.View
import android.widget.*
import dev.anyplay.webview.player.TimelineClock
import android.widget.LinearLayout.LayoutParams as LP

/** Fixed overlay above both the active video and the neighbouring preview. */
internal class ShortsOverlay(private val host: Activity, back: () -> Unit, more: () -> Unit,
    mute: () -> Unit, speed: () -> Unit, save: () -> Unit, share: () -> Unit,
    openFolder: () -> Unit, switchFeed: (Boolean) -> Unit, private val tracking: (Boolean) -> Unit,
    private val seek: (Double) -> Unit) : FrameLayout(host) {
    private val palette = Appearance(host,true)
    private val accent = palette.color(R.color.accent)
    private val secondary = 0xdfffffff.toInt()
    private val glass = (palette.color(R.color.player_menu) and 0xffffff) or 0x99000000.toInt()
    private fun dp(n: Int) = host.px(n)
    private fun column() = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
    private fun textView(size: Float, tint: Int = Color.WHITE) = TextView(host).apply {
        textSize = size
        setTextColor(tint)
        includeFontPadding = false
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        setShadowLayer(dp(3).toFloat(),0f,1f,0x99000000.toInt())
    }
    private fun circle(icon: Int,name: String,action: () -> Unit) =
        host.iconButton(icon,name,Color.WHITE,action).apply { background = host.sheetShape(glass,24) }

    private val top = LinearLayout(host)
    private val shade = View(host)
    private val tabs = FrameLayout(host)
    private val underline = View(host).apply { background = host.sheetShape(accent,2) }
    private val tabRow = LinearLayout(host)
    private val empty = textView(Ui.body).apply { gravity = Gravity.CENTER; maxLines = 4; visibility = GONE }
    private val cue = ImageView(host).apply {
        setPadding(dp(14),dp(14),dp(14),dp(14))
        setColorFilter(Color.WHITE)
        visibility = GONE
    }
    private var favouriteTab = false
    private var noClips = false
    private val motion get() = host.motionStyle() != "Off"
    private val folder = textView(Ui.caption)
    private val title = textView(Ui.body)
    private val info = textView(Ui.caption,secondary)
    private val metadata = column()
    private val sound = circle(ShortIcons.levels.last(),"Mute",mute)
    private val rate = textView(Ui.secondary).apply {
        gravity = Gravity.CENTER
        typeface = compactTitleFace
        background = host.sheetShape(glass,24)
        pressFeedback(24)
        setOnClickListener { speed() }
    }
    private val heart = circle(ShortIcons.heart(false),"Favourite",save)
    private val send = circle(LibraryAction.SHARE.icon,"Share",share)
    private var lastLevel = -1
    private val rail = column()
    private val clock = TimelineClock()
    private val bar = PlaybackTimeline(host,clock,accent,compact = true)
    private var duration = 0.0
    private var lastSecond = -1L
    private var lengthText = ""
    private var countText = ""
    var scrubbing = false
        private set
    init {
        clipToPadding = false
        shade.background = playbackShade(host)
        addView(shade,LayoutParams(-1,-1))
        top.apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8),dp(12),dp(8),dp(40))
            addView(circle(R.drawable.ic_back,"Exit Shorts",back),LP(dp(48),dp(48)))
            for ((i,name) in listOf("All","Favourites").withIndex()) {
                tabRow.addView(textView(15f).apply {
                    text = name
                    typeface = compactTitleFace
                    gravity = Gravity.CENTER
                    setPadding(dp(12),0,dp(12),0)
                    minimumWidth = dp(56)
                    setOnClickListener { selectionPulse(); switchFeed(i == 1) }
                },LP(-2,dp(48)))
            }
            tabs.addView(tabRow,LayoutParams(-2,-1,Gravity.CENTER))
            tabs.addView(underline,LayoutParams(dp(26),dp(3),Gravity.BOTTOM or Gravity.START))
            tabs.addOnLayoutChangeListener { _,l,_,r,_,oldL,_,oldR,_ ->
                if (r-l != oldR-oldL) moveIndicator(false)
            }
            addView(tabs,LP(0,dp(48),1f))
            addView(circle(R.drawable.ic_more,"Shorts options",more),LP(dp(48),dp(48)))
        }
        addView(top,LayoutParams(-1,-2,Gravity.TOP))
        addView(empty,LayoutParams(-1,-2,Gravity.CENTER).apply { marginStart = dp(24); marginEnd = dp(24) })
        addView(cue,LayoutParams(dp(64),dp(64),Gravity.CENTER))
        folder.apply {
            setOnClickListener { selectionPulse(); openFolder() }
            minimumHeight = dp(48)
            pressFeedback(16,verticalInset = dp(8))
            gravity = Gravity.CENTER_VERTICAL
            background = InsetDrawable(host.sheetShape(0x42ffffff,16),0,dp(8),0,dp(8))
            setPadding(dp(10),dp(6),dp(10),dp(6))
            val icon = host.getDrawable(R.drawable.ic_material_folder_open)!!.mutate()
            icon.setTint(Color.WHITE)
            icon.setBounds(0,0,dp(14),dp(14))
            setCompoundDrawablesRelative(icon,null,null,null)
            compoundDrawablePadding = dp(6)
            ellipsize = TextUtils.TruncateAt.START
        }
        metadata.addView(folder,LP(-2,-2))
        title.typeface = largeHeaderFace
        title.maxLines = 2
        metadata.addView(title,LP(-1,-2).apply { topMargin = dp(2) })
        metadata.addView(info,LP(-1,-2).apply { topMargin = dp(8) })
        addView(metadata,LayoutParams(-1,-2,Gravity.BOTTOM).apply {
            marginStart = dp(16); marginEnd = dp(80); bottomMargin = dp(60)
        })
        fun tool(button: View,label: String) {
            rail.addView(column().apply {
                gravity = Gravity.CENTER
                button.background = InsetDrawable(host.sheetShape(glass,22),dp(2))
                addView(button,LP(dp(48),dp(48)))
                addView(textView(Ui.caption).apply { text = label; gravity = Gravity.CENTER },LP(-1,-2).apply { topMargin = dp(4) })
            },LP(dp(76),dp(76)))
        }
        tool(heart,"Favourite")
        tool(send,"Share")
        tool(sound,"Sound")
        tool(rate,"Speed")
        addView(rail,LayoutParams(-2,-2,Gravity.END or Gravity.BOTTOM).apply { bottomMargin = dp(124) })
        bar.apply {
            contentDescription = "Seek Short"
            setPadding(dp(16),0,dp(16),0)
            touchSeek = { fraction, finished ->
                if (!scrubbing) {
                    scrubbing = true
                    tracking(true)
                    freeze()
                }
                if (fraction != null) {
                    progress = (max*fraction).toInt()
                    display(duration*fraction)
                }
                if (finished) {
                    if (fraction != null) seek(duration*fraction)
                    scrubbing = false
                    tracking(false)
                }
            }
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onStartTrackingTouch(view: SeekBar) = Unit
                override fun onStopTrackingTouch(view: SeekBar) = Unit
                override fun onProgressChanged(view: SeekBar,value: Int,fromUser: Boolean) {
                    if (fromUser && !scrubbing) seek(duration*value/view.max)
                }
            })
        }
        addView(bar,LayoutParams(-1,dp(48),Gravity.BOTTOM).apply { bottomMargin = dp(4) })
    }

    override fun onLayout(changed: Boolean,l: Int,t: Int,r: Int,b: Int) {
        super.onLayout(changed,l,t,r,b)
        shade.layout(0,0,width,height)
    }

    override fun onMeasure(widthMeasureSpec: Int,heightMeasureSpec: Int) {
        val availableHeight = MeasureSpec.getSize(heightMeasureSpec)-paddingTop-paddingBottom
        val availableWidth = MeasureSpec.getSize(widthMeasureSpec)-paddingLeft-paddingRight
        val compact = availableHeight < dp(520)
        val wide = compact && availableWidth >= dp(480)
        rail.orientation = if (compact) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        (rail.layoutParams as LayoutParams).apply {
            bottomMargin = dp(if (wide) 56 else if (compact) 132 else 92)
            gravity = Gravity.BOTTOM or if (compact && !wide) Gravity.CENTER_HORIZONTAL else Gravity.END
        }
        (metadata.layoutParams as LayoutParams).marginEnd = dp(when {
            wide -> 312
            compact -> 16
            else -> 92
        })
        folder.visibility = if (compact && !wide) GONE else VISIBLE
        val lines = if (compact) 1 else 2
        if (title.maxLines != lines) title.maxLines = lines
        super.onMeasure(widthMeasureSpec,heightMeasureSpec)
    }

    fun bind(entry: LibraryEntry,index: Int,count: Int) {
        scrubbing = false
        bar.progress = 0
        bar.isEnabled = entry.duration > 0
        clock.sample(0.0,0.0,0.0,SystemClock.uptimeMillis())
        countText = "${index+1} of $count"
        title.text = shortTitle(entry.name,extension=false)
        folder.text = entry.path.substringAfter('/',entry.path)
        duration = entry.duration / 1000.0
        lengthText = DateUtils.formatElapsedTime(entry.duration/1000)
        lastSecond = -1
        display(0.0)
    }

    private fun display(time: Double) {
        if (lastSecond == time.toLong()) return
        lastSecond = time.toLong()
        info.text = host.getString(R.string.shorts_time,DateUtils.formatElapsedTime(lastSecond),lengthText,countText)
    }
    fun sample(time: Double,length: Double,speed: Double) {
        if (scrubbing) return
        duration = length
        bar.isEnabled = true
        display(time)
        clock.sample(time,length,speed,SystemClock.uptimeMillis())
        bar.progress = (time / length * bar.max).toInt()
        bar.invalidate()
    }
    fun freeze() {
        val now = SystemClock.uptimeMillis()
        clock.sample(clock.position(now),duration,0.0,now)
    }
    fun showSpeed(speed: Double) {
        rate.text = host.getString(R.string.shorts_speed,java.text.NumberFormat.getInstance().format(speed))
        rate.contentDescription = "Playback speed, ${rate.text}"
    }
    private fun moveIndicator(animate: Boolean, after: () -> Unit = {}) {
        val target = tabRow.getChildAt(if (favouriteTab) 1 else 0)
        val x = tabRow.left + target.left + (target.width-underline.width)/2f - underline.left
        underline.animate().cancel()
        if (animate && motion && underline.isLaidOut) {
            underline.animate().translationX(x).setDuration(Ui.quick).setInterpolator(Ui.ease).start()
            // A geometry change may cancel the animator. Never lose the pending feed change.
            postDelayed(after,Ui.quick)
        } else {
            underline.translationX = x
            after()
        }
    }

    fun selectTab(saved: Boolean, after: () -> Unit) {
        val changed = favouriteTab != saved
        favouriteTab = saved
        for (i in 0..1) (tabRow.getChildAt(i) as TextView).apply {
            isSelected = saved == (i == 1)
            setTextColor(if (isSelected) Color.WHITE else 0xb3ffffff.toInt())
        }
        moveIndicator(changed,after)
    }

    fun feed(saved: Boolean, isEmpty: Boolean) {
        noClips = isEmpty
        if (saved != favouriteTab || !isLaidOut) selectTab(saved) {}
        empty.text = if (saved) "No favourites yet\n\nTap the heart or double-tap a Short to save it."
            else "No unwatched Shorts\n\nChange Hide watched videos in Shorts settings."
        empty.visibility = if (isEmpty) VISIBLE else GONE
    }

    fun volume(muted: Boolean, percent: Int) {
        val level = volumeLevel(muted,percent)
        sound.contentDescription = if (muted) "Unmute" else "Mute, volume $percent%"
        if (lastLevel == level) return
        val icon = host.getDrawable(ShortIcons.levels[level])
        if (lastLevel >= 0 && motion) {
            val fade = TransitionDrawable(arrayOf(host.getDrawable(ShortIcons.levels[lastLevel]),icon))
            fade.isCrossFadeEnabled = true
            sound.setImageDrawable(fade)
            fade.startTransition(140)
        } else sound.setImageDrawable(icon)
        lastLevel = level
        sound.tooltipText = if (muted) "Unmute" else "Mute"
    }

    fun favourite(on: Boolean, animate: Boolean = false) {
        heart.isSelected = on
        heart.contentDescription = if (on) "Remove from favourites" else "Add to favourites"
        heart.tooltipText = heart.contentDescription
        heart.setImageResource(ShortIcons.heart(on))
        heart.setColorFilter(if (on) accent else Color.WHITE)
        heart.animate().cancel()
        heart.scaleX = 1f
        heart.scaleY = 1f
        if (animate && motion) {
            heart.scaleX = .72f
            heart.scaleY = .72f
            heart.animate().scaleX(1f).scaleY(1f).setDuration(280)
                .setInterpolator(android.view.animation.OvershootInterpolator(2f)).start()
        }
    }

    // Keep visibility independent of ViewPropertyAnimator (also used for cue scale).
    // Cancelled hides must never finish over a newer reveal.
    private val fades = mutableMapOf<View, ValueAnimator>()
    private fun View.fade(show: Boolean, shift: Int = 0) {
        fades.remove(this)?.cancel()
        val offset = dp(shift).toFloat()
        val target = if (show) 1f else 0f
        val start = if (visibility == VISIBLE) alpha else 0f
        fun render(fraction: Float) {
            alpha = fraction
            translationY = offset * (1f - fraction)
        }
        if (!motion || !isLaidOut || start == target) {
            render(target)
            visibility = if (show) VISIBLE else INVISIBLE
            return
        }
        visibility = VISIBLE
        render(start)
        val fade = ValueAnimator.ofFloat(start,target)
        fades[this] = fade
        fade.duration = if (show) Ui.quick else Ui.change
        fade.interpolator = Ui.ease
        fade.addUpdateListener { render(it.animatedValue as Float) }
        fade.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) {
                if (fades[this@fade] !== animation) return
                fades.remove(this@fade)
                render(target)
                visibility = if (show) VISIBLE else INVISIBLE
            }
        })
        fade.start()
    }

    private val resetCue = Runnable { cue.fade(false) }
    fun controls(show: Boolean, paused: Boolean, mode: String) {
        val minimal = !show && mode == "Minimal" && !paused
        top.fade(show || noClips,-8)
        metadata.fade(show && !noClips,8)
        shade.fade(show && !noClips)
        rail.fade((show || minimal) && !noClips)
        bar.fade((show || minimal) && !noClips,6)
        bar.minimal = minimal
        if (show && paused && !noClips) transport(true) else hideCue()
    }

    fun hideForSwipe() {
        listOf(top,metadata,shade,rail,bar).forEach { it.fade(false) }
        hideCue()
    }

    private val glyph = TransportGlyph(cue)
    fun transport(paused: Boolean) {
        cue.removeCallbacks(resetCue)
        if (cue.drawable !== glyph) cue.setImageDrawable(glyph)
        if (cue.visibility != VISIBLE || cue.alpha == 0f) glyph.update(!paused,false)
        cue.fade(true)
        glyph.update(paused,true)
        if (!paused) cue.postDelayed(resetCue,340)
    }

    fun flash(icon: Int) {
        cue.removeCallbacks(resetCue)
        cue.setImageResource(icon)
        cue.fade(true)
        cue.postDelayed(resetCue,300)
    }

    fun hideCue() {
        cue.removeCallbacks(resetCue)
        cue.fade(false)
    }
}
