package dev.anyplay.webview.player

import android.graphics.Bitmap
import android.app.Activity
import android.app.Dialog
import dev.anyplay.webview.R
import dev.anyplay.webview.pressFeedback
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import kotlin.math.roundToInt
import android.os.*
import android.view.*
import android.widget.*
import dev.jdtech.mpv.MPVLib
import org.json.JSONObject

// Direct decoding avoids copying each preview frame back through CPU memory.
// Retain the copy path for devices that cannot bind MediaCodec to the GPU.
internal const val DIRECT_DECODER = "mediacodec,mediacodec-copy"
internal val decoderModes = listOf(DIRECT_DECODER,"mediacodec-copy","auto-safe","no")

open class PlayerActivity : Activity(), SurfaceHolder.Callback {
    companion object { val bridge = Playback(SystemClock::elapsedRealtime) }
    private val main = Handler(Looper.getMainLooper())
    private val remote by lazy { intent.data == null }
    private val prefs by lazy { getSharedPreferences("library",MODE_PRIVATE) }
    private var local: LocalQueue? = null
    private var backgroundAudio = false
    private var playbackService: PlaybackService? = null
    private var serviceBound = false
    private val connection = object : android.content.ServiceConnection {
        override fun onServiceConnected(name: android.content.ComponentName, binder: IBinder) {
            playbackService = (binder as PlaybackService.LocalBinder).service
            publishPlayback()
        }
        override fun onServiceDisconnected(name: android.content.ComponentName) {
            playbackService = null
        }
    }

    private lateinit var surface: SurfaceView
    private var artwork: Bitmap? = null
    private var artworkSource: VideoOrientation? = null
    private val artworkWorker = java.util.concurrent.Executors.newSingleThreadExecutor()
    private var thumbnailTask: java.util.concurrent.Future<*>? = null
    private var framePending = false
    private var attempts = 0

    private fun requestArtwork(video: VideoOrientation) {
        if (artworkSource !== video) {
            thumbnailTask?.cancel(true)
            thumbnailTask = null
            artworkSource = video
            artwork = null
            attempts = 0
            framePending = false
            val uri = intent.data
            if (!remote && uri != null) {
                val context = applicationContext
                thumbnailTask = artworkWorker.submit {
                    val image = loadPlaybackThumbnail(context, uri)
                    main.post {
                        if (video !== orientation || isDestroyed || isFinishing) return@post
                        thumbnailTask = null
                        artwork = image
                        publishPlayback()
                    }
                }
            }
        }
        if (thumbnailTask != null || artwork != null || framePending || !attached ||
            attempts >= 5 || !surface.holder.surface.isValid) return
        if (mpv.getPropertyInt("video-params/dw") == null) return
        // Streams and providers without thumbnails can still supply a decoded frame.
        val w = surface.width
        val h = surface.height
        val side = minOf(w, h)
        if (side <= 0) return
        val left = (w-side)/2
        val top = (h-side)/2
        val crop = android.graphics.Rect(left, top, left+side, top+side)
        val frame = Bitmap.createBitmap(ART_SIZE, ART_SIZE, Bitmap.Config.ARGB_8888)
        attempts++
        framePending = true
        try {
            PixelCopy.request(surface, crop, frame, { result ->
                if (video === orientation && !isDestroyed && !isFinishing) {
                    framePending = false
                    if (result == PixelCopy.SUCCESS && frame.hasPicture()) {
                        artwork = frame
                        publishPlayback()
                        return@request
                    }
                }
                frame.recycle()
            }, main)
        } catch (_: IllegalArgumentException) {
            framePending = false
            frame.recycle() // Surface was replaced during rotation.
        }
    }

    private fun publishPlayback() {
        val service = playbackService ?: return
        if (isFinishing || isDestroyed || mediaState == "failed" || mediaState == "idle") {
            service.detach(this)
            return
        }
        if (mediaState != "loaded") return
        requestArtwork(orientation)
        service.update(this,videoTitle.ifBlank { getString(R.string.app_name) },duration,position(),
            mpv.getPropertyBoolean("pause") == true,mpv.getPropertyDouble("speed") ?: 1.0,
            (duration > 0 || local?.neighbor(-1) != null),local?.neighbor(1) != null, artwork)
    }

    internal fun mediaAction(action: String, millis: Long = 0L) {
        if (isFinishing || isDestroyed) return
        when (action) {
            "play", "pause" -> menuPlayback?.userPlayback()
            "next","previous","seek" -> menuPlayback?.manual()
        }
        when (action) {
            "stop" -> {
                save()
                mpv.setPropertyBoolean("pause",true)
                finish()
                return
            }
            "play" -> {
                if (!started) backgroundAudio = true
                if (mpv.getPropertyBoolean("eof-reached") == true) seek(0.0)
                mpv.setPropertyBoolean("pause",false)
            }
            "pause" -> mpv.setPropertyBoolean("pause",true)
            "seek" -> if (duration > 0) userSeek(position(),(millis/1000.0).coerceIn(0.0,duration))
            "previous" -> {
                val previous = local?.neighbor(-1)
                if (previous == null || position() > 3.0) {
                    if (duration > 0) seek(0.0)
                } else {
                    if (!started) backgroundAudio = true
                    playItem(previous)
                }
            }
            "next" -> local?.neighbor(1)?.let {
                if (!started) backgroundAudio = true
                playItem(it)
            }
        }
        publishPlayback()
    }
    private var resumeAfterPicker = false
    private var pickerSource: VideoOrientation? = null
    private val extraFiles = mutableListOf<ParcelFileDescriptor>()
    private var scanner: SilenceScanner? = null
    private var scale = 0
    private fun resetZoom() { pinch.reset() }
    private val pinch = VideoPinch { zoom ->
        mpv.setPropertyDouble("video-zoom",zoom.exponent)
        mpv.setPropertyDouble("video-pan-x",zoom.x)
        mpv.setPropertyDouble("video-pan-y",zoom.y)
        if (mediaState=="loaded") feedback.zoom(zoom) { resetZoom() } else feedback.clear()
    }
    private fun stopScan() {
        main.removeCallbacks(skipQuiet)
        scanner?.close()
        scanner = null
    }

    private val skipQuiet = object : Runnable {
        override fun run() {
            val active = scanner ?: return
            if ((attached || backgroundAudio) && !dragging && mediaState == "loaded" &&
                mpv.getPropertyBoolean("pause") == false) {
                active.target(position())?.let { seek(it) }
            }
            main.postDelayed(this,100)
        }
    }

    private fun startScan(track: Int) {
        stopScan()
        val source = orientation
        scanner = SilenceScanner(applicationContext,checkNotNull(intent.data),track,position()) {
            main.post {
                if (source === orientation && scanner != null && !isDestroyed) {
                    stopScan()
                    trackDialog?.dismiss()
                    Toast.makeText(this,"Silence detection unavailable for this audio",Toast.LENGTH_SHORT).show()
                }
            }
        }
        main.post(skipQuiet)
    }

    private fun localAudioIndex(): Int {
        if (remote || mediaState != "loaded") return -1
        val aid = mpv.getPropertyInt("aid") ?: return -1
        var ordinal = 0
        for (i in 0 until (mpv.getPropertyInt("track-list/count") ?: 0).coerceIn(0,512)) {
            val key = "track-list/$i"
            if (mpv.getPropertyString("$key/type") != "audio" || mpv.getPropertyBoolean("$key/external") == true) continue
            if (mpv.getPropertyInt("$key/id") == aid) return ordinal
            ordinal++
        }
        return -1
    }
    private var holdSpeed: Double? = null
    private var file: ParcelFileDescriptor? = null
    private lateinit var subtitles: SubtitleSession
    private lateinit var mpv: MPVLib
    @Volatile private var videoTitle = ""
    private var menuPlayback: MenuPlayback? = null
    private var trackDialog: Dialog? = null
    @Volatile private var sessionRotation = RotationMode.MATCH
    @Volatile private var binge:Boolean? = null
    @Volatile private var orientation = VideoOrientation(sessionRotation)
    private lateinit var overlay: PlayerChrome
    private val volumeSteps by lazy {
        PlaybackVolume(getSystemService(AudioManager::class.java),prefs) { gain ->
            mpv.setPropertyDouble("volume-gain",gain)
        }
    }

    private var customKeys = false
    private var skipEnabled = false
    private var segments = emptyList<SkipSegment>()
    private lateinit var skipButton: TextView
    private val manualSkip by lazy { prefs.getBoolean("manualSkip",true) }

    private fun skipAt(seconds: Double): SkipSegment? {
        if (skipEnabled || !manualSkip || !started || mediaState != "loaded" ||
            chapterSource !== orientation || dragging || overlay.locked || isInPictureInPictureMode ||
            trackDialog?.isShowing == true || feedback.showingLevel || holdSpeed != null) return null
        return segments.firstOrNull { seconds >= it.start && seconds < it.end }
    }

    private var announcedSegment: SkipSegment? = null
    private var promptUntil = 0L

    private fun updateSkip(seconds: Double) {
        val now = SystemClock.elapsedRealtime()
        val segment = skipAt(seconds)
        if (segment != null && segment != announcedSegment) {
            announcedSegment = segment
            promptUntil = now + 4000
        }
        overlay.showSkip(segment?.let { "Skip " + it.label }, now < promptUntil)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (customKeys && attached && event.action == KeyEvent.ACTION_DOWN && !overlay.locked &&
            event.isFromSource(android.view.InputDevice.SOURCE_KEYBOARD) && !event.isSystem) {
            val key = when (event.keyCode) {
                KeyEvent.KEYCODE_SPACE -> "SPACE"
                KeyEvent.KEYCODE_ENTER -> "ENTER"
                KeyEvent.KEYCODE_DPAD_LEFT -> "LEFT"
                KeyEvent.KEYCODE_DPAD_RIGHT -> "RIGHT"
                KeyEvent.KEYCODE_DPAD_UP -> "UP"
                KeyEvent.KEYCODE_DPAD_DOWN -> "DOWN"
                else -> event.unicodeChar.takeIf { it in 33..126 }?.toChar()?.toString()
            }
            if (key != null) {
                val modifiers = (if (event.isCtrlPressed) "Ctrl+" else "") +
                    (if (event.isAltPressed) "Alt+" else "")
                mpv.command(arrayOf("keypress", modifiers + key))
                return true
            }
        }
        val delta = when (event.keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> 1
            KeyEvent.KEYCODE_VOLUME_DOWN -> -1
            else -> return super.dispatchKeyEvent(event)
        }
        if (!attached || isInPictureInPictureMode) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_DOWN) {
            feedback.level(true,volumeSteps.set(volumeSteps.current()+delta)/100f,volumeSteps.ceiling)
        }
        return true
    }

    private lateinit var feedback: PlayerFeedback
    private var dragging = false
    private var dragOrigin = 0.0
    private var dragTarget = 0.0
    private var dragVideo: VideoOrientation? = null
    private val preciseSeeking by lazy { prefs.getBoolean("preciseSeeking", DEFAULT_PRECISE_SEEKING) }
    private fun userSeek(origin: Double, target: Double, length: Double = duration) {
        val mode = interactiveSeekMode(length,origin,target,preciseSeeking)
        mpv.command(arrayOf("seek",target.toString(),mode))
    }

    private var lastPreview: Double? = null
    private var nextPreview = 0L
    private var previewQueued = false
    private val previewFrame = Runnable {
        previewQueued = false
        if (dragging && attached && dragVideo === orientation && mediaState == "loaded") {
            if (lastPreview != dragTarget) {
                mpv.command(arrayOf("seek",dragTarget.toString(),"absolute+keyframes"))
                lastPreview = dragTarget
                nextPreview = SystemClock.uptimeMillis() + if (remote) 150 else 65
            }
        }
    }

    private fun syncTimeline() {
        if (!attached || !started || dragging || isDestroyed || mediaState != "loaded" || awaitingFrame) return
        val rate = if (cachePaused || mpv.getPropertyBoolean("pause") == true) 0.0
            else mpv.getPropertyDouble("speed") ?: 1.0
        displayTime(position(),rate)
    }

    private fun displayTime(seconds: Double, rate: Double = 0.0) {
        overlay.timelineClock.sample(seconds,duration,rate,SystemClock.uptimeMillis())
        val bar = overlay.timeline
        val value = if (duration > 0) (bar.max * seconds / duration).roundToInt() else 0
        if (bar.progress != value) bar.progress = value
        // The custom rail has no drawable thumb to invalidate the native SeekBar.
        bar.invalidate()
        renderClock(seconds)
    }

    private fun renderClock(seconds: Double) {
        val end = if (showRemaining && duration > 0) "−" + time(duration-seconds) else time(duration)
        overlay.showTime(time(seconds),end)
    }

    private fun scrub(origin: Double, target: Double, preview: Boolean = true) {
        if (!attached || mediaState != "loaded" || duration <= 0) return
        tapSeek.reset()
        if (!dragging) {
            dragging = true
            dragVideo = orientation
            dragOrigin = origin
            lastPreview = null
            // A quick timeline tap should send only the final seek.
            nextPreview = SystemClock.uptimeMillis() + 50
            main.removeCallbacks(hideControls)
        }
        dragTarget = target.coerceIn(0.0,duration)
        displayTime(dragTarget)
        val change = dragTarget - dragOrigin
        val sign = if (change < 0) "−" else "+"
        val chapter = chapters.getOrNull(currentChapter(chapters,dragTarget))
        val label = chapter?.let { "\n" + it.title.take(48) }.orEmpty()
        feedback.message(sign + time(kotlin.math.abs(change)) + "\n[" + time(dragTarget) + "]" + label,0)
        if (preview && !previewQueued) {
            previewQueued = true
            main.postAtTime(previewFrame,maxOf(nextPreview,SystemClock.uptimeMillis()))
        }
    }

    private fun endScrub(commit: Boolean) {
        if (!dragging) return
        main.removeCallbacks(previewFrame)
        previewQueued = false
        dragging = false
        feedback.clear()
        if (attached && dragVideo === orientation && mediaState == "loaded") {
            val target = if (commit) dragTarget else dragOrigin
            val mode = interactiveSeekMode(duration,dragOrigin,target,preciseSeeking || !commit)
            // Reuse a recent matching preview unless playback has advanced.
            if (mode != "absolute+keyframes" || target != lastPreview || SystemClock.uptimeMillis() >= nextPreview) {
                mpv.command(arrayOf("seek",target.toString(),mode))
            }
            displayTime(target)
        }
        dragVideo = null
        if (overlay.isShown) showControls()
    }
    private var showRemaining = true
    @Volatile private var started = false
    private val hideControls = Runnable {
        if (attached && !dragging && mpv.getPropertyBoolean("pause") == false &&
            mediaState == "loaded") overlay.reveal(false)
    }

    private fun showControls() {
        if (trackDialog?.isShowing == true || isInPictureInPictureMode || holdSpeed != null || feedback.showingLevel) return
        if (!overlay.isShown) syncTimeline()
        overlay.reveal(true)
        main.removeCallbacks(hideControls)
        main.postDelayed(hideControls, 3200)
    }

    private fun immersive() = window.playerFullscreen()

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) immersive()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        immersive()
        if (::overlay.isInitialized) overlay.requestApplyInsets()
    }

    override fun onResume() {
        super.onResume()
        dev.anyplay.webview.ThemeTrial.pending?.let { dev.anyplay.webview.ThemeTrial.respond(this,it) }
    }

    override fun onStart() {
        super.onStart()
        started = true
        backgroundAudio = false
        if (attached && remote && pickerSource == null && !bridge.alive()) bridge.attach(handle, "foreground")
        else if (remote) bridge.setLifecycle(handle, "foreground")
    }

    override fun onStop() {
        endScrub(true)
        started = false
        // Keep bridge attached while alive so CLI sees "background" and "close" still works.
        if (remote) bridge.setLifecycle(handle, "background")
        if (::mpv.isInitialized && !backgroundAudio) {
            save()
            if (pickerSource==null) trackDialog?.dismiss()
            mpv.setPropertyBoolean("pause", true)
            publishPlayback()
        }
        super.onStop()
    }

    private var attached = false
    private var loaded = false
    @Volatile private var mediaState = "idle"
    private val tapSeek = TapSeek()
    private var awaitingFrame = false
    private var cachePaused = false

    private fun updateLoading() {
        if (isDestroyed) return
        if (awaitingFrame || cachePaused || mediaState != "loaded") {
            overlay.timelineClock.sample(0.0,0.0,0.0,SystemClock.uptimeMillis())
        } else syncTimeline()
        feedback.loading(mediaState == "loading" || (mediaState == "loaded" && (awaitingFrame || cachePaused)))
    }

    private val events = object : MPVLib.EventObserver {
        override fun event(eventId: Int) {
            when (eventId) {
                MPVLib.MpvEvent.MPV_EVENT_START_FILE -> {
                    mediaState = "loading"
                    main.post { if (!isDestroyed) { pinch.reset(); awaitingFrame = true; updateLoading() } }
                }
                MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART ->
                    main.post { awaitingFrame = false; updateLoading() }
                MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED -> {
                    mediaState = "loaded"
                    val source = orientation
                    main.post {
                        if (!isDestroyed && source === orientation && mediaState == "loaded") {
                            subtitles.loaded(local?.current)
                            if (remote) subtitles.ignoreUnknownStreamTrack()
                            attachTracks(source)
                            if (request.message.isNotBlank()) feedback.message(request.message, 3000)
                            placeSubtitles()
                        }
                    }
                }
                MPVLib.MpvEvent.MPV_EVENT_END_FILE -> main.post {
                    // keep-open holds normal EOF. Only a failed file leaves mpv
                    // idle, and a replacement may already be loading.
                    if (!isDestroyed && mediaState != "idle" &&
                        mpv.getPropertyBoolean("idle-active") == true) {
                        mediaState = "failed"
                        awaitingFrame = false
                        cachePaused = false
                        updateLoading()
                    }
                }
            }
        }
        override fun eventProperty(property: String, value: Boolean) {
            if (property == "pause") main.post {
                if (isDestroyed || !started) return@post
                menuPlayback?.changed(value)
                overlay.update(value)
                syncTimeline()
            }
            if (property == "paused-for-cache") main.post { cachePaused = value; updateLoading() }
            if (property == "seeking") main.post { awaitingFrame = value; updateLoading() }
        }
        override fun eventProperty(property: String) = Unit
        override fun eventProperty(property: String, value: Long) = Unit
        override fun eventProperty(property: String, value: Double) {
            if (property == "speed") main.post { syncTimeline() }
        }
        override fun eventProperty(property: String, value: String) {
            if (property=="current-tracks/sub/codec") main.post {
                if (!isDestroyed && mediaState=="loaded") subtitles.identify()
            }
            if (property=="sub-text") main.post { placeSubtitles() }
        }
    }
    private var recordedLocal = false
    private val stats = StreamStatsReader()
    private var duration = 0.0
    private val progress by lazy { getSharedPreferences("resume", MODE_PRIVATE) }
    private val handle: (JSONObject) -> JSONObject = ::command
    private var lastSave = 0L

    private val isNetworkStream: Boolean
        get() = !remote && intent.data?.scheme?.lowercase() in setOf("http", "https")

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        showRemaining = getSharedPreferences("library", MODE_PRIVATE).getBoolean("remaining", false)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        immersive()
        val root = PlaybackTouchLayer(this).apply {
            setBackgroundColor(this@PlayerActivity.getColor(R.color.video_background))
            contentDescription = getString(R.string.toggle_controls)
        }
        surface = SurfaceView(this)
        root.addView(surface)
        surface.addOnLayoutChangeListener { _,_,_,_,_,_,_,_,_ -> placeSubtitles() }
        // Below the controls so minimum brightness never hides the recovery gesture HUD.
        val dimmer = View(this).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            alpha = 0f
        }
        root.addView(dimmer)
        overlay = PlayerChrome(this)
        root.addView(overlay)
        overlay.onCoverageChange = ::placeSubtitles
        overlay.setOnApplyWindowInsetsListener { _, insets ->
            // Keep touch targets clear of the notch without shrinking the video.
            val cutout = insets.displayCutout
            overlay.setCutout(cutout)
            insets
        }
        root.primaryAction = {
            immersive()
            if (!overlay.changingLock) { if (overlay.isShown && !overlay.hiding) overlay.reveal(false) else showControls() }
        }
        feedback = PlayerFeedback(overlay)
        root.addView(feedback)
        skipButton = overlay.skip.apply {
            setOnClickListener {
                val target = skipAt(position()) ?: return@setOnClickListener
                visibility = View.GONE
                mpv.command(arrayOf("seek", target.end.toString(), "absolute+exact"))
                displayTime(target.end)
            }
        }
        root.addView(skipButton)
        overlay.addOnLayoutChangeListener { _,_,_,_,_,_,_,_,_ ->
            if (segments.isNotEmpty() && attached) updateSkip(position())
        }
        fun View.action(run: () -> Unit) {
            setOnClickListener { showControls(); run() }
        }
        overlay.lock.action { tapSeek.reset(); feedback.clear(); overlay.setControlLock(!overlay.locked) }
        val sizes = listOf("Best fit", "Stretch", "Crop", "100%")
        fun resize(index: Int) {
            pinch.reset()
            scale = index
            mpv.setPropertyBoolean("keepaspect",index != 1)
            mpv.setPropertyDouble("panscan",if (index == 2) 1.0 else 0.0)
            mpv.setPropertyString("video-unscaled",if (index == 3) "yes" else "no")
            overlay.fit.setImageResource(listOf(R.drawable.ic_material_round_fit_screen,R.drawable.ic_material_round_aspect_ratio,
                R.drawable.ic_material_round_crop_landscape,R.drawable.ms_width_wide)[index])
            feedback.message(sizes[index])
        }
        overlay.fit.action { resize((scale+1)%sizes.size) }
        overlay.fit.setOnLongClickListener {
            panel("Video size") { options(sizes,scale,choose = ::resize) }
            true
        }
        overlay.clock.action {
            showRemaining = !showRemaining
            renderClock(overlay.timelineClock.position(SystemClock.uptimeMillis()))
        }
        overlay.decoder.action { decoders() }
        overlay.queue.action {
            panel("Now playing", wideRows = local != null) {
                val queue = local
                if (queue != null) playlist(queue,::playItem,::queueState)
                else if (request.episodes.labels.isNotEmpty()) {
                    val menu = request.episodes
                    episodeRows(menu, playbackFraction(position(),duration)) { pick("episode", menu, it) }
                }
                else options(listOf(overlay.heading.text.toString()),0) {}
            }
        }
        overlay.previous.action { neighbor(-1) }
        overlay.next.action { neighbor(1) }
        overlay.repeat.action {
            local?.let {
                it.repeat = (it.repeat+1)%3
                feedback.message(listOf("Repeat off","Repeat one","Repeat all")[it.repeat])
                queueState()
            }
        }
        overlay.shuffle.action { local?.shuffle(); queueState() }
        overlay.headphones.action {
            if (playbackService == null || mediaState != "loaded") return@action
            backgroundAudio = true
            mpv.setPropertyBoolean("pause",false)
            publishPlayback()
            if (!moveTaskToBack(true)) backgroundAudio = false
        }
        overlay.pip.action {
            overlay.visibility = View.INVISIBLE
            if (!runCatching { enterPictureInPictureMode(android.app.PictureInPictureParams.Builder().build()) }
                    .getOrDefault(false)) {
                showControls()
                Toast.makeText(this,"Picture in picture unavailable",Toast.LENGTH_SHORT).show()
            }
        }
        overlay.back.action { finish() }
        overlay.audio.action { chooseTrack(true) }
        overlay.subs.action { chooseTrack(false) }
        overlay.toggle.action { mpv.command(arrayOf("cycle", "pause")) }
        overlay.rotate.action {
            orientation.rotate(resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE)
            applyOrientation()
        }
        overlay.rotate.setOnLongClickListener {
            panel("Rotation for this session") {
                val modes = RotationMode.values()
                options(modes.map { it.label },sessionRotation.ordinal) { i ->
                    sessionRotation = modes[i]
                    orientation.select(sessionRotation)
                    applyOrientation()
                    feedback.message(sessionRotation.label)
                }
            }
            true
        }
        overlay.quality.action {
            panel("Qualities") {
                fun refresh(live:MenuItems) {
                    val groups = live.groups(videoVariants(),mpv.getPropertyInt("vid"),mpv.getPropertyInt("height"))
                    qualities(groups) { target ->
                        if (target.videoId != null) {
                            mpv.setPropertyString("vid",target.videoId)
                            nativeSelection = target.label
                        }
                        else if (live.accepts(target.index)) pick(request.mirrorAction,live,target.index)
                    }
                }
                refresh(request.mirrors)
                updateMirrors = ::refresh
            }
        }
        overlay.options.action {
            val hidden = overlay.overflow
            panel(getString(R.string.player_options)) {
                playerOptions(binge,skipEnabled,hidden,{ binge = it },{
                    skipEnabled = it
                    sendSkipRanges()
                    updateSkip(position())
                },overlay::invokeTool) {
                    val route = when {
                        remote -> request.transport
                        isNetworkStream -> "Direct"
                        else -> "Local"
                    }
                    stats.read(mpv).rows(request.mirrors.sources().current, route,
                        if (mediaState == "loaded") mpv.bufferSeconds() else null)
                }
            }
        }
        overlay.chapters.action {
            val items = chapters
            val source = orientation
            if (items.isNotEmpty() && mediaState == "loaded") {
                choices(R.string.chapters, items.map { time(it.start) + "   " + it.title },
                    currentChapter(items,position())) { index ->
                    if (source === orientation && mediaState == "loaded") seek(items[index].start)
                }
            }
        }
        overlay.speed.contentDescription = "Playback speed · Hold for options"
        overlay.resetSpeed.action {
            mpv.setPropertyDouble("speed",1.0)
            overlay.showSpeed(1.0)
            feedback.message("1×")
        }
        overlay.speed.action {
            val rate = nextPlaybackRate(mpv.getPropertyDouble("speed") ?: 1.0)
            mpv.setPropertyDouble("speed",rate)
            overlay.showSpeed(rate)
            feedback.message("${rate}×")
        }
        overlay.speed.setOnLongClickListener {
            panel("Select playback speed") {
                val track = localAudioIndex()
                speed(mpv.getPropertyDouble("speed") ?: 1.0) { mpv.setPropertyDouble("speed",it) }
                line(48,8).addView(dev.anyplay.webview.AnyplaySwitch(context,palette).apply {
                    setText(R.string.skip_silence)
                    textSize = 14f
                    setTextColor(ink)
                    isChecked = scanner != null
                    isEnabled = track >= 0
                    alpha = if (isEnabled) 1f else .48f
                    setOnCheckedChangeListener { _,checked -> if (checked) startScan(track) else stopScan() }
                },LinearLayout.LayoutParams(-1,-1))
            }
            true
        }
        volumeControlStream = AudioManager.STREAM_MUSIC
        var initial = 0f
        fun adjust(volume: Boolean, delta: Float, first: Boolean) {
            val level = if (volume) {
                if (first) initial = volumeSteps.current()/100f
                volumeSteps.set(((initial+delta)*100).roundToInt())/100f
            } else {
                if (first) initial = window.attributes.screenBrightness.takeIf { it >= 0 } ?: systemBrightness()
                val target = (initial + delta).coerceIn(0f, 1f)
                window.attributes = window.attributes.apply { screenBrightness = target }
                dimmer.alpha = videoDimAlpha(target)
                target
            }
            feedback.level(volume,level,if (volume) volumeSteps.ceiling else 100)
        }
        val gestures = PlayerGestures(root, ::position, { duration }, { origin, target -> scrub(origin, target) }, ::endScrub, ::adjust,
            {
                tapSeek.reset()
                val pause = mpv.getPropertyBoolean("pause") == false
                mpv.setPropertyBoolean("pause",pause)
                feedback.transport(pause)
                if (overlay.isShown && !overlay.hiding) showControls()
            },
            { down ->
                if (down && prefs.getBoolean("hold",true) && mpv.getPropertyBoolean("pause") == false) {
                    holdSpeed = mpv.getPropertyDouble("speed") ?: 1.0
                    mpv.setPropertyDouble("speed",2.0)
                    overlay.visibility = View.INVISIBLE
                    feedback.clear()
                    feedback.boost(true)
                } else if (!down) {
                    holdSpeed?.let {
                        mpv.setPropertyDouble("speed",it)
                        holdSpeed = null
                        feedback.boost(false)
                    }
                }
            }, { event ->
                if (attached && mediaState=="loaded") pinch.handle(event,root.width,root.height,{
                    val w = mpv.getPropertyInt("video-params/dw") ?: 0
                    val h = mpv.getPropertyInt("video-params/dh") ?: 0
                    if ((mpv.getPropertyInt("video-params/rotate") ?: 0)%180==0) w to h else h to w
                },scale)
            }) { forward ->
            if (attached && mediaState == "loaded") {
                val end = mpv.getPropertyDouble("duration") ?: duration
                if (end > 0) {
                    val origin = position()
                    val (target, amount) = tapSeek.jump(forward,SystemClock.uptimeMillis(),origin,end)
                    userSeek(origin,target,end)
                    displayTime(target)
                    feedback.clear()
                    feedback.tap.show(amount)
                }
            }
        }
        root.setOnTouchListener { view, event ->
            if (overlay.locked) {
                if (event.actionMasked == MotionEvent.ACTION_UP) view.performClick()
                true
            } else gestures.handle(event)
        }
        overlay.timeline.apply {
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                private var initialTouch = false

                override fun onProgressChanged(v: SeekBar, n: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val target = duration*n/v.max
                    if (v.isPressed || dragging) {
                        // Touch-down changes progress even for a stationary tap.
                        // Wait for movement before asking mpv for a preview.
                        scrub(dragOrigin, target, preview = !initialTouch)
                        initialTouch = false
                    } else if (duration > 0) userSeek(position(),target)
                    v.invalidate()
                }
                override fun onStartTrackingTouch(v: SeekBar) {
                    dragOrigin = position()
                    initialTouch = true
                    scrub(dragOrigin, duration*v.progress/v.max, preview = false)
                }
                override fun onStopTrackingTouch(v: SeekBar) { endScrub(true) }
            })
        }
        try {
            if (!remote && isNetworkStream) {
                val uri = checkNotNull(intent.data)
                val validated = dev.anyplay.webview.validateNetworkUrl(uri.toString())
                    ?: error("Invalid stream URL")
                videoTitle = intent.getStringExtra("title")?.takeIf { it.isNotBlank() }
                    ?: uri.lastPathSegment?.takeIf { it.isNotBlank() }
                    ?: uri.host.orEmpty()
                local = QueueVideo(android.net.Uri.parse(validated), videoTitle, 0).let { LocalQueue(listOf(it), it) }
            } else if (!remote) {
                val uri = checkNotNull(intent.data)
                file = checkNotNull(contentResolver.openFileDescriptor(uri, "r"))
                val column = android.provider.OpenableColumns.DISPLAY_NAME
                videoTitle = runCatching {
                    contentResolver.query(uri, arrayOf(column), null, null, null)?.use {
                        if (it.moveToFirst()) it.getString(0) else null
                    }
                }.getOrNull().orEmpty()
                val items = PlayerLaunch.pendingQueue
                PlayerLaunch.pendingQueue = emptyList()
                val current = items.find { it.uri == uri }
                if (videoTitle.isBlank()) videoTitle = current?.name ?: uri.lastPathSegment.orEmpty()
                local = if (current == null) QueueVideo(uri,videoTitle,0).let { LocalQueue(listOf(it),it) }
                    else LocalQueue(items,current)
            }
            overlay.configure(remote,
                packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE) && prefs.getBoolean("pip",true),
                prefs.getBoolean("background",true),(local?.items?.size ?: 0)>1)
            queueState()
            mpv = checkNotNull(MPVLib.create(applicationContext))
            subtitles = SubtitleSession(this,mpv,extraFiles,::placeSubtitles)
            val files = MpvFiles(this)
            val custom = files.options()
            skipEnabled = files.enabled("skip")
            customKeys = files.enabled("input.conf") || skipEnabled || files.scripts.any(files::enabled)
            // AudioTrack avoids AAudio's synchronous wait for a pending start
            // during repeated seek resets. Leave driver probing enabled.
            val audioOutput = if (prefs.getBoolean("lowLatencyAudio",false)) {
                mapOf("ao" to "aaudio,", "aaudio-performance-mode" to "low-latency")
            } else emptyMap()
            (mapOf("vo" to "gpu", "gpu-context" to "android", "opengl-es" to "yes",
                "hwdec" to (prefs.getString("hwdec",null) ?: DIRECT_DECODER), "idle" to "yes", "keep-open" to "yes",
                "ytdl" to "no",
                "sub-use-margins" to "yes", "sub-ass-force-margins" to "no",
                "audio-pitch-correction" to if (prefs.getBoolean("pitch",true)) "yes" else "no",
                "audio-channels" to if (prefs.getBoolean("stereo",false)) "stereo" else "auto-safe",
                "sub-scale-by-window" to "yes",
                "sub-scale-with-window" to "yes",
                "sub-auto" to "no", "audio-file-auto" to "no", "tls-verify" to "yes",
                "tls-ca-file" to trustBundle()).filterKeys { it !in subtitles.settings.overrides } + subtitles.defaults() + audioOutput + custom).forEach { (key, value) ->
                mpv.setOptionString(key, value)
            }
            if (prefs.getBoolean("boost",false)) mpv.setOptionString("volume-gain-max","6.1")
            if (isNetworkStream) {
                intent.getStringExtra("referer")?.let { dev.anyplay.webview.sanitizeHeaderValue(it) }
                    ?.takeIf { it.isNotEmpty() }?.let { mpv.setOptionString("referrer", it) }
                intent.getStringExtra("userAgent")?.let { dev.anyplay.webview.sanitizeHeaderValue(it) }
                    ?.takeIf { it.isNotEmpty() }?.let { mpv.setOptionString("user-agent", it) }
            }
            val language = dev.anyplay.webview.formatLanguageList(
                dev.anyplay.webview.parseLanguageList(prefs.getString("alang","").orEmpty())
            )
            if (language.isNotBlank() && !(files.enabled("mpv.conf") && files.read("mpv.conf").lineSequence()
                    .any { it.substringBefore('=').trim().removePrefix("--")=="alang" })) mpv.setOptionString("alang",language)
            // Some HLS masters advertise thumbnail sprite cues as subtitle tracks.
            if (remote || isNetworkStream) {
                mpv.setOptionString("sub-filter-regex-append", "[.](webp|jpg|jpeg|png)#xywh=[0-9]+")
            }
            mpv.addObserver(events)
            mpv.init()
            mpv.observeProperty("current-tracks/sub/codec",MPVLib.MpvFormat.MPV_FORMAT_STRING)
            mpv.observeProperty("sub-text",MPVLib.MpvFormat.MPV_FORMAT_STRING)
            mpv.observeProperty("pause",MPVLib.MpvFormat.MPV_FORMAT_FLAG)
            mpv.observeProperty("speed",MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
            mpv.observeProperty("paused-for-cache",MPVLib.MpvFormat.MPV_FORMAT_FLAG)
            mpv.observeProperty("seeking",MPVLib.MpvFormat.MPV_FORMAT_FLAG)
        } catch (_: Exception) {
            Toast.makeText(this, "Cannot open player or video", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        serviceBound = bindService(android.content.Intent(this,PlaybackService::class.java),connection,BIND_AUTO_CREATE)
        surface.holder.addCallback(this)
        setContentView(root)
        showControls()
        main.post(tick)
    }

    private fun systemBrightness(): Float {
        // Some Android 10 devices expose 12-bit brightness in Settings.
        val value = android.provider.Settings.System.getInt(contentResolver,
            android.provider.Settings.System.SCREEN_BRIGHTNESS, 128)
        val maximum = runCatching {
            val id = resources.getIdentifier("config_screenBrightnessSettingMaximum", "integer", "android")
            resources.getInteger(id)
        }.getOrNull()?.takeIf { it >= value && it > 0 } ?: if (value > 255) 4095 else 255
        return (value.toFloat() / maximum).coerceIn(0f, 1f)
    }

    private fun applyOrientation() {
        val video = orientation
        overlay.rotationMode(video.selection)
        val target = when (video.mode) {
            null -> return
            VideoOrientation.Mode.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            VideoOrientation.Mode.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            VideoOrientation.Mode.SYSTEM -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        if (requestedOrientation != target) requestedOrientation = target
    }

    private fun sendSkipRanges() {
        val ranges = if (skipEnabled && chapterSource === orientation) skipRanges(chapters,duration) else "[]"
        mpv.command(arrayOf("script-message-to","anyplay_skip","anyplay-ranges",ranges))
    }

    override fun onPictureInPictureModeChanged(active: Boolean, config: Configuration) {
        super.onPictureInPictureModeChanged(active,config)
        if (active) {
            overlay.visibility = View.INVISIBLE
            skipButton.visibility = View.GONE
        } else showControls()
    }

    private val trackWorker = java.util.concurrent.Executors.newSingleThreadExecutor()
    @Volatile private var request = MediaRequest()

    private var usedTrackWorker = false
    private fun attachTracks(source: VideoOrientation) {
        if (request.tracks.isEmpty() || trackWorker.isShutdown) return
        usedTrackWorker = true
        val tracks = request.orderedTracks(prefs.getString("alang", "").orEmpty(), subtitles.settings.language)
        trackWorker.execute {
            for (track in tracks) {
                if (trackWorker.isShutdown || source !== orientation || mediaState != "loaded") break
                mpv.command(track.command())
            }
        }
    }

    @Volatile private var pendingChoice: JSONObject? = null

    private fun pick(kind: String, menu: MenuItems, index: Int) {
        if (!menu.accepts(index) || pendingChoice != null || mediaState != "loaded") return
        if (bridge.current() == null) {
            feedback.message("Reconnect the CLI to switch")
            return
        }
        menuPlayback?.userPlayback()
        mpv.setPropertyBoolean("pause", true)
        pendingChoice = JSONObject().put("kind", kind).put("index", index)
        feedback.message("Opening " + menu.labels[index], 2500)
    }

    private fun neighbor(step: Int) {
        if (remote) request.episodes.let { pick("episode", it, it.current + step) }
        else local?.neighbor(step)?.let(::playItem)
    }

    private fun queueState() {
        val q = local
        val menu = request.episodes
        overlay.queueState(q?.neighbor(-1) != null || menu.accepts(menu.current - 1),
            q?.neighbor(1) != null || menu.accepts(menu.current + 1),q?.repeat ?: 0,q?.shuffled == true)
    }

    private fun playItem(item: QueueVideo) {
        val q = local ?: return
        val next = runCatching { contentResolver.openFileDescriptor(item.uri,"r") }.getOrNull()
        if (next == null) {
            Toast.makeText(this,"Video unavailable",Toast.LENGTH_SHORT).show()
            return
        }
        save()
        trackDialog?.dismiss()
        stopScan()
        val old = file
        file = next
        q.current = item
        intent.data = item.uri
        recordedLocal = false
        orientation = VideoOrientation(sessionRotation)
        videoTitle = item.name
        duration = 0.0
        queueState()
        val resume = prefs.getBoolean("resume",true)
        load("fd://"+next.fd,if (resume) progress.getFloat(item.uri.toString(),0f).toDouble() else 0.0)
        old?.close()
        extraFiles.forEach { it.close() }
        extraFiles.clear()
    }

    private var updateMirrors: ((MenuItems) -> Unit)? = null

    private fun panel(title: String, wideRows: Boolean = false, subtitleMenu: Boolean = false, build: PlayerChoices.() -> Unit) {
        trackDialog?.dismiss()
        overlay.visibility = View.INVISIBLE
        overlay.showSkip(null,false)
        placeSubtitles()
        val source = orientation
        val session = MenuPlayback(mpv,surface,feedback::followVideo) { source===orientation && mediaState=="loaded" && !isDestroyed }
        menuPlayback = session
        val pausePolicy = prefs.getString("pauseMenus",null)
        if (subtitleMenu) {
            // Only pause immediately on "Always"; default "Subtitles only" pauses when entering the Appearance tab.
            session.open(pausePolicy=="Always")
            session.pauseOnAppearance = pausePolicy!="Never" && pausePolicy!="Always"
        } else {
            session.open(pauseForMenu(pausePolicy,false))
        }
        trackDialog = PlayerChoices(this,title,wideRows).apply {
            if (subtitleMenu) {
                onDock = session::dock
                onClosing = session::beginClose
                onDrag = session::dragProgress
                onSettle = session::settle
            }
            build()
            onClosed = {
                val active = started && !isFinishing && !isDestroyed && !backgroundAudio && pickerSource==null
                if (session === menuPlayback) updateMirrors = null
                session.close(active)
                if (session===menuPlayback) menuPlayback = null
                if (active) showControls()
            }
            show()
        }
    }

    private fun choices(title: Int, labels: List<String>, selected: Int, choose: (Int) -> Unit) {
        panel(getString(title)) { options(labels,selected,choose = choose) }
    }

    private fun decoders() = panel("Select decoders") {
        connectedTabs(listOf("Video","Audio")) { tab ->
            if (tab == 1) {
                options(listOf("SW · FFmpeg"),0,listOf(mpv.getPropertyString("audio-codec-name") ?: "No audio track")) {}
            } else {
                options(listOf("HW+","HW","Auto","SW"),decoderModes.indexOf(mpv.getPropertyString("hwdec")),
                    listOf("Direct hardware decoding","Hardware decoding with frame copying",
                        "Automatic hardware or software decoding","FFmpeg software decoding")) {
                    mpv.setPropertyString("hwdec",decoderModes[it])
                }
            }
        }
    }

    private var nativeSelection: String? = null
    private fun videoVariants(): List<Pair<Int, String>> {
        val count = (mpv.getPropertyInt("track-list/count") ?: 0).coerceIn(0, 512)
        return (0 until count).mapNotNull { index ->
            val key = "track-list/$index"
            if (mpv.getPropertyString("$key/type") != "video" ||
                mpv.getPropertyBoolean("$key/albumart") == true) return@mapNotNull null
            val id = mpv.getPropertyInt("$key/id") ?: return@mapNotNull null
            val height = mpv.getPropertyInt("$key/demux-h") ?: return@mapNotNull null
            if (height > 0) id to "${height}p" else null
        }.distinctBy { it.second }
    }

    private fun chooseTrack(audio: Boolean) {
        val type = if (audio) "audio" else "sub"
        val property = if (audio) "aid" else "sid"
        val ids = mutableListOf<String>()
        val labels = mutableListOf<String>()
        val count = mpv.getPropertyInt("track-list/count") ?: 0
        for (index in 0 until count.coerceIn(0, 512)) {
            val key = "track-list/$index"
            if (mpv.getPropertyString("$key/type") != type) continue
            val id = mpv.getPropertyInt("$key/id") ?: continue
            ids.add(id.toString())
            labels.add(trackLabel(mpv.getPropertyString("$key/lang")?.take(90),
                mpv.getPropertyString("$key/title")?.take(90), if (audio) "Audio" else "Subtitle",ids.size))
        }
        ids.add("no")
        labels.add("Disable")
        val name = if (audio) "audio" else "subtitle"
        panel(if (audio) "Select audio track" else "Subtitles",subtitleMenu = !audio) {
            fun tracks() {
                fun trackList() {
                    val activeId = mpv.getPropertyString(property)
                    options(labels,ids.indexOf(activeId).takeIf { it>=0 } ?: ids.lastIndex,closeOnPick = audio) {
                        if (audio) {
                            stopScan()
                            mpv.setPropertyString(property,ids[it])
                        } else subtitles.select(ids[it])
                    }
                }
                trackList()
                action("Open local $name") {
                    resumeAfterPicker = menuPlayback?.shouldResume==true || mpv.getPropertyBoolean("pause")==false
                    pickerSource = orientation
                    dismiss()
                    val pick = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(android.content.Intent.CATEGORY_OPENABLE)
                        .setType(if (audio) "audio/*" else "*/*")
                    try { startActivityForResult(pick,if (audio) 101 else 102) }
                    catch (_: android.content.ActivityNotFoundException) {
                        finishPicker()
                        Toast.makeText(context,"Files unavailable",Toast.LENGTH_SHORT).show()
                    }
                }
                if (audio) {
                    adjustment(TrackAdjustment.DELAY,mpv.getPropertyDouble("audio-delay") ?: 0.0) {
                        mpv.setPropertyDouble("audio-delay",it)
                    }
                } else {
                    adjustment(TrackAdjustment.SIZE,(mpv.getPropertyDouble("sub-scale") ?: 1.0)*100,subtitles::size)
                    adjustment(TrackAdjustment.DELAY,mpv.getPropertyDouble("sub-delay") ?: 0.0,subtitles::adjustDelay)
                    adjustment(TrackAdjustment.SPEED,mpv.getPropertyDouble("sub-speed") ?: 1.0,subtitles::adjustSpeed)
                }
            }
            if (audio) tracks() else {
                val session = checkNotNull(menuPlayback)
                val history = dev.anyplay.webview.SubtitleHistory(subtitles.settings)
                fun command(iconRes: Int, title: String) = android.widget.ImageButton(context).apply {
                    setImageResource(iconRes)
                    setColorFilter(ink)
                    scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                    val pad = dp(12)
                    setPadding(pad,pad,pad,pad)
                    contentDescription = title
                    background = null
                    pressFeedback(24)
                    header.addView(this,LinearLayout.LayoutParams(dp(48),dp(48)))
                }
                val undo = command(dev.anyplay.webview.R.drawable.ic_material_round_undo,"Undo")
                val redo = command(dev.anyplay.webview.R.drawable.ic_material_round_redo,"Redo")
                fun refresh() {
                    undo.isEnabled = history.canUndo
                    redo.isEnabled = history.canRedo
                    undo.alpha = if (undo.isEnabled) 1f else .35f
                    redo.alpha = if (redo.isEnabled) 1f else .35f
                }
                fun showStyle() {
                    subtitleAppearance { history.commit(); refresh() }
                    refresh()
                }
                listOf(undo,redo).forEach { button ->
                    button.setOnClickListener {
                        history.move(button===redo)
                        subtitles.restyle()
                        showStyle()
                    }
                }
                connectedTabs(listOf("Tracks","Appearance")) { tab ->
                    session.appearance(tab==1)
                    editing(tab==1)
                    undo.visibility = if (tab==1) View.VISIBLE else View.GONE
                    redo.visibility = undo.visibility
                    if (tab==0) tracks() else showStyle()
                }
                subtitleNavigation(session,::time)
            }
        }
    }

    private fun PlayerChoices.subtitleAppearance(commit: () -> Unit) {
        lateinit var controls: dev.anyplay.webview.SubtitleControls
        fun rebuild() {
            val y = scroll.scrollY
            rows.removeAllViews()
            controls.appearance(true)
            scroll.post { if (previewArea.isShown) scroll.scrollTo(0,y) }
        }
        controls = dev.anyplay.webview.SubtitleControls(this@PlayerActivity,
            palette,rows,subtitles.settings,
            subtitles::restyle,::rebuild,commit)
        rebuild()
    }

    private fun placeSubtitles() {
        if (::subtitles.isInitialized && mediaState=="loaded" && !isDestroyed)
            subtitles.place(overlay,surface.width,surface.height)
    }

    private fun finishPicker() {
        if (pickerSource===orientation && resumeAfterPicker && mediaState=="loaded" && started && !isFinishing)
            mpv.setPropertyBoolean("pause",false)
        pickerSource = null
        resumeAfterPicker = false
        if (started) showControls()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        val source = pickerSource
        finishPicker()
        if (resultCode != RESULT_OK || source !== orientation) return
        val uri = data?.data ?: return
        if (uri.scheme != "content") return
        val fd = runCatching { contentResolver.openFileDescriptor(uri,"r") }.getOrNull()
        if (fd == null) {
            Toast.makeText(this,"Cannot open track",Toast.LENGTH_SHORT).show()
            return
        }
        if (requestCode == 101) {
            stopScan()
            extraFiles.add(fd)
            mpv.command(arrayOf("audio-add","fd://"+fd.fd,"select"))
        } else subtitles.picked(uri,fd)
    }

    private fun trustBundle(): String {
        val pem = java.io.File(cacheDir, "mpv-roots.pem")
        val store = java.security.KeyStore.getInstance("AndroidCAStore").apply { load(null) }
        pem.bufferedWriter().use { writer ->
            for (alias in store.aliases()) {
                if (!alias.startsWith("system:")) continue
                val cert = store.getCertificate(alias) ?: continue
                writer.appendLine("-----BEGIN CERTIFICATE-----")
                writer.appendLine(java.util.Base64.getMimeEncoder().encodeToString(cert.encoded))
                writer.appendLine("-----END CERTIFICATE-----")
            }
        }
        return pem.absolutePath
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        mpv.attachSurface(holder.surface)
        mpv.setPropertyString("vo", "gpu")
        attached = true
        if (remote && started && !bridge.alive()) bridge.attach(handle, "foreground")
        else if (!remote && !loaded) {
            if (isNetworkStream) {
                val extras = intent.getStringExtra("externalMedia")
                if (extras != null) request = MediaRequest.parse(JSONObject(extras), external = true)
                load(intent.data!!.toString(), intent.getDoubleExtra("start", 0.0))
            } else {
                val resume = getSharedPreferences("library", MODE_PRIVATE).getBoolean("resume", true)
                load("fd://"+file!!.fd, if (resume) progress.getFloat(intent.data.toString(), 0f).toDouble() else 0.0)
            }
            loaded = true
        }
    }
    // On some GPU drivers the first swap after a resize still uses the old
    // buffer dimensions. A paused decoder has no next frame to correct it.
    private val repaint = Runnable {
        if (attached && mediaState == "loaded" && mpv.getPropertyBoolean("pause") == true) {
            // Invalidate the OSD twice without seeking, decoding or moving the timeline.
            mpv.command(arrayOf("show-text", "\u200b", "100"))
        }
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        mpv.setPropertyString("android-surface-size", "${width}x$height")
        main.removeCallbacks(repaint)
        main.postDelayed(repaint, 250)
    }
    override fun surfaceDestroyed(holder: SurfaceHolder) {
        if (!attached) return
        // A resize can replace the surface while the Activity stays started.
        // Keep the controller and timeline alive until onStop.
        save()
        mpv.setPropertyString("vo", "null")
        mpv.detachSurface()
        attached = false
    }
    private fun position() = mpv.getPropertyDouble("time-pos") ?: 0.0
    private fun seek(seconds: Double) {
        mpv.command(arrayOf("seek", seconds.coerceAtLeast(0.0).toString(), "absolute"))
    }
    private fun load(source: String, start: Double, supplied: List<Chapter> = emptyList()) {
        require(start.isFinite() && start >= 0)
        announcedSegment = null
        stats.reset()
        mediaState = "loading"
        // A local launch already has its own orientation session. Preserve any
        // tap made while the surface starts. A remote replacement is a new video.
        if (remote) {
            suppliedChapters = supplied
            orientation = VideoOrientation(sessionRotation)
        }
        main.post {
            tapSeek.reset()
            nativeSelection = null
            overlay.timeline.buffered = emptyList()
            feedback.clear()
            updateLoading()
            applyOrientation()
        }
        val track = if (remote) "" else subtitles.trackOption()
        mpv.command(arrayOf("loadfile", source, "replace", "-1", "start=$start$track"))
        mpv.setPropertyBoolean("pause", false)
    }

    private fun command(body: JSONObject): JSONObject {
        when (body.getString("action")) {
            "pause","resume" -> main.post { menuPlayback?.userPlayback() }
            "seek" -> main.post { menuPlayback?.manual() }
        }
        when (body.getString("action")) {
            "play" -> {
                val source = Playback.source(body.getString("url"))
                val media = MediaRequest.parse(body)
                require(body.optDouble("start", 0.0).let { it.isFinite() && it >= 0 })
                pendingChoice = null
                request = media
                binge = body.opt("binge") as? Boolean
                mpv.setPropertyString("http-header-fields", if (media.origin.isEmpty()) "" else "Origin: " + media.origin)
                mpv.setPropertyString("referrer", media.referer)
                mpv.setPropertyString("user-agent", media.agent.ifEmpty { "libmpv" })
                videoTitle = body.optString("title").take(240).replace('\n', ' ')
                main.post { trackDialog?.dismiss(); queueState() }
                load(source, body.optDouble("start", 0.0), readChapters(body))
            }
            "pause", "resume" -> mpv.setPropertyBoolean("pause", body.getString("action") == "pause")
            "seek" -> seek(body.getDouble("seconds"))
            "sub-add", "audio-add" -> mpv.command(arrayOf(body.getString("action"), Playback.source(body.getString("url")), "select"))
            "stop" -> {
                mpv.command(arrayOf("stop"))
                mediaState = "idle"
                main.post { updateLoading(); publishPlayback() }
            }
            "close" -> main.post { finish() }
            "osd" -> {
                val text = body.getString("text").take(300)
                val timeout = body.optLong("duration_ms", 2500).coerceIn(250, 10000)
                main.post { feedback.message(text, timeout) }
            }
            "status" -> if (body.has("mirrors")) {
                val menu = MediaRequest.readMenu(body, "mirrors", 128)
                request = request.copy(mirrors = menu)
                main.post { if (request.mirrors === menu) updateMirrors?.invoke(menu) }
            }
            else -> throw IllegalArgumentException()
        }
        val media = mediaState
        val status = JSONObject().put("media", media).put("binge",binge).put("position", position())
            .put("duration", mpv.getPropertyDouble("duration") ?: 0.0)
            .put("audio", mpv.getPropertyString("aid")).put("subtitle", mpv.getPropertyString("sid"))
            .put("paused", mpv.getPropertyBoolean("pause")).put("eof", mpv.getPropertyBoolean("eof-reached"))
        // Only report properties of the loaded file. During replacement libmpv
        // can still expose the previous file's timeline and cache.
        if (media == "loaded" && body.getString("action") == "status") {
            status.put("choice", pendingChoice)
                .put("transport", request.transport)
                .put("video", mpv.getPropertyInt("vid"))
                .put("height", mpv.getPropertyInt("height"))
            if (body.optBoolean("inspect_tracks")) {
                status.put("stats", stats.read(mpv).report())
                status.put("variants", org.json.JSONArray(videoVariants().map { it.second }))
            }
            status.put("buffering", mpv.getPropertyBoolean("paused-for-cache"))
                .put("seeking", mpv.getPropertyBoolean("seeking"))
                .put("idle", mpv.getPropertyBoolean("core-idle"))
                .put("speed", mpv.getPropertyDouble("speed")?.takeIf { it.isFinite() && it > 0 })
                .put("cache_seconds", mpv.bufferSeconds())
        }
        return status
            .put("remote", remote)
            .put("lifecycle", if (started) "foreground" else "background")
    }

    private val temporaryPlayback get() = intent.getBooleanExtra("temporary",false)
    private fun save() {
        if (temporaryPlayback) return
        if (remote || isNetworkStream || (!attached && !backgroundAudio) || mediaState != "loaded") return
        val seconds = menuPlayback?.origin ?: mpv.getPropertyDouble("time-pos") ?: return
        val done = mpv.getPropertyBoolean("eof-reached") == true
        progress.edit().putBoolean("seen:" + intent.data,true)
            .putLong("played:" + intent.data,System.currentTimeMillis())
            .putFloat(intent.data.toString(), if (done) 0f else seconds.toFloat()).apply()
    }
    private fun time(seconds: Double): String {
        val n = seconds.toInt().coerceAtLeast(0)
        return if (n < 3600) "%02d:%02d".format(n/60,n%60)
            else "%d:%02d:%02d".format(n/3600,n/60%60,n%60)
    }
    @Volatile private var suppliedChapters = emptyList<Chapter>()
    private var embeddedChapters = emptyList<Chapter>()
    private var chapters = emptyList<Chapter>()
    private var chapterCount = -1
    private var chapterDuration = 0.0
    private var chapterSource: VideoOrientation? = null

    private fun updateChapters(video: VideoOrientation) {
        val count = if (mediaState == "loaded")
            (mpv.getPropertyInt("chapter-list/count") ?: 0).coerceIn(0,1024) else 0
        val changed = chapterSource !== video || count != chapterCount
        if (!changed && chapterDuration == duration) return
        if (changed) {
            embeddedChapters = (0 until count).mapNotNull { index ->
                val key = "chapter-list/$index"
                val start = mpv.getPropertyDouble("$key/time") ?: return@mapNotNull null
                if (!start.isFinite() || start < 0) return@mapNotNull null
                val title = mpv.getPropertyString("$key/title")?.trim()?.take(120).orEmpty()
                Chapter(start,title.ifBlank { "Chapter ${index+1}" })
            }.sortedBy { it.start }
            chapterSource = video
            chapterCount = count
        }
        chapters = mergeChapters(embeddedChapters, suppliedChapters, duration)
        segments = skipSegments(chapters,duration)
        if (skipEnabled && video === orientation) sendSkipRanges()
        chapterDuration = duration
        overlay.setChapterMarks(chapterMarks(chapters,duration), chapters.isNotEmpty())
    }

    private var wasPlaying = false
    private val tick = object : Runnable {
        override fun run() {
            if (attached || backgroundAudio) {
                val q = local
                if (q != null && !dragging && menuPlayback?.origin==null && pickerSource == null && mediaState == "loaded" && mpv.getPropertyBoolean("eof-reached") == true) {
                    if (q.repeat == 1) {
                        seek(0.0)
                        mpv.setPropertyBoolean("pause",false)
                    } else if (prefs.getBoolean("autoplay",true)) {
                        q.neighbor(1)?.let { next ->
                            playItem(next)
                            if (q.current != next) {
                                q.items.remove(next)
                                queueState()
                            }
                        }
                    }
                }
                volumeSteps.current()
                val video = orientation
                if (mediaState == "loaded" && video.pending) {
                    video.detect(mpv.getPropertyInt("video-params/dw") ?: 0,
                        mpv.getPropertyInt("video-params/dh") ?: 0,
                        mpv.getPropertyInt("video-params/rotate") ?: 0)
                    if (!video.pending && video === orientation) applyOrientation()
                }
                duration = mpv.getPropertyDouble("duration") ?: 0.0
                val seconds = position()
                overlay.timeline.buffered = if (mediaState == "loaded" && (remote || isNetworkStream)
                    && overlay.isShown && !awaitingFrame && mpv.getPropertyBoolean("seeking") != true) {
                    stats.read(mpv).spans(seconds, duration, mpv.bufferSeconds())
                } else emptyList()
                if (mediaState == "loaded") updateChapters(video)
                else if (chapterSource != null) {
                    chapterSource = null
                    chapters = emptyList()
                    overlay.setChapterMarks(emptyList(),false)
                }
                if (!temporaryPlayback && !isNetworkStream && !remote && !recordedLocal && mediaState == "loaded") {
                    progress.edit().putString("lastLocal", intent.data.toString()).apply()
                    recordedLocal = true
                }
                val paused = mpv.getPropertyBoolean("pause") == true
                val playing = mediaState == "loaded" && !paused
                if (playing != wasPlaying && overlay.isShown && !overlay.hiding) showControls()
                wasPlaying = playing
                overlay.update(paused)
                updateSkip(seconds)
                val title = videoTitle.ifBlank {
                    if (remote && bridge.current() == null) "Waiting for a client" else getString(R.string.app_name)
                }
                overlay.showTitle(title,request.episodes)
                if (remote || isNetworkStream) {
                    val menu = request.mirrors
                    val height = mpv.getPropertyInt("height")
                    val badge = if (mediaState != "loaded") null else if (menu.labels.isEmpty())
                        height?.takeIf { it > 0 }?.let { "${it}p" }
                    else nativeSelection ?: menu.qualities(emptyList(),null,height).current ?: "Quality"
                    overlay.showQuality(badge)
                }
                val rate = mpv.getPropertyDouble("speed") ?: 1.0
                if (!dragging && !awaitingFrame) {
                    displayTime(seconds, if (started && playing && !cachePaused) rate else 0.0)
                }
                if (overlay.coveredHeight()>0) placeSubtitles()
                overlay.showSpeed(rate)
                if (!dragging) publishPlayback()
                val decoder = decoderBadge(mpv.getPropertyString("hwdec-current"))
                if (overlay.decoder.text != decoder) overlay.decoder.text = decoder
                if (!dragging && SystemClock.elapsedRealtime() - lastSave > 5000) {
                    save()
                    lastSave = SystemClock.elapsedRealtime()
                }
            }
            main.postDelayed(this, 500)
        }
    }
    override fun onDestroy() {
        thumbnailTask?.cancel(true)
        artworkWorker.shutdownNow()
        playbackService?.detach(this)
        if (serviceBound) unbindService(connection)
        playbackService = null
        menuPlayback?.close(false)
        trackDialog?.dismiss()
        stopScan()
        main.removeCallbacksAndMessages(null)
        if (remote && ::mpv.isInitialized) {
            bridge.recordFinalPlayback(
                handle,
                JSONObject()
                    .put("position", position())
                    .put("duration", mpv.getPropertyDouble("duration") ?: 0.0)
                    .put("eof", mpv.getPropertyBoolean("eof-reached") == true)
                    .put("media", mediaState),
            )
        }
        bridge.detach(handle)
        save()
        attached = false
        if (::subtitles.isInitialized) subtitles.close()
        // A network audio-add/sub-add may still be returning from native code.
        if (::mpv.isInitialized && usedTrackWorker) {
            trackWorker.execute { mpv.destroy() }
        } else if (::mpv.isInitialized) mpv.destroy()
        trackWorker.shutdown()
        extraFiles.forEach { it.close() }
        file?.close()
        super.onDestroy()
    }
}
