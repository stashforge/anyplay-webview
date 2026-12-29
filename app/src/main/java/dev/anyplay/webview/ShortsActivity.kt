package dev.anyplay.webview

import android.app.Activity
import android.content.Intent
import android.media.AudioManager
import android.text.format.DateUtils
import dev.anyplay.webview.player.PlaybackTouchLayer
import dev.anyplay.webview.player.PlaybackVolume
import dev.anyplay.webview.player.interactiveSeekMode
import dev.anyplay.webview.player.swipeTarget
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.*
import android.view.*
import android.widget.*
import dev.anyplay.webview.player.DIRECT_DECODER
import dev.anyplay.webview.player.PlayerLaunch
import dev.jdtech.mpv.MPVLib
import java.util.concurrent.Executors
import kotlin.math.abs

/** A single decoder owns the settled page. Neighbours are thumbnails only. */
class ShortsActivity : Activity(), SurfaceHolder.Callback {
    companion object { internal var feed: List<LibraryEntry> = emptyList() }
    private val prefs by lazy { getSharedPreferences("library",0) }
    private val history by lazy { getSharedPreferences("resume",0) }
    private val main = Handler(Looper.getMainLooper())
    private val loader = Executors.newFixedThreadPool(2)
    private val source = feed
    private val favourites by lazy { prefs.getStringSet("shortFavourites",null).orEmpty().toMutableSet() }
    private val all by lazy { source.filter { !prefs.getBoolean("hideSeen",false) || !seen(it) } }
    private var saved = false
    private var switching = false
    private var pendingEdgeTap = false
    private var clips = emptyList<LibraryEntry>()
    private val positions = mutableMapOf<Boolean,ShortCursor>()
    private var restore = 0.0
    private var trialBar:View?=null
    private var controlsVisible = true
    private var controlsMode = shortControlModes.first()
    private val autoHide = Runnable { if (!paused && !sheetOpen && !overlay.scrubbing && !holding && drag == 0f && !seeking) controls(false) }
    private val volume by lazy { PlaybackVolume(getSystemService(AudioManager::class.java)) {} }
    private var nextVolume = 0L
    private var seeking = false
    private var targetTime = 0.0
    private var axis: ShortAxis? = null
    private var origin = 0.0
    private var openSheet: LibrarySheet? = null
    private fun seen(item: LibraryEntry): Boolean {
        val key = item.mediaUri().toString()
        return history.getBoolean("seen:$key",history.contains(key))
    }
    private var index = 0
    private val current get() = clips[index]
    private lateinit var mpv: MPVLib
    private lateinit var root: PlaybackTouchLayer
    private lateinit var page: FrameLayout
    private lateinit var video: SurfaceView
    private lateinit var cover: ImageView
    private lateinit var next: ImageView
    private lateinit var overlay: ShortsOverlay
    private var speed = 1.0
    private var sheetOpen = false
    private var autoMark = false
    private lateinit var status: TextView
    private lateinit var spinner: ProgressBar
    private var file: ParcelFileDescriptor? = null
    private var active = false
    private var attached = false
    private var muted = false
    private var paused = false
    private var holding = false
    private var sliding = false
    private var loaded = false
    private var failed = false
    private var watched = false
    private var requested = 0
    private var startTime = 0L
    private var neighbor = -1
    private var drag = 0f
    private fun dp(n: Int) = (n*resources.displayMetrics.density).toInt()
    private val fitMode get() = prefs.getString("feedFit",null) ?: shortFitModes.first()
    private val previews by lazy { ShortPreviews(applicationContext) }
    private var frameReady = false
    private val events = object : MPVLib.EventObserver {
        override fun event(eventId: Int) {
            if (eventId == MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART) main.post {
                if (!isDestroyed && startTime != 0L) frameReady = true
            }
        }
        override fun eventProperty(property: String) = Unit
        override fun eventProperty(property: String,value: Boolean) = Unit
        override fun eventProperty(property: String,value: Long) = Unit
        override fun eventProperty(property: String,value: Double) = Unit
        override fun eventProperty(property: String,value: String) = Unit
    }
    private val loop get() = prefs.getString("feedPlayback",null) != "Next video"

    @Suppress("DEPRECATION")
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (source.isEmpty()) { finish(); return }
        volumeControlStream = AudioManager.STREAM_MUSIC
        if (prefs.getBoolean("rememberShort",true)) {
            for (tab in listOf(false,true)) {
                val key = cursorKey(tab)
                prefs.getString(key,null)?.let { positions[tab] = ShortCursor(it,prefs.getFloat("$key:seconds",0f).toDouble()) }
            }
        }
        muted = prefs.getBoolean("feedMute",false)
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        root = PlaybackTouchLayer(this).apply {
            setBackgroundColor(Color.BLACK)
            contentDescription = getString(R.string.short_toggle)
        }
        page = FrameLayout(this)
        root.addView(page)
        video = SurfaceView(this)
        page.addView(video)
        fun preview() = ImageView(this).apply {
            setBackgroundColor(Color.BLACK)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        cover = preview()
        page.addView(cover)
        next = preview().apply { visibility = View.GONE }
        root.addView(next)
        overlay = ShortsOverlay(this,::finish,::options,::toggleSound,::chooseSpeed,
            { favourite(false) }, { if (ready()) shareVideos(listOf(current.mediaUri())) },
            { destination(false) },::switchFeed,{ tracking ->
                if (tracking) main.removeCallbacks(autoHide)
                playback()
            },::seek)
        root.addView(overlay)
        trialBar=ThemeTrial.attachPlayer(this,overlay)
        overlay.showSpeed(speed)
        root.setOnApplyWindowInsetsListener { _, insets ->
            val cutout = insets.displayCutout
            val left = cutout?.safeInsetLeft ?: 0
            val right = cutout?.safeInsetRight ?: 0
            val home = if (Build.VERSION.SDK_INT >= 29) insets.mandatorySystemGestureInsets.bottom else 0
            overlay.setPadding(left,cutout?.safeInsetTop ?: 0,right,maxOf(home,cutout?.safeInsetBottom ?: 0))
            insets
        }
        spinner = ProgressBar(this).apply {
            indeterminateTintList = android.content.res.ColorStateList.valueOf(Appearance(this@ShortsActivity).color(R.color.accent))
        }
        page.addView(spinner,FrameLayout.LayoutParams(dp(40),dp(40),Gravity.CENTER))
        status = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 17f
            setPadding(dp(22),dp(13),dp(22),dp(13))
            background = GradientDrawable().apply { cornerRadius = dp(36).toFloat(); setColor(0xa6000000.toInt()) }
            gravity = Gravity.CENTER
        }
        page.addView(status,FrameLayout.LayoutParams(-2,-2,Gravity.CENTER))
        try {
            mpv = checkNotNull(MPVLib.create(applicationContext))
            mapOf("vo" to "gpu","gpu-context" to "android","opengl-es" to "yes",
                "idle" to "yes","keep-open" to "yes","hwdec" to (prefs.getString("hwdec",null) ?: DIRECT_DECODER),
                "loop-file" to if (loop) "inf" else "no","panscan" to "0",
                "mute" to if (muted) "yes" else "no","ytdl" to "no","sub-auto" to "no",
                "audio-file-auto" to "no").forEach { (k,v) -> mpv.setOptionString(k,v) }
            mpv.addObserver(events)
            mpv.init()
        } catch (_: Exception) {
            Toast.makeText(this,"Cannot start Shorts",Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        overlay.volume(muted,volume.current())
        selectFeed(false)
        gestures()
        video.holder.addCallback(this)
        setContentView(root)
    }

    private fun ready() = clips.isNotEmpty() && !sliding && !switching && !sheetOpen && !isFinishing
    private fun cursorKey(tab: Boolean) = if (tab) "lastFavouriteShort" else "lastShort"
    private fun rememberPosition() {
        if (clips.isEmpty()) return
        val seconds = if (loaded) mpv.getPropertyDouble("time-pos") ?: 0.0 else restore
        positions[saved] = ShortCursor(current.documentId,seconds)
        if (prefs.getBoolean("rememberShort",true)) {
            val key = cursorKey(saved)
            prefs.edit().putString(key,current.documentId).putFloat("$key:seconds",seconds.toFloat()).apply()
        }
    }

    private fun selectFeed(tab: Boolean) {
        saved = tab
        clips = if (tab) source.filter { it.documentId in favourites } else all
        val cursor = positions[tab]
        index = feedIndex(clips,cursor)
        restore = cursor?.takeIf { clips.getOrNull(index)?.documentId == it.id }?.seconds ?: 0.0
        overlay.feed(saved,clips.isEmpty())
        if (clips.isEmpty()) {
            overlay.freeze()
            requested++
            mpv.command(arrayOf("stop"))
            loaded = false
            startTime = 0
            paused = false
            page.visibility = View.INVISIBLE
            root.keepScreenOn = false
        }
        controls(true,2000)
    }

    private fun switchFeed(tab: Boolean) {
        if (sliding || drag != 0f || switching || sheetOpen || tab == saved || overlay.scrubbing) return
        switching = true
        main.removeCallbacks(autoHide)
        playback()
        overlay.selectTab(tab) {
            if (!isDestroyed && !isFinishing) {
                rememberPosition()
                switching = false
                selectFeed(tab)
                if (clips.isNotEmpty()) load()
            }
        }
    }

    private fun favourite(onlyAdd: Boolean) {
        if (!ready()) return
        val id = current.documentId
        val on = onlyAdd || id !in favourites
        if (on) favourites.add(id) else favourites.remove(id)
        prefs.edit().putStringSet("shortFavourites",favourites.toSet()).apply()
        overlay.favourite(on,true)
        if (onlyAdd && (!paused || !controlsVisible)) overlay.flash(ShortIcons.heart(true))
        scheduleHide()
        if (saved && !on) {
            clips = clips.filterNot { it.documentId == id }
            positions.remove(true)
            if (clips.isEmpty()) selectFeed(true)
            else {
                index = index.coerceAtMost(clips.lastIndex)
                restore = 0.0
                load()
            }
        }
    }

    private fun controls(show: Boolean, delay: Long = 3000) {
        controlsVisible = showShortControls(show, paused, clips.isEmpty(), controlsMode)
        trialBar?.visibility=if(controlsVisible) View.VISIBLE else View.GONE
        overlay.controls(controlsVisible,paused,controlsMode)
        scheduleHide(delay)
    }

    private fun scheduleHide(delay: Long = 3000) {
        main.removeCallbacks(autoHide)
        if (active && loaded && ready() && controlsVisible && !paused && !overlay.scrubbing && controlsMode != "Always visible")
            main.postDelayed(autoHide,delay)
    }

    private fun seek(seconds: Double) {
        if (!ready() || failed) return
        if (!loaded) {
            restore = seconds
            return
        }
        val duration = mpv.getPropertyDouble("duration") ?: current.duration / 1000.0
        val mode = interactiveSeekMode(duration,mpv.getPropertyDouble("time-pos") ?: 0.0,seconds)
        mpv.command(arrayOf("seek",seconds.toString(),mode))
    }

    private fun destination(settings: Boolean) {
        if (!settings && !ready()) return
        mpv.setPropertyBoolean("pause",true)
        startActivity(Intent(this,ShortsDestination::class.java).apply {
            putExtra("settings",settings)
            if (!settings) {
                putExtra("folder",current.path)
                putExtra("clip",current.documentId)
            }
        })
    }

    private fun load() {
        if (clips.isEmpty()) return
        page.visibility = View.VISIBLE
        neighbor = -1
        val token = ++requested
        startTime = 0L
        cover.animate().cancel()
        spinner.visibility = View.GONE
        main.postDelayed({ if (token == requested && !loaded && !failed && !paused) spinner.visibility = View.VISIBLE },320)
        loaded = false
        failed = false
        watched = seen(current)
        autoMark = !watched
        paused = false
        overlay.bind(current,index,clips.size)
        overlay.favourite(current.documentId in favourites)
        controls(true)
        previews.prepare(clips,index)
        previews.bind(cover,current)
        applyFit()
        cover.alpha = 1f
        cover.visibility = View.VISIBLE
        status.visibility = View.GONE
        root.keepScreenOn = active
        mpv.command(arrayOf("stop"))
        val uri = current.mediaUri()
        loader.execute {
            val opened = runCatching { contentResolver.openFileDescriptor(uri,"r") }.getOrNull()
            main.post {
                if (token != requested || isDestroyed) { opened?.close(); return@post }
                val previous = file
                file = opened
                previous?.close()
                if (opened == null) { failure(); return@post }
                frameReady = false
                startTime = SystemClock.uptimeMillis()
                mpv.setPropertyDouble("speed",speed)
                mpv.setPropertyBoolean("pause",!active || !attached || sheetOpen || paused)
                mpv.command(arrayOf("loadfile","fd://"+opened.fd,"replace"))

            }
        }
    }
    private fun failure() {
        spinner.visibility = View.GONE
        failed = true
        status.setText(R.string.short_unavailable)
        status.visibility = View.VISIBLE
    }
    private fun showSheet(sheet: LibrarySheet) {
        openSheet = sheet
        sheetOpen = true
        playback()
        sheet.onDismiss {
            if (openSheet !== sheet) return@onDismiss
            openSheet = null
            sheetOpen = false
            if (!isFinishing && !isDestroyed) playback()
        }
        sheet.show()
    }

    private fun options() {
        if (sliding || switching || sheetOpen) return
        if (clips.isEmpty()) { destination(true); return }
        showSheet(LibrarySheet(this,shortTitle(current.name,false),current.path).apply {
            group("Playback")
            row("Open in player",R.drawable.ms_play_circle) {
                PlayerLaunch.pendingQueue = emptyList()
                PlayerLaunch.open(this@ShortsActivity,current.mediaUri())
                finish()
            }
            row("Restart",R.drawable.ms_history) { restore = 0.0; load() }
            row("Video fit · " + fitMode,R.drawable.ms_fit_screen) {
                showSheet(LibrarySheet(this@ShortsActivity,"Video fit").apply {
                    for (name in shortFitModes) row(name,R.drawable.ms_fit_screen,fitMode == name) {
                        prefs.edit().putString("feedFit",name).apply()
                        applyFit()
                    }
                })
            }
            group("Manage")
            row(if (current.id in LibraryQueue.ids) "Remove from queue" else "Add to queue",LibraryAction.QUEUE.icon) { toggleQueue() }
            val command = if (watched) LibraryAction.UNWATCHED else LibraryAction.WATCHED
            row(command.command,command.icon) { setWatched(command == LibraryAction.WATCHED) }
            row("Properties",LibraryAction.PROPERTIES.icon) {
                val size = android.text.format.Formatter.formatFileSize(this@ShortsActivity,current.bytes)
                showSheet(LibrarySheet(this@ShortsActivity,current.name,current.path).apply {
                    row(DateUtils.formatElapsedTime(current.duration/1000),R.drawable.ic_material_access_time) {}
                    row(size,R.drawable.ms_video_library) {}
                    row(current.shape,R.drawable.ms_aspect_ratio) {}
                })
            }
            row("Shorts settings",R.drawable.ic_settings) { destination(true) }
        })
    }

    private fun crop(entry: LibraryEntry) = cropShort(fitMode,entry.aspect,
        root.width.toFloat()/root.height.coerceAtLeast(1))

    private fun previewScale(entry: LibraryEntry) =
        if (crop(entry)) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.FIT_CENTER

    private fun applyFit() {
        if (clips.isEmpty()) return
        mpv.setPropertyDouble("panscan",if (crop(current)) 1.0 else 0.0)
        cover.scaleType = previewScale(current)
        clips.getOrNull(neighbor)?.let { next.scaleType = previewScale(it) }
    }

    private fun chooseSpeed() {
        if (!ready()) return
        showSheet(LibrarySheet(this,"Playback speed").apply {
            for (value in listOf(.5,.75,1.0,1.25,1.5,1.75,2.0)) {
                row(value.toString().removeSuffix(".0")+"×",R.drawable.ic_speed,value == speed) {
                    speed = value
                    mpv.setPropertyDouble("speed",speed)
                    overlay.showSpeed(speed)
                }
            }
        })
    }

    private fun toggleQueue() {
        if (sliding) return
        val added = LibraryQueue.ids.add(current.id)
        if (!added) LibraryQueue.ids.remove(current.id)
        Toast.makeText(this,if (added) "Added to queue" else "Removed from queue",Toast.LENGTH_SHORT).show()
    }

    private fun setWatched(value: Boolean) {
        autoMark = false
        watched = value
        history.edit().putBoolean("seen:" + current.mediaUri(),value).apply()
    }

    private fun toggleSound() {
        muted = !muted
        mpv.setPropertyBoolean("mute",muted)
        overlay.volume(muted,volume.current())
        scheduleHide()
    }

    private fun playback() {
        val stopped = paused || switching || sheetOpen || !attached || !active || seeking || overlay.scrubbing || clips.isEmpty()
        mpv.setPropertyBoolean("pause",stopped)
        root.keepScreenOn = !stopped
        if (paused) spinner.visibility = View.GONE
        if (!failed && !seeking) {
            status.visibility = if (holding) View.VISIBLE else View.GONE
            status.text = "2×"
        }
        scheduleHide()
    }
    private val tick = object : Runnable {
        override fun run() {
            if (!active) return
            main.postDelayed(this,60)
            if (SystemClock.uptimeMillis() >= nextVolume) {
                nextVolume = SystemClock.uptimeMillis()+240
                overlay.volume(muted,volume.current())
            }
            if (clips.isEmpty() || switching || seeking || overlay.scrubbing) return
            val fd = file?.fd ?: return
            if (!attached || sliding || failed || startTime == 0L) return
            val time = mpv.getPropertyDouble("time-pos")
            if (!loaded) {
                if (mpv.getPropertyString("path") != "fd://$fd" || time == null) {
                    if (SystemClock.uptimeMillis()-startTime > 6000) failure()
                    return
                }
                spinner.visibility = View.GONE
                loaded = true
                scheduleHide()
                if (restore > 0.0) {
                    val start = restore
                    restore = 0.0
                    seek(start.coerceAtMost(current.duration/1000.0))
                }
            }
            if (cover.visibility == View.VISIBLE && cover.tag != requested && time != null &&
                (frameReady || SystemClock.uptimeMillis()-startTime > 1500) && mpv.getPropertyBoolean("seeking") != true) {
                cover.tag = requested
                cover.animate().alpha(0f).setDuration(if (motionStyle() == "Off") 0L else Ui.quick).withEndAction {
                    cover.visibility = View.GONE
                    previews.release(cover)
                }.start()
            }
            val duration = mpv.getPropertyDouble("duration") ?: return
            if (duration > 0 && time != null) {
                val rate = when {
                    paused || sheetOpen || mpv.getPropertyBoolean("seeking") == true -> 0.0
                    holding -> 2.0
                    else -> speed
                }
                overlay.sample(time,duration,rate)
                if (autoMark && !paused && !sheetOpen && time >= duration*.9) setWatched(true)
            }
            if (next.visibility != View.VISIBLE && !loop && !holding && !paused && !sheetOpen && !overlay.scrubbing && drag == 0f &&
                mpv.getPropertyBoolean("eof-reached") == true) settle(1)
        }
    }

    private fun offset(y: Float) {
        if (next.visibility != View.VISIBLE) {
            overlay.hideForSwipe()
            main.removeCallbacks(autoHide)
        }
        drag = y
        val target = Math.floorMod(index + if (y < 0) 1 else -1,clips.size)
        if (target != neighbor) {
            neighbor = target
            next.scaleType = previewScale(clips[target])
            previews.bind(next,clips[target])
        }
        next.visibility = View.VISIBLE
        page.translationY = y
        next.translationY = y + if (y < 0) root.height else -root.height
    }
    private fun settle(direction: Int) {
        if (sliding || isDestroyed || root.height == 0) return
        if (direction != 0 && clips.size == 1) { load(); return }
        main.removeCallbacks(autoHide)
        sliding = true
        overlay.freeze()
        if (direction != 0 && drag == 0f) offset(-direction.toFloat())
        val end = -direction * root.height.toFloat()
        val out = end + if (drag < 0) root.height else -root.height
        val ms = if (motionStyle() == "Off") 0L else Ui.change
        next.animate().translationY(out).setDuration(ms).setInterpolator(Ui.ease).start()
        page.animate().translationY(end).setDuration(ms).setInterpolator(Ui.ease).withEndAction {
            next.visibility = View.GONE
            previews.release(next)
            neighbor = -1
            page.translationY = 0f
            drag = 0f
            sliding = false
            if (direction != 0 && !isDestroyed) {
                restore = 0.0
                index = Math.floorMod(index+direction,clips.size)
                load()
            } else controls(controlsVisible)
            if (pendingEdgeTap && !isDestroyed) {
                pendingEdgeTap = false
                controls(true)
            } else scheduleHide()
        }.start()
    }

    private fun edgeTap() {
        if (!active || isDestroyed) return
        if (sliding) pendingEdgeTap = true
        else if (switching) controls(true)
        else if (ready()) controls(!controlsVisible)
    }

    private fun gestures() {
        root.primaryAction = {
            if (active && ready() && !failed) {
                paused = !paused
                playback()
                controls(paused)
                if (!paused) overlay.transport(false)
            }
        }
        val detector = GestureDetector(this,object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean {
                axis = null
                main.removeCallbacks(autoHide)
                return true
            }
            override fun onSingleTapUp(e: MotionEvent): Boolean {
                if (!centreTap(e.y,root.height)) edgeTap()
                return true
            }
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (!active || isDestroyed || !ready()) return true
                if (centreTap(e.y,root.height)) root.performClick()
                return true
            }
            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (!centreTap(e.y,root.height)) controls(true)
                else if (active && ready()) favourite(true)
                return true
            }
            override fun onLongPress(e: MotionEvent) {
                if (!active || isDestroyed || paused || !ready() || !centreTap(e.y,root.height) ||
                    !prefs.getBoolean("feedHold",true)) return
                holding = true
                mpv.setPropertyDouble("speed",2.0)
                playback()
            }
            override fun onScroll(e1: MotionEvent?,e2: MotionEvent,distanceX: Float,distanceY: Float): Boolean {
                if (e1 == null || !ready() || holding) return false
                val dx = e2.x-e1.x
                val dy = e2.y-e1.y
                if (axis == null) axis = shortAxis(dx,dy)
                if (axis == ShortAxis.PAGE) {
                    if (clips.size > 1) offset(dy)
                } else if (loaded && !failed && root.width > 0) {
                    val length = mpv.getPropertyDouble("duration") ?: return true
                    if (length <= 0) return true
                    if (!seeking) {
                        origin = mpv.getPropertyDouble("time-pos") ?: return true
                        seeking = true
                        overlay.hideCue()
                        playback()
                    }
                    targetTime = swipeTarget(origin,dx.toDouble(),length,length/root.width)
                    status.text = getString(R.string.seek_time,DateUtils.formatElapsedTime(targetTime.toLong()),
                        DateUtils.formatElapsedTime(length.toLong()))
                    status.visibility = View.VISIBLE
                    overlay.sample(targetTime,length,0.0)
                }
                return true
            }
            override fun onFling(e1: MotionEvent?,e2: MotionEvent,velocityX: Float,velocityY: Float): Boolean {
                if (drag != 0f) settle(pageDirection(drag,root.height,velocityY,dp(480)))
                return true
            }
        })
        root.setOnTouchListener { _,event ->
            detector.onTouchEvent(event)
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                if (seeking) {
                    seeking = false
                    if (event.actionMasked == MotionEvent.ACTION_UP) seek(targetTime)
                    if (paused && controlsVisible) overlay.transport(true)
                    playback()
                }
                scheduleHide()
                if (holding) { holding = false; mpv.setPropertyDouble("speed",speed); playback() }
                if (next.visibility == View.VISIBLE && !sliding) settle(if (event.actionMasked == MotionEvent.ACTION_CANCEL) 0
                    else pageDirection(drag,root.height,0f,dp(480)))
            }
            true
        }
    }
    override fun surfaceCreated(holder: SurfaceHolder) {
        mpv.attachSurface(holder.surface)
        mpv.setPropertyString("vo","gpu")
        attached = true
        if (requested == 0) load()
        playback()
    }
    override fun surfaceChanged(holder: SurfaceHolder,format: Int,width: Int,height: Int) {
        applyFit()
        mpv.setPropertyString("android-surface-size","${width}x$height")
    }
    override fun surfaceDestroyed(holder: SurfaceHolder) {
        attached = false
        mpv.setPropertyBoolean("pause",true)
        mpv.setPropertyString("vo","null")
        mpv.detachSurface()
    }
    override fun onResume() {
        super.onResume()
        ThemeTrial.pending?.let { ThemeTrial.respond(this,it); return }
        if (!::mpv.isInitialized || isFinishing) return
        active = true
        applyFit()
        mpv.setPropertyString("loop-file",if (loop) "inf" else "no")
        controlsMode = prefs.getString("feedControls",null) ?: shortControlModes.first()
        if (clips.isNotEmpty()) {
            val latest = seen(current)
            if (latest != watched) { autoMark = false; watched = latest }
        }
        playback()
        controls(controlsVisible)
        main.post(tick)
    }
    override fun onPause() {
        active = false
        main.removeCallbacks(autoHide)
        main.removeCallbacks(tick)
        if (::overlay.isInitialized) overlay.freeze()
        if (::mpv.isInitialized) {
            seeking = false
            rememberPosition()
            holding = false
            mpv.setPropertyDouble("speed",speed)
            mpv.setPropertyBoolean("pause",true)
        }
        super.onPause()
    }
    override fun onDestroy() {
        requested++
        if (::page.isInitialized) page.animate().cancel()
        if (::cover.isInitialized) cover.animate().cancel()
        if (::next.isInitialized) next.animate().cancel()
        previews.close()
        loader.shutdownNow()
        if (::video.isInitialized) video.holder.removeCallback(this)
        if (::mpv.isInitialized) mpv.destroy()
        file?.close()
        if (isFinishing && source === feed) feed = emptyList()
        super.onDestroy()
    }
}
