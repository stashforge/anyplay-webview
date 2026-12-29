package dev.anyplay.webview.player

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import dev.anyplay.webview.pressFeedback
import dev.anyplay.webview.transportFeedback
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.*
import dev.anyplay.webview.R
import dev.anyplay.webview.Ui
import dev.anyplay.webview.motionStyle
import kotlin.math.roundToInt

/** Fullscreen foreground. All transport actions remain owned by PlayerActivity. */
internal class PlayerChrome(context: Context) : FrameLayout(context) {
    private val config = PlayerLayout(context.getSharedPreferences("library",0))
    private val palette = dev.anyplay.webview.Appearance(context,player = true)
    private val accent = palette.color(R.color.player_accent)
    private val white = context.getColor(R.color.player_text)
    private fun dp(n: Int) = (n * resources.displayMetrics.density).roundToInt()
    private fun text(size: Float) = TextView(context).apply {
        textSize = size
        setTextColor(white)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        gravity = Gravity.CENTER_VERTICAL
    }
    private fun panel() = GradientDrawable().apply {
        cornerRadius = dp(48).toFloat()
        setColor(palette.color(R.color.player_panel))
    }
    private fun icon(parent: LinearLayout, res: Int, label: String, size: Int = 48, glyph: Int = 24) =
        ImageButton(context).apply {
            val pad = dp((size - glyph)/2)
            setPadding(pad,pad,pad,pad)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageResource(res)
            setColorFilter(white)
            contentDescription = label
            background = null
            pressFeedback(48)
            parent.addView(this, LinearLayout.LayoutParams(dp(size), dp(size)))
        }
    private val shade = View(context).apply {
        background = playbackShade(context)
    }.also { addView(it,LayoutParams(-1,-1)) }
    private val header = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(16),dp(12),dp(16),0)
    }.also { addView(it, LayoutParams(-1,-2,Gravity.TOP)) }
    private val titleRow = LinearLayout(context).also {
        header.addView(it, LinearLayout.LayoutParams(0, -2, 1f))
    }
    val back = icon(titleRow, R.drawable.ic_material_round_arrow_back, context.getString(R.string.close_player))
    val heading = text(16f)
    private val episode = text(13f).apply {
        typeface = Typeface.DEFAULT
        alpha = .84f
        visibility = GONE
    }
    val queue = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(48)
        setPadding(dp(8),0,dp(8),0)
        pressFeedback(16)
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(heading)
            addView(episode)
        },LinearLayout.LayoutParams(0,-2,1f))
    }.also { titleRow.addView(it,LinearLayout.LayoutParams(-2,-2)) }

    private var lastTitle:String? = null
    private var lastMenu:MenuItems? = null
    fun showTitle(title:String, menu:MenuItems) {
        if (lastTitle == title && lastMenu === menu) return
        lastTitle = title
        lastMenu = menu
        val label = menu.labels.getOrNull(menu.current).orEmpty()
        val name = menu.titles.getOrNull(menu.current).orEmpty()
        val show = if (label.isBlank()) title else title.substringBeforeLast(" · EP ",title)
        val detail = label.replaceFirst(Regex("""(?i)^EP\s+"""),"Episode ") +
            if (name.isBlank() || name == label) "" else ": $name"
        if (heading.text != show) heading.text = show
        if (episode.text != detail) episode.text = detail
        episode.visibility = if (detail.isBlank()) GONE else VISIBLE
        queue.contentDescription = listOf(show,detail,"Now playing").filter { it.isNotBlank() }.joinToString(", ")
    }
    private val actions = LinearLayout(context).also {
        header.addView(it, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.END })
    }
    val quality = text(13f).apply {
        typeface = Typeface.DEFAULT
        gravity = Gravity.CENTER
        minimumWidth = dp(48)
        setPadding(dp(10),0,dp(10),0)
        pressFeedback(24)
        visibility = GONE
    }.also { actions.addView(it,LinearLayout.LayoutParams(-2,dp(48))) }
    fun showQuality(label:String?) {
        quality.visibility = if (label == null) GONE else VISIBLE
        if (label != null && quality.text != label) {
            quality.text = label
            quality.contentDescription = "Qualities · $label"
        }
    }
    val decoder = text(13f).apply {
        typeface = Typeface.DEFAULT
        setText(R.string.hw)
        gravity = Gravity.CENTER_VERTICAL
        ellipsize = null
        includeFontPadding = false
        setSingleLine(false)
        maxLines = 1
        minimumWidth = dp(48)
        gravity = Gravity.CENTER
        setPadding(dp(10),0,dp(10),0)
        contentDescription = "Select decoders"
        pressFeedback(24)
    }.also { actions.addView(it, LinearLayout.LayoutParams(-2,dp(48))) }
    val audio = icon(actions,R.drawable.ic_material_round_music_note,"Audio")
    val subs = icon(actions,R.drawable.ic_material_round_subtitles,"Subtitles")

    val options = icon(actions,R.drawable.ic_more,"Player options")
    private var cutout: android.view.DisplayCutout? = null
    fun setCutout(value: android.view.DisplayCutout?) {
        cutout = value
        clipToPadding = false
        setPadding(0,value?.safeInsetTop ?: 0,0,value?.safeInsetBottom ?: 0)
        requestLayout()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
        transport.translationX = (paddingRight - paddingLeft) / 2f
        transport.translationY = (paddingBottom - paddingTop) / 2f
        actions.measure(MeasureSpec.UNSPECIFIED,MeasureSpec.UNSPECIFIED)
        val stacked = width < actions.measuredWidth + dp(256)
        if (stacked != (header.orientation == LinearLayout.VERTICAL)) {
            header.orientation = if (stacked) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            (titleRow.layoutParams as LinearLayout.LayoutParams).apply {
                this.width = if (stacked) -1 else 0
                weight = if (stacked) 0f else 1f
            }
            actions.setPadding(0, if (stacked) dp(8) else 0, 0, 0)
        }
        val height = MeasureSpec.getSize(heightMeasureSpec)
        val bounds = cutout?.boundingRects.orEmpty()
        fun inset(row: View, top: Int, bottom: Int) {
            val hits = bounds.filter { it.top < bottom && it.bottom > top }
            val left = if (hits.any { it.left <= 0 }) cutout?.safeInsetLeft ?: 0 else 0
            val right = if (hits.any { it.right >= width }) cutout?.safeInsetRight ?: 0 else 0
            row.setPadding(left+dp(16),row.paddingTop,right+dp(16),row.paddingBottom)
        }
        inset(header,paddingTop,paddingTop+dp(if (stacked) 116 else 60))
        inset(footer,height-paddingBottom-dp(128),height-paddingBottom)
        arrangeTools(width-footer.paddingLeft-footer.paddingRight,width>height)
        (unlock.layoutParams as LayoutParams).marginStart = header.paddingStart
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed,left,top,right,bottom)
        // Only the controls are inset, so the shade reaches behind the cutout.
        shade.layout(0,0,width,height)
        trialBar?.let { it.offsetTopAndBottom(header.bottom-it.top) }
        syncSkip()
        if (changed) onCoverageChange?.invoke()
    }

    var onCoverageChange: (() -> Unit)? = null
    var hiding = false
        private set
    fun reveal(show: Boolean) {
        if (show == (isShown && !hiding)) return
        animate().cancel()
        hiding = !show
        if (show && !isShown) {
            alpha = 0f
            visibility = VISIBLE
        }
        if (show && skipAvailable) {
            skip.visibility = VISIBLE
            syncSkip()
        }
        onCoverageChange?.invoke()
        animate().setUpdateListener {
            footer.translationY = dp(24)*(1f-alpha)
            syncSkip()
        }.alpha(if (show) 1f else 0f).setInterpolator(Ui.subtitleEase)
            .setDuration(if (context.motionStyle()=="Off") 0L else Ui.subtitleMotion)
            .withEndAction { if (hiding) { visibility = INVISIBLE; if (!independent) skip.visibility = GONE } }.start()
    }
    fun footerHeight() = height-footer.top
    fun coveredHeight() = if (hiding || !isShown || locked || !isLaidOut) 0 else footerHeight()
    // The initial hint is a sibling so it can remain stationary while chrome fades in.
    val skip = TextView(context).apply {
        visibility = GONE
        gravity = Gravity.CENTER
        textSize = 14f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        includeFontPadding = false
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        setTextColor(dev.anyplay.webview.ThemeContrast.onColor(accent))
        background = android.graphics.drawable.InsetDrawable(GradientDrawable().apply {
            setColor(accent)
            cornerRadius = dp(20).toFloat()
        },0,dp(4),0,dp(4))
        setPadding(dp(24),0,dp(24),0)
        pressFeedback(24,verticalInset=dp(4))
        layoutParams = LayoutParams(-2,dp(48),Gravity.END or Gravity.BOTTOM)
    }
    private var independent = false
    private var skipAvailable = false
    private val skipWidth get() = if (skip.visibility == VISIBLE) skip.width else 0
    private fun skipEnd() = footer.paddingEnd + if (endClock.parent == info) endClock.width + dp(8) else 0
    fun showSkip(label:String?, hint:Boolean) {
        skipAvailable = label != null
        independent = hint
        if (label != null && skip.text != label) skip.text = label
        skip.visibility = if (label != null && (hint || visibility == VISIBLE)) VISIBLE else GONE
        syncSkip()
    }
    private fun syncSkip() {
        if (skip.visibility != VISIBLE || width == 0) return
        skip.isEnabled = independent || !hiding
        val params = skip.layoutParams as LayoutParams
        val side = skipEnd()
        val bottom = height - footer.top - (if (info.visibility == GONE) 0 else info.top + info.height/2) - dp(24)
        val room = width-side-footer.paddingStart-(if (info.visibility == GONE) 0 else clock.width+dp(8))
        val limit = room.coerceIn(dp(80),dp(180))
        val inset = minOf(dp(24), ((limit - skip.paint.measureText(skip.text.toString()).toInt()) / 2).coerceAtLeast(dp(6)))
        if (skip.paddingLeft != inset) skip.setPadding(inset,0,inset,0)
        if (skip.maxWidth != limit) skip.maxWidth = limit
        if (params.bottomMargin != bottom || params.marginEnd != side) {
            params.bottomMargin = bottom
            params.marginEnd = side
            skip.layoutParams = params
        }
        skip.alpha = if (independent) 1f else alpha
        skip.translationY = if (independent) 0f else footer.translationY
    }
    fun subtitleSpace(): Int {
        if (info.visibility==GONE) return Int.MAX_VALUE
        val edge = maxOf(clock.width+footer.paddingStart,if (skipWidth > 0) skipEnd()+skipWidth else endClock.width+footer.paddingEnd)
        return (width-2*(edge+dp(12))).coerceAtLeast(0)
    }
    fun timelineCoverage() = height-footer.top-timelineRow.top-timelineRow.height/2+dp(10)
    override fun onVisibilityChanged(changedView: View,visibility: Int) {
        super.onVisibilityChanged(changedView,visibility)
        if (changedView===this) {
            if (visibility!=VISIBLE) {
                hiding = false
                animate().cancel()
                alpha = 1f
            }
            onCoverageChange?.invoke()
        }
    }

    private val transport = LinearLayout(context).apply { gravity = Gravity.CENTER }
        .also { addView(it, LayoutParams(-2,-2,Gravity.CENTER)) }
    val previous = icon(transport,R.drawable.ic_material_round_skip_previous,"Previous",56,32)
    val playDiameterDp = 72
    val toggle = icon(transport,R.drawable.ic_material_round_play_arrow,"Play",playDiameterDp,48).apply {
        (layoutParams as LinearLayout.LayoutParams).setMargins(dp(32),0,dp(32),0)
    }
    val next = icon(transport,R.drawable.ic_material_round_skip_next,"Next",56,32)

    private val glyph = TransportGlyph(toggle)
    init {
        listOf(previous,toggle,next).forEach { it.transportFeedback() }
        listOf(previous,next).forEach { button ->
            val shadow = button.drawable.constantState?.newDrawable(resources)?.mutate() ?: return@forEach
            button.clearColorFilter()
            shadow.setTint(0x60000000)
            button.drawable.setTint(white)
            button.setImageDrawable(android.graphics.drawable.LayerDrawable(arrayOf(shadow,button.drawable)).apply {
                setLayerInset(0,0,dp(1),0,0)
                setLayerInset(1,0,0,0,dp(1))
            })
        }
    }

    private val footer = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        clipChildren = false
        clipToPadding = false
        setPadding(dp(16),0,dp(16),dp(8))
    }.also { addView(it,LayoutParams(-1,-2,Gravity.BOTTOM)) }
    private val info = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        clipChildren = false
        clipToPadding = false
    }.also { footer.addView(it,LinearLayout.LayoutParams(-1,dp(40))) }
    private fun timestamp() = text(13.5f).apply {
        typeface = Typeface.DEFAULT
        background = panel()
        fontFeatureSettings = "tnum"
        includeFontPadding = false
        setPadding(dp(12),0,dp(12),0)
        pressFeedback(24)
    }
    val clock = timestamp()
    private val endClock = timestamp().apply { setOnClickListener { clock.performClick() } }
    fun showTime(elapsed:String,end:String) {
        val start = if (config.timestamp=="Combined") "$elapsed / $end" else elapsed
        if (clock.text!=start) clock.text=start
        if (endClock.text!=end) endClock.text=end
    }
    private val tools = LinearLayout(context).apply {
        clipChildren = false
        clipToPadding = false
    }
    val chapters = icon(tools,R.drawable.ic_chapter_markers,"Chapters")
    private var hasChapters = false
    private val speedPill = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        background = android.graphics.drawable.InsetDrawable(panel(),0,dp(6),0,dp(6))
    }.also { tools.addView(it,LinearLayout.LayoutParams(-2,dp(48))) }
    val resetSpeed = icon(speedPill,R.drawable.ms_close,"Reset speed to 1×",48,18).apply {
        visibility = GONE
    }
    private val speedIcon = icon(speedPill,R.drawable.ic_speed,"Playback speed")
    init {
        speedIcon.setOnClickListener { speed.performClick() }
        speedIcon.setOnLongClickListener { speed.performLongClick() }
    }
    val speed = text(14f).apply {
        gravity = Gravity.CENTER_VERTICAL
        ellipsize = null
        includeFontPadding = false
        setSingleLine(false)
        maxLines = 1
        contentDescription = "Playback speed"
        minimumWidth=dp(48)
        gravity=Gravity.CENTER
        setPaddingRelative(dp(4),0,dp(14),0)
        pressFeedback(24)
    }.also { speedPill.addView(it,LinearLayout.LayoutParams(-2,-1)) }

    fun showSpeed(rate: Double) {
        val normal = rate == 1.0
        val value = if (normal) "" else "${rate}×"
        if (speed.text != value || normal != (speed.visibility == GONE)) {
            speed.text = value
            speed.visibility = if (normal) GONE else VISIBLE
            speedIcon.visibility = if (normal) VISIBLE else GONE
            speedPill.background = if (normal) null else android.graphics.drawable.InsetDrawable(panel(),0,dp(6),0,dp(6))
        }
        resetSpeed.visibility = if (rate == 1.0) GONE else VISIBLE
    }

    val rotate = icon(tools,R.drawable.ic_material_round_screen_rotation,"Rotate")
    private val timelineRow = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        .also { footer.addView(it,LinearLayout.LayoutParams(-1,dp(32))) }
    init { footer.addView(tools,LinearLayout.LayoutParams(-1,dp(48))) }
    val lock = icon(tools,R.drawable.ic_material_round_lock_open,"Lock controls")
    val fit = icon(tools,R.drawable.ic_material_round_fit_screen,"Video size")
    val pip = icon(tools,R.drawable.ic_material_round_picture_in_picture_alt,"Picture in picture")
    val headphones = icon(tools,R.drawable.ic_material_round_headset,"Play in background")
    val repeat = icon(tools,R.drawable.ic_material_round_repeat,"Repeat")
    val shuffle = icon(tools,R.drawable.ic_material_round_shuffle,"Shuffle")

    private val buttons = mapOf(PlayerTool.LOCK to lock,PlayerTool.SPEED to speedPill,
        PlayerTool.ROTATE to rotate,PlayerTool.AUDIO to headphones,PlayerTool.REPEAT to repeat,
        PlayerTool.SHUFFLE to shuffle,PlayerTool.CHAPTERS to chapters,PlayerTool.PIP to pip,PlayerTool.FIT to fit)
    private val spacer = Space(context)
    private var remote = false
    private var canShuffle = true
    private var pipEnabled = true
    private var audioEnabled = true
    var overflow = emptyList<PlayerTool>()
        private set
    fun configure(remote:Boolean,pip:Boolean,audio:Boolean,shuffle:Boolean) {
        canShuffle=shuffle
        this.remote=remote
        pipEnabled=pip
        audioEnabled=audio
        requestLayout()
    }
    fun invokeTool(tool:PlayerTool) {
        if(tool==PlayerTool.SPEED) speed.performLongClick() else buttons.getValue(tool).performClick()
    }
    init {
        tools.removeAllViews()
        for(tool in config.order) {
            if (tool==PlayerTool.DIVIDER) tools.addView(spacer,LinearLayout.LayoutParams(0,1,1f))
            else tools.addView(buttons.getValue(tool))
        }
    }
    private fun arrangeTools(room:Int,landscape:Boolean) {
        val split=config.split(landscape)
        spacer.visibility=if(split) VISIBLE else GONE
        tools.gravity=Gravity.CENTER_VERTICAL or (if(split) Gravity.START else Gravity.CENTER_HORIZONTAL)
        val available=config.order.filter {
            when(it) {
                PlayerTool.DIVIDER -> false
                PlayerTool.PIP -> pipEnabled
                PlayerTool.AUDIO -> audioEnabled
                PlayerTool.CHAPTERS -> hasChapters
                PlayerTool.REPEAT -> !remote
                PlayerTool.SHUFFLE -> !remote && canShuffle
                else -> true
            }
        }
        speedPill.measure(MeasureSpec.UNSPECIFIED,MeasureSpec.makeMeasureSpec(dp(48),MeasureSpec.EXACTLY))
        val extra = (speedPill.measuredWidth-dp(48)).coerceAtLeast(0)
        val plan = planTools(available,(room-extra)/dp(48),config.customOrder)
        overflow=plan.overflow
        val glyph = config.glyph((room/resources.displayMetrics.density).roundToInt(),landscape)
        // Normalize the painted bounds (16–22 units in a 24-unit viewport) without changing hit areas.
        fun sizeIcon(button:ImageButton) {
            val visual = when (button) {
                back,options -> glyph * 1.06f
                audio,headphones -> glyph * 1.06f
                rotate,pip -> glyph * .91f
                else -> glyph.toFloat()
            }
            val pad = ((dp(48) - visual * resources.displayMetrics.density)/2).roundToInt()
            button.setPadding(pad,pad,pad,pad)
        }
        for((tool,button) in buttons) {
            button.visibility=when {
                tool !in plan.visible -> GONE
                button===lock && (locked || changingLock) -> INVISIBLE
                else -> VISIBLE
            }
            if(button is ImageButton) sizeIcon(button)
        }
        for (button in listOf(back,audio,subs,options,speedIcon)) sizeIcon(button)
    }

    fun queueState(before: Boolean, after: Boolean, loop: Int, shuffled: Boolean) {
        previous.isEnabled = before
        previous.alpha = if (before) 1f else .38f
        next.isEnabled = after
        next.alpha = if (after) 1f else .38f
        repeat.setImageResource(if (loop == 1) R.drawable.ic_material_round_repeat_one else R.drawable.ic_material_round_repeat)
        repeat.setColorFilter(if (loop == 0) white else accent)
        repeat.contentDescription = listOf("Repeat off","Repeat one","Repeat all")[loop]
        shuffle.setColorFilter(if (shuffled) accent else white)
    }
    fun setChapterMarks(values: List<Float>, available: Boolean) {
        hasChapters = available
        requestLayout()
        timeline.marks = values
        timeline.invalidate()
    }

    val timelineClock = TimelineClock()

    val timeline = PlaybackTimeline(context,timelineClock,accent)
        .also { timelineRow.addView(it,LinearLayout.LayoutParams(0,-1,1f)) }

    init {
        if(config.timestamp=="Inline") {
            info.visibility=GONE
            timelineRow.addView(clock,0,LinearLayout.LayoutParams(-2,-1))
            timelineRow.addView(endClock,LinearLayout.LayoutParams(-2,-1))
        } else {
            info.addView(clock,LinearLayout.LayoutParams(-2,dp(36)))
            info.addView(Space(context),LinearLayout.LayoutParams(0,1,1f))
            if(config.timestamp!="Combined") info.addView(endClock,LinearLayout.LayoutParams(-2,dp(36)))
        }
    }

    var locked = false
        private set

    fun rotationMode(mode: RotationMode) {
        rotate.setImageResource(mode.icon)
        rotate.contentDescription = "Rotate · ${mode.label} · Hold for modes"
    }

    private val unlock = ImageButton(context).apply {
        background = panel()
        setImageResource(R.drawable.ic_material_round_lock)
        setColorFilter(white)
        contentDescription = context.getString(R.string.unlock_player)
        visibility = GONE
        setOnClickListener {
            if (locked) lock.performClick()
        }
    }.also { addView(it,LayoutParams(dp(48),dp(48),Gravity.TOP or Gravity.START).apply {
        topMargin = dp(12)
        marginStart = dp(16)
    }) }

    private var centerOccupied = false
    fun centerBusy(busy: Boolean) {
        centerOccupied = busy
        transport.visibility = if (busy || (locked && !changingLock)) INVISIBLE else VISIBLE
    }

    var changingLock = false
        private set

    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean =
        changingLock || super.dispatchTouchEvent(event)

    fun setControlLock(value: Boolean) {
        if (changingLock || value == locked) return
        changingLock = true
        locked = value
        onCoverageChange?.invoke()
        requestLayout()
        unlock.visibility = VISIBLE
        lock.visibility = INVISIBLE
        back.isPressed = false
        back.jumpDrawablesToCurrentState()
        val groups = listOfNotNull(shade,header,transport,footer,trialBar)
        groups.forEach { it.visibility = if (it === transport && centerOccupied) INVISIBLE else VISIBLE }
        // One timeline keeps the travelling button and all controls in sync across relayouts.
        fun render(t: Float) {
            val y = footer.top + tools.top + lock.top - unlock.top
            unlock.translationX = (footer.left+tools.left+lock.left-unlock.left)*(1f-t)
            unlock.translationY = y * (1f-t)
            unlock.scaleX = 1f + .12f * kotlin.math.sin(t * Math.PI).toFloat()
            unlock.scaleY = unlock.scaleX
            groups.forEach { it.alpha = (1f - t * 1.6f).coerceIn(0f,1f) }
        }
        render(if (value) 0f else 1f)
        android.animation.ValueAnimator.ofFloat(0f,1f).apply {
            duration = if (context.motionStyle() == "Off") 0L else Ui.page
            interpolator = android.view.animation.PathInterpolator(.32f,0f,.16f,1f)
            addUpdateListener {
                val t = it.animatedValue as Float
                render(if (value) t else 1f-t)
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    changingLock = false
                    if (locked) groups.forEach { it.visibility = INVISIBLE }
                    else {
                        unlock.visibility = GONE
                        lock.visibility = VISIBLE
                    }
                }
            })
            start()
        }
    }

    private val trialBar = (context as? android.app.Activity)?.let {
        dev.anyplay.webview.ThemeTrial.attachPlayer(it,this)
    }

    private var paused: Boolean? = null
    fun update(pausedNow: Boolean) {
        if (pausedNow != paused) {
            glyph.update(pausedNow,animate = paused != null)
            paused = pausedNow
            toggle.contentDescription = context.getString(if (pausedNow) R.string.play_video else R.string.pause_video)
        }
    }
}
