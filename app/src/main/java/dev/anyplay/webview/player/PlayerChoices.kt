package dev.anyplay.webview.player

import android.app.Activity
import dev.anyplay.webview.SettingsGroup
import dev.anyplay.webview.iconButton
import dev.anyplay.webview.motionStyle
import android.text.Spanned
import android.text.SpannableString
import android.text.style.*
import dev.anyplay.webview.blendColor
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.GradientDrawable
import dev.anyplay.webview.settingsSlider
import dev.anyplay.webview.libraryDialog
import dev.anyplay.webview.SliderReadout
import android.view.*
import android.widget.*
import dev.anyplay.webview.Appearance
import dev.anyplay.webview.R
import dev.anyplay.webview.Ui
import dev.anyplay.webview.pressFeedback
import java.util.Locale
import kotlin.math.roundToInt

internal class PlayerChoices(private val activity: Activity, title: String, wideRows: Boolean = false,
                             val palette: Appearance = dev.anyplay.webview.menuAppearance(activity)) :
    PlayerPanel(activity,title,wideRows,palette.color(R.color.player_menu),palette.color(R.color.player_option_text)) {
    val accent = palette.color(R.color.player_accent)
    val ink = palette.color(R.color.player_option_text)
    val tint = palette.color(R.color.player_selection)
    fun rounded(fill: Int, radius: Int = 28, outline: Boolean = false) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radius).toFloat()
        if (outline) setStroke(dp(1),palette.color(R.color.navigation_muted))
    }
    private val stateTint = ColorStateList(
        arrayOf(intArrayOf(android.R.attr.state_checked),intArrayOf()),intArrayOf(accent,ink))
    private fun compactPill(fill: Int,outline: Boolean = false) =
        InsetDrawable(rounded(fill,20,outline),0,dp(4),0,dp(4))

    fun connectedTabs(labels: List<String>, initial: Int = 0, onPick: (Int) -> Unit = {}, content: (Int) -> Unit) {
        val saved = IntArray(labels.size) { -1 }
        var selected = -1
        lateinit var tabs: PanelTabs
        fun select(index: Int) {
            if (index == selected) return
            if (selected >= 0) saved[selected] = scroll.scrollY
            selected = index
            tabs.select(index)
            rows.removeAllViews()
            scroll.scrollTo(0, 0)
            rows.setPadding(0, dp(6), 0, dp(12))
            content(index)
            scroll.post { if (selected == index && saved[index] >= 0) scroll.scrollTo(0, saved[index]) }
        }
        tabs = PanelTabs(context, labels, palette) { onPick(it); select(it) }
        // Use the heading and content gutters for taps, keeping the visible strip at 42dp.
        (pinned.layoutParams as LinearLayout.LayoutParams).apply {
            topMargin = -dp(4)
            bottomMargin = -dp(2)
        }
        pinned.addView(tabs, LinearLayout.LayoutParams(-1, dp(Ui.touch)))
        select(initial)
    }

    fun subtitleNavigation(menu: MenuPlayback, time: (Double) -> String) {
        val bar = LinearLayout(context).apply { gravity = Gravity.CENTER }
        previewArea.addView(bar,FrameLayout.LayoutParams(-1,dp(48),Gravity.CENTER))
        fun button(icon: Int,title: String,action: () -> Unit) = ImageButton(context).apply {
            setImageResource(icon)
            contentDescription = title
            setColorFilter(ink)
            background = null
            pressFeedback(24)
            setOnClickListener { action() }
            bar.addView(this,LinearLayout.LayoutParams(dp(64),dp(48)))
        }
        button(R.drawable.ic_material_round_skip_previous,"Previous subtitle") { menu.navigate(-1) }
        val play = button(R.drawable.ic_material_round_play_arrow,"Play",menu::toggle)
        val glyph = TransportGlyph(play)
        play.setPadding(dp(8),dp(8),dp(8),dp(8))
        val preview = SubtitlePreview(previewArea,bar,menu,accent,time)
        menu.observe { paused ->
            preview.changed(paused)
            glyph.update(paused,true)
            play.contentDescription = if (paused) "Play" else "Pause"
        }
        button(R.drawable.ic_material_round_skip_next,"Next subtitle") { menu.navigate(1) }
    }

    private fun described(label: String, detail: String) = SpannableString("$label\n$detail").apply {
        val flags = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        setSpan(RelativeSizeSpan(15f/14f),0,label.length,flags)
        setSpan(RelativeSizeSpan(13f/14f),label.length+1,length,flags)
        setSpan(ForegroundColorSpan(android.graphics.Color.argb(185,Color.red(ink),Color.green(ink),Color.blue(ink))),
            label.length+1,length,flags)
    }

    private val compactRowHeight = dp(40)
    private fun selectionButton(selected: Boolean, normal: Int = ink) = RadioButton(context).apply {
        isChecked = selected
        background = null
        buttonTintList = if (normal == ink) stateTint else ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked),intArrayOf()),intArrayOf(accent,normal))
    }

    fun options(labels: List<String>, selected: Int, details: List<String> = emptyList(), closeOnPick: Boolean = true, choose: (Int) -> Unit) {
        val start = rows.childCount
        labels.forEachIndexed { index, label ->
            rows.addView(selectionButton(index == selected).apply {
                val detail = details.getOrNull(index)
                text = if (detail == null) label else described(label,detail)
                if (detail != null) setLineSpacing(dp(2).toFloat(),1f)
                textSize = Ui.secondary
                minHeight = if (detail == null) compactRowHeight else dp(52)
                setPaddingRelative(dp(4),dp(if (detail == null) 2 else 4),0,dp(if (detail == null) 2 else 4))
                setTextColor(ink)
                buttonTintList = if (detail == null) stateTint else ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked),intArrayOf()),intArrayOf(accent,ink and 0xffffff or 0xbb000000.toInt()))
                background = null
                pressFeedback(16,showPress=false)
                setOnClickListener {
                    for (i in labels.indices) (rows.getChildAt(start+i) as RadioButton).isChecked = i == index
                    choose(index)
                    if (closeOnPick) cancel()
                }
            }, LinearLayout.LayoutParams(-1,-2))
        }
        if (!closeOnPick) return
        revealSelection(start, selected, labels.size)
    }

    fun streamInfo(info: String, mirror: String?) {
        rows.addView(TextView(context).apply {
            text = if (mirror == null) info else described(mirror, info)
            textSize = Ui.secondary
            setTextColor(ink)
            setPadding(dp(10), dp(10), dp(10), dp(10))
        })
    }

    fun playerOptions(binge:Boolean?, skip:Boolean, hidden:List<PlayerTool>,
                      changeBinge:(Boolean)->Unit, changeSkip:(Boolean)->Unit,
                      invoke:(PlayerTool)->Unit, snapshot:()->List<Pair<String,String>>) {
        if (hidden.isNotEmpty()) {
            val chips = PanelChips(context, ink)
            for (tool in hidden) chips.action(tool.label) {
                dismiss()
                invoke(tool)
            }
            rows.addView(chips, LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = dp(4)
                bottomMargin = dp(12)
            })
        }

        // Settings-style joined card matching Subtitles → Appearance (icons + aligned padding)
        SettingsGroup(rows, palette, "Playback", if (hidden.isNotEmpty()) 4 else 0).apply {
            if (binge != null) option("Play next episode", "Auto-advance when an episode ends", binge,
                icon = R.drawable.ic_material_round_skip_next, change = changeBinge)
            option("Skip openings and endings", "Auto-skip marked intros and outros", skip,
                icon = R.drawable.ic_chapter_markers, change = changeSkip)
            entry(
                context.getString(R.string.playback_information),
                detail = "Stream, buffer, and timing details",
                icon = R.drawable.ms_info,
            ) { playbackInfo(snapshot) }.apply {
                setPaddingRelative(paddingStart, dp(10), paddingEnd, dp(10))
            }
        }
    }

    private var returnToOptions:(()->Unit)? = null

    @Deprecated("Dialog back dispatch")
    override fun onBackPressed() {
        returnToOptions?.invoke() ?: cancel()
    }

    private val groupExpansion = mutableMapOf<String, Boolean>()
    fun qualities(groups:List<StreamGroup>, pick:(StreamOption)->Unit) {
        val y = scroll.scrollY
        rows.removeAllViews()
        for ((groupIndex, group) in groups.withIndex()) {
            val isOpen = groupExpansion[group.name] ?: group.active
            val title = LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = context.panelTarget(34)
                setPaddingRelative(dp(8), dp(4), dp(8), dp(4))
            }
            rows.addView(title, LinearLayout.LayoutParams(-1, -2).apply {
                if (groupIndex > 0) topMargin = dp(2)
            })
            val count = group.choices.items.size
            title.addView(TextView(context).apply {
                val summary = if (count == 1) "1 option" else "$count options"
                text = SpannableString(group.name + "  " + summary).apply {
                    if (group.active) setSpan(StyleSpan(android.graphics.Typeface.BOLD),0,group.name.length,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    setSpan(ForegroundColorSpan(ink and 0xffffff or 0x80000000.toInt()),group.name.length,length,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                textSize = Ui.secondary
                setTextColor(ink)
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(0, -2, 1f))
            val arrow = ImageView(context).apply {
                setImageResource(R.drawable.ms_chevron_right)
                setColorFilter(ink)
                rotation = if (isOpen) -90f else 90f
            }
            title.addView(arrow, LinearLayout.LayoutParams(dp(16), dp(16)).apply { marginStart = dp(8) })
            val body = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                visibility = if (isOpen) View.VISIBLE else View.GONE
            }
            rows.addView(body, LinearLayout.LayoutParams(-1, -2))
            title.pressFeedback(4)
            title.setOnClickListener {
                val openNow = body.visibility != View.VISIBLE
                groupExpansion[group.name] = openNow
                if (context.motionStyle() != "Off") {
                    arrow.animate().rotation(if (openNow) -90f else 90f).setDuration(180).start()
                    body.visibility = if (openNow) View.VISIBLE else View.GONE
                } else {
                    arrow.rotation = if (openNow) -90f else 90f
                    body.visibility = if (openNow) View.VISIBLE else View.GONE
                }
            }
            group.choices.items.forEachIndexed { i, option ->
                val current = group.choices.selected == i
                body.addView(TextView(context).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    isSelected = current
                    isFocusable = true
                    typeface = android.graphics.Typeface.create(
                        if (current) "sans-serif-medium" else "sans-serif",
                        if (current) android.graphics.Typeface.ITALIC else android.graphics.Typeface.NORMAL
                    )
                    val detail = option.detail.split(" · ")
                    text = when {
                        option.detail.isBlank() -> option.label
                        detail.size == 2 -> option.label + " (" + detail.first() + ") - " + detail.last()
                        else -> option.label + " - " + option.detail
                    }
                    textSize = Ui.secondary
                    setTextColor(if (current) accent else ink)
                    setPaddingRelative(dp(22), dp(4), dp(8), dp(4))
                    minHeight = context.panelTarget(30)
                    pressFeedback(4)
                    setOnClickListener {
                        if (!current) pick(option)
                        cancel()
                    }
                }, LinearLayout.LayoutParams(-1, -2))
            }
        }
        if (y > 0) scroll.post { scroll.scrollTo(0, y) }
    }

    fun playbackInfo(snapshot: () -> List<Pair<String,String>>) {
        val title = heading.text
        val offset = scroll.scrollY
        val previous = List(rows.childCount) { rows.getChildAt(it) }
        rows.removeAllViews()
        scroll.scrollTo(0,0)
        heading.setText(R.string.playback_information)
        val back = context.iconButton(R.drawable.ic_material_round_arrow_back,"Back",ink) {
            returnToOptions?.invoke()
        }.apply {
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        header.addView(back, 0, LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(4) })
        extendHeaderTarget(back)
        val info = PanelInfo(rows, palette.color(R.color.player_menu), ink, accent)
        val data = snapshot()
        for ((section, items) in data.groupBy { (key, _) ->
            when (key) {
                "Buffered", "Cache" -> "Buffer"
                "A/V sync", "Audio delay", "Subtitle delay", "Subtitle speed" -> "Timing"
                else -> "Stream"
            }
        }) {
            info.section(section, items)
        }
        val refresh = object:Runnable {
            override fun run() {
                if (!isShowing || activity.isDestroyed || returnToOptions == null) return
                info.update(snapshot())
                rows.postDelayed(this,500)
            }
        }
        returnToOptions = {
            returnToOptions = null
            rows.removeCallbacks(refresh)
            extendHeaderTarget(null)
            header.removeView(back)
            heading.text = title
            rows.removeAllViews()
            previous.forEach { rows.addView(it) }
            scroll.post { scroll.scrollTo(0,offset) }
        }
        rows.postDelayed(refresh,500)
    }

    fun episodeRows(menu: MenuItems, fraction: Float?, choose: (Int) -> Unit) {
        fun pick(index: Int) {
            if (menu.accepts(index)) choose(index)
            cancel()
        }
        val prefs = activity.getSharedPreferences("library",0)
        val initial = prefs.getInt("episodeView", if (menu.labels.size > 12) 1 else 0)
        var mode = initial
        var columns = 0
        fun render(width: Int) {
            if (width <= 0) return
            rows.removeAllViews()
            columns = if (mode == 0) 1 else episodeColumns(width, dp(64), context.resources.configuration.fontScale)
            val count = (menu.labels.size + columns - 1) / columns
            repeat(count) { group ->
                val row = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
                rows.addView(row)
                repeat(columns) { column ->
                    val index = group * columns + column
                    val params = LinearLayout.LayoutParams(0, -2, 1f)
                    if (mode == 1) params.setMargins(dp(3),dp(1),dp(3),dp(1))
                    val cell = when {
                        index >= menu.labels.size -> Space(context)
                        else -> episodeCell(menu, index, mode == 1, fraction) { pick(index) }
                    }
                    row.addView(cell, params)
                }
            }
            revealSelection(0, menu.current / columns, count)
        }
        connectedTabs(listOf("List", "Grid"), initial, { prefs.edit().putInt("episodeView",it).apply() }) {
            mode = it
            render(rows.width)
        }
        rows.addOnLayoutChangeListener { _,l,_,r,_,ol,_,oright,_ ->
            if (r-l != oright-ol || columns == 0) rows.post { render(rows.width) }
        }
    }

    private fun episodeCell(menu: MenuItems, index: Int, grid: Boolean, fraction: Float?, pick: () -> Unit): View {
        val playing = menu.current == index
        val label = menu.labels[index].replaceFirst(Regex("^EP +"), "Episode ")
        val title = menu.titles.getOrNull(index).orEmpty()
        val detail = menu.details.getOrNull(index).orEmpty()
        val watched = detail == "Watched"
        val progress = fraction?.takeIf { playing && !watched }
        val inProgress = progress != null
        val surface = palette.color(R.color.player_menu)
        val color = when {
            playing -> accent
            watched -> blendColor(surface, ink, .48f)
            else -> ink
        }
        val heading = if (grid) label.removePrefix("Episode ") else label
        val trailingDetail = detail.takeIf { !watched && it.isNotBlank() }.orEmpty()
        val cell: View = if (grid) {
            // Uniform rounded tile with no checkmark; muted surface marks watched, thin bar marks in-progress.
            val tileBg = when {
                playing -> blendColor(surface, accent, .24f)
                watched -> blendColor(surface, ink, .04f)
                else -> blendColor(surface, ink, .11f)
            }
            FrameLayout(context).apply {
                background = InsetDrawable(rounded(tileBg, 8, playing),0,dp(2),0,dp(2))
                addView(TextView(context).apply {
                    gravity = Gravity.CENTER
                    text = heading
                    textSize = 14.5f
                    typeface = android.graphics.Typeface.create(
                        if (playing) "sans-serif-medium" else "sans-serif",
                        android.graphics.Typeface.NORMAL
                    )
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setTextColor(color)
                    setPadding(dp(4), 0, dp(4), if (inProgress) dp(3) else 0)
                }, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
                if (progress != null) {
                    val track = LinearLayout(context).apply {
                        background = rounded(blendColor(surface,ink,.18f),2)
                        weightSum = 1f
                        addView(View(context).apply { background = rounded(accent,2) },
                            LinearLayout.LayoutParams(0,-1,progress))
                    }
                    addView(track, FrameLayout.LayoutParams(-1,dp(3),Gravity.BOTTOM).apply {
                        marginStart = dp(10)
                        marginEnd = dp(10)
                        bottomMargin = dp(5)
                    })
                }
            }
        } else {
            // The row owns the touch target. Keep the resume time inline.
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPaddingRelative(dp(4), dp(2), dp(8), dp(2))
                val radio = selectionButton(playing,color).apply {
                    isClickable = false
                    isFocusable = false
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }
                addView(radio, LinearLayout.LayoutParams(dp(32), dp(32)))
                val textStack = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                textStack.addView(TextView(context).apply {
                    text = if (trailingDetail.isEmpty()) {
                        heading
                    } else {
                        val sep = "  •  "
                        val suffix = "$sep$trailingDetail"
                        SpannableString(heading + suffix).apply {
                            val sepColor = blendColor(surface, ink, .78f)
                            val detailColor = blendColor(surface, ink, .68f)
                            setSpan(ForegroundColorSpan(sepColor), heading.length, heading.length + sep.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                            setSpan(ForegroundColorSpan(detailColor), heading.length + sep.length, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                            setSpan(RelativeSizeSpan(0.90f), heading.length, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        }
                    }
                    textSize = Ui.secondary
                    setTextColor(color)
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                })
                if (title.isNotBlank()) {
                    textStack.addView(TextView(context).apply {
                        text = title
                        textSize = 11.5f
                        setTextColor(blendColor(surface, ink, if (watched) .40f else .62f))
                        maxLines = 1
                        ellipsize = android.text.TextUtils.TruncateAt.END
                    })
                }
                addView(textStack, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4) })
                menu.artwork.getOrNull(index)?.takeIf { it.isNotBlank() }?.let { url ->
                    val artView = ImageView(context).apply {
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        visibility = View.GONE
                    }
                    addView(artView, LinearLayout.LayoutParams(dp(64), dp(36)).apply { marginStart = dp(8) })
                    val bounds = android.graphics.Rect()
                    viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
                        override fun onPreDraw(): Boolean {
                            if (!isAttachedToWindow || !getLocalVisibleRect(bounds)) return true
                            viewTreeObserver.removeOnPreDrawListener(this)
                            EpisodeArtwork.load(radio, url) { bitmap ->
                                artView.setImageBitmap(bitmap)
                                artView.visibility = View.VISIBLE
                            }
                            return true
                        }
                    })
                }
            }
        }
        return cell.apply {
            contentDescription = listOf(label, title, detail, if (playing) "Playing" else "").filter { it.isNotBlank() }.joinToString(", ")
            minimumHeight = if (grid) dp(48) else compactRowHeight
            isSelected = playing
            pressFeedback(8, verticalInset = if (grid) dp(2) else 0)
            setOnClickListener { pick() }
        }
    }

    private fun revealSelection(start: Int, selected: Int, count: Int) {
        scroll.scrollTo(0,0)
        if (selected in 0 until count) scroll.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
            override fun onLayoutChange(v: View,l: Int,t: Int,r: Int,b: Int,ol: Int,ot: Int,orr: Int,ob: Int) {
                scroll.removeOnLayoutChangeListener(this)
                val item = rows.getChildAt(start+selected) ?: return
                if (item.bottom > scroll.height) scroll.scrollTo(0,item.top - scroll.height/2)
            }
        })
    }

    fun line(height: Int, gap: Int = 0) = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        rows.addView(this,LinearLayout.LayoutParams(-1,dp(height)).apply { topMargin = dp(gap) })
    }

    fun pill(label: String, click: () -> Unit) = TextView(context).apply {
        text = label
        textSize = 14f
        gravity = Gravity.CENTER
        setTextColor(ink)
        typeface = dev.anyplay.webview.compactTitleFace
        background = compactPill(tint)
        pressFeedback(28)
        setOnClickListener { click() }
    }

    fun action(label: String, click: () -> Unit) {
        line(48,4).addView(pill(label,click),LinearLayout.LayoutParams(-1,-1))
    }

    fun adjustment(kind: TrackAdjustment, initial: Double, change: (Double) -> Unit) {
        with(kind) {
            val readout = SliderReadout(marker,::format) { current,applyValue ->
                val hint = "Allowed range: ${format(exact.first)} to ${format(exact.last)} $unit"
                libraryDialog(activity,title).prompt(format(current),"Apply",true,unit,hint,
                    validate = { if (parse(it)==null) "Enter a valid value in range" else null },
                    label = "Value ($unit)", decimal = decimals>0) {
                    applyValue(checkNotNull(parse(it)))
                }
            }
            val sliderIcon = when (this) {
                TrackAdjustment.SIZE -> R.drawable.sub_size
                TrackAdjustment.DELAY -> R.drawable.ic_material_access_time
                TrackAdjustment.SPEED -> R.drawable.ic_speed
            }
            val sliderView = settingsSlider(activity,palette,title,drag,ticks(initial),unit,step,icon=sliderIcon,readout=readout) {
                change(value(it))
            }.apply {
                setPaddingRelative(dp(8), 0, 0, 0)
            }
            rows.addView(sliderView)
        }
    }

    private fun LinearLayout.step(positive: Boolean, adjust: () -> Unit) {
        val button = ImageButton(context).apply {
            setImageResource(if (positive) R.drawable.player_increase else R.drawable.player_decrease)
            setColorFilter(ink)
            background = null
            contentDescription = if (positive) "Increase" else "Decrease"
            pressFeedback(20)
            setOnClickListener { adjust() }
            val repeat = object : Runnable {
                override fun run() {
                    if (!isPressed || !isAttachedToWindow || !isShowing) return
                    adjust()
                    postDelayed(this,100)
                }
            }
            setOnLongClickListener {
                removeCallbacks(repeat)
                adjust()
                if (isPressed) postDelayed(repeat,100)
                true
            }
        }
        addView(button,LinearLayout.LayoutParams(dp(36),dp(36)))
    }

    fun speed(initial: Double, change: (Double) -> Unit) {
        val slider = object : SeekBar(context) {
            private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            override fun onDraw(canvas: android.graphics.Canvas) {
                val y = height / 2f
                val start = paddingLeft.toFloat()
                val end = (width-paddingRight).toFloat()
                val x = start + (end-start)*progress/max
                val r = dp(8).toFloat()
                paint.color = tint
                canvas.drawRoundRect(start,y-r,end,y+r,r,r,paint)
                paint.color = accent
                if (x-start > dp(8)) canvas.drawRoundRect(start,y-r,x-dp(6),y+r,r,r,paint)
                for (i in 0..max) {
                    val point = start+r+(end-start-2*r)*i/max
                    if (kotlin.math.abs(point-x) < dp(6)) continue
                    paint.color = if (point < x) palette.color(R.color.player_menu) else accent
                    canvas.drawCircle(point,y,dp(1).toFloat(),paint)
                }
                paint.color = palette.color(R.color.player_menu)
                canvas.drawRect(x-dp(6),y-r,x+dp(6),y+r,paint)
                paint.color = accent
                canvas.drawRoundRect(x-dp(2),y-dp(22),x+dp(2),y+dp(22),r,r,paint)
            }
        }.apply {
            setPadding(dp(5),0,dp(5),0)
            thumb = null
            background = null
            max = 155
            contentDescription = "Playback speed"
        }
        val label = TextView(context).apply { gravity = Gravity.CENTER; textSize = 17f; setTextColor(ink) }
        var speed = initial
        fun update(next: Double, save: Boolean = true) {
            speed = (next.coerceIn(.25,8.0)*100).roundToInt()/100.0
            label.text = String.format(Locale.US,"%.2f",speed)
            slider.progress = ((speed-.25)*20).roundToInt()
            if (save) change(speed)
        }
        update(initial,false)
        line(48).apply {
            step(false) { update(speed-.05) }
            addView(label,LinearLayout.LayoutParams(0,-1,1f))
            step(true) { update(speed+.05) }
        }
        slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, n: Int, user: Boolean) { if (user) update(.25+n*.05) }
            override fun onStartTrackingTouch(bar: SeekBar) {}
            override fun onStopTrackingTouch(bar: SeekBar) {}
        })
        line(48).apply {
            addView(slider,LinearLayout.LayoutParams(0,-1,1f))
            addView(ImageButton(context).apply {
                setImageResource(R.drawable.ms_history)
                setColorFilter(ink)
                background = null
                contentDescription = "Reset speed"
                pressFeedback(24)
                setOnClickListener { update(1.0) }
            },LinearLayout.LayoutParams(dp(48),-1))
        }
        val speedColumns = if (context.resources.configuration.screenWidthDp >= 360) 5 else 3
        listOf(.25,.5,.75,1.0,1.25,1.5,1.75,2.0,2.5,3.0,4.0,5.0,6.0,7.0,8.0).chunked(speedColumns).forEach { group ->
            val row = line(48)
            group.forEachIndexed { i, rate ->
                row.addView(pill("${rate}x") { update(rate) }.apply {
                    setTextColor(accent)
                    background = compactPill(Color.TRANSPARENT,true)
                    setSingleLine()
                    setAutoSizeTextTypeUniformWithConfiguration(12,14,1,android.util.TypedValue.COMPLEX_UNIT_SP)
                },LinearLayout.LayoutParams(0,-1,1f).apply { if (i > 0) marginStart = dp(8) })
            }
        }
    }
}

internal fun episodeColumns(width: Int, minCell: Int, scale: Float): Int =
    (width / (minCell * scale.coerceAtLeast(1f))).toInt().coerceAtLeast(1)

internal fun playbackFraction(position: Double, duration: Double): Float? =
    if (position.isFinite() && duration.isFinite() && duration > 0 && position > 0)
        (position / duration).coerceAtMost(1.0).toFloat() else null
