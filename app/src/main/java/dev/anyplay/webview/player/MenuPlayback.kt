package dev.anyplay.webview.player

import android.os.Handler
import android.os.Looper
import android.view.SurfaceView
import dev.anyplay.webview.Ui
import dev.anyplay.webview.motionStyle
import dev.jdtech.mpv.MPVLib

internal val menuPauseOptions = listOf("Subtitles only","Never","Always")
internal fun pauseForMenu(policy: String?, subtitles: Boolean) =
    policy=="Always" || (policy!="Never" && subtitles)

/** A single session owns the pause and any temporary subtitle seek across tab changes. */
internal class MenuPlayback(private val mpv: MPVLib, private val surface: SurfaceView,
                            private val followCenter: ((tx: Float, ty: Float, durationMs: Long, interpolator: android.animation.TimeInterpolator?) -> Unit)? = null,
                            private val current: () -> Boolean) {
    private val handler = Handler(Looper.getMainLooper())
    private var resume = false
    private var pausedForAppearance = false
    var pauseOnAppearance = false
    private var closed = false
    private var closeStarted = false
    private var docked = false
    var origin: Double? = null
        private set
    private var editing = false
    private var dockWidth = 0
    private var dockHeight = 0
    private var left = false
    private var notifyPause: ((Boolean) -> Unit)? = null
    private fun paused() = mpv.getPropertyBoolean("pause")==true
    private fun hasText() = !mpv.getPropertyString("sub-text").isNullOrBlank()
    fun open(autoPause: Boolean) {
        resume = autoPause && !paused()
        if (resume) mpv.setPropertyBoolean("pause",true)
    }
    fun changed(paused: Boolean) { notifyPause?.invoke(paused) }
    fun observe(callback: (Boolean) -> Unit) {
        notifyPause = callback
        changed(paused())
    }
    val shouldResume get() = resume
    fun userPlayback() {
        manual()
        resume = false
        pausedForAppearance = false
    }
    fun manual() {
        handler.removeCallbacksAndMessages(null)
        origin = null
    }
    val duration get() = if (!closed && current() && mpv.getPropertyBoolean("seekable")!=false)
        mpv.getPropertyDouble("duration") ?: 0.0 else 0.0
    val position get() = if (!closed && current()) mpv.getPropertyDouble("time-pos") ?: 0.0 else 0.0
    fun seekTo(target: Double) {
        val length = duration
        if (length<=0) return
        manual()
        mpv.command(arrayOf("seek",target.coerceIn(0.0,length).toString(),"absolute+exact"))
    }
    fun toggle() {
        if (!current()) return
        userPlayback()
        mpv.command(arrayOf("cycle","pause"))
    }
    fun navigate(step: Int) {
        if (!current()) return
        manual()
        mpv.command(arrayOf("sub-seek",step.toString()))
    }
    private fun restore() {
        handler.removeCallbacksAndMessages(null)
        if (current()) origin?.let { mpv.command(arrayOf("seek",it.toString(),"absolute+exact")) }
        origin = null
    }
    fun appearance(active: Boolean) {
        if (editing==active) return
        editing = active
        docked = active && !closed
        fit()
        if (!active) {
            restore()
            if (pausedForAppearance) {
                if (current() && paused()) mpv.setPropertyBoolean("pause",false)
                pausedForAppearance = false
                resume = false
            }
            return
        }
        if (pauseOnAppearance && current() && !paused()) {
            pausedForAppearance = true
            resume = true
            mpv.setPropertyBoolean("pause",true)
        }
        if (!current() || !paused() || hasText() || mpv.getPropertyInt("sid")==null ||
            mpv.getPropertyBoolean("seekable")==false) return
        origin = mpv.getPropertyDouble("time-pos") ?: return
        mpv.command(arrayOf("sub-seek","-1"))
        // Some embedded tracks only expose cues that have already been decoded.
        fun checkCue(next: Boolean, attempts: Int = 0) {
            handler.postDelayed({
                if (!current() || origin==null || hasText()) return@postDelayed
                if (mpv.getPropertyBoolean("seeking")==true && attempts<8) checkCue(next,attempts+1)
                else if (next) {
                    mpv.command(arrayOf("sub-seek","1"))
                    checkCue(false)
                } else restore()
            },250L)
        }
        checkCue(true)
    }
    fun dock(width: Int,height: Int,rtl: Boolean) {
        dockWidth = width
        dockHeight = height
        left = rtl
        if (docked && !closed) fit()
    }
    private fun dockedTransform(): Triple<Float, Float, Float>? {
        val w = surface.width
        val h = surface.height
        if (w<=0 || h<=0) return null
        val dx = dockWidth.toFloat()
        val dy = dockHeight.toFloat()
        // Existing letterboxing is already free space, especially for landscape video in portrait.
        fun margin(edge: String) = mpv.getPropertyInt("osd-dimensions/m$edge")?.coerceAtLeast(0) ?: 0
        val pictureW = (w-margin("l")-margin("r")).coerceAtLeast(1)
        val pictureH = (h-margin("t")-margin("b")).coerceAtLeast(1)
        val scale = minOf((w-dx)/pictureW,(h-dy)/pictureH).coerceIn(.05f,1f)
        val tx = if (left) dx/2 else -dx/2
        val ty = -dy/2
        return Triple(scale, tx, ty)
    }
    /** Scrub the video back toward center in real time while the user drags the panel shut. */
    fun dragProgress(fraction: Float) {
        if (!docked || closed) return
        val target = dockedTransform() ?: return
        val t = (1f - fraction.coerceIn(0f, 1f))
        val scale = 1f + (target.first - 1f) * t
        val tx = target.second * t
        val ty = target.third * t
        surface.animate().cancel()
        surface.scaleX = scale
        surface.scaleY = scale
        surface.translationX = tx
        surface.translationY = ty
        followCenter?.invoke(tx, ty, 0L, null)
    }
    /** Cancel drag preview and spring the video back to its docked position. */
    fun settle() {
        if (docked && !closed) fit(durationOverride = 200L)
    }
    // Transform the existing SurfaceView without replacing the decoder surface.
    private fun fit(durationOverride: Long? = null, interpolator: android.animation.TimeInterpolator = Ui.ease) {
        val active = docked && !closed
        val target = if (active) dockedTransform() ?: return else Triple(1f, 0f, 0f)
        val (scale, tx, ty) = target
        val ms = if (surface.context.motionStyle()=="Off") 0L else (durationOverride ?: Ui.page)
        surface.animate().cancel()
        if (ms <= 0L) {
            surface.scaleX = scale
            surface.scaleY = scale
            surface.translationX = tx
            surface.translationY = ty
        } else {
            surface.animate().scaleX(scale).scaleY(scale).translationX(tx)
                .translationY(ty).setInterpolator(interpolator)
                .setDuration(ms).start()
        }
        followCenter?.invoke(tx, ty, ms, interpolator)
    }
    /** Begin restoring video & spinner immediately when the closing animation starts. */
    fun beginClose(durationMs: Long) {
        if (closed || closeStarted) return
        closeStarted = true
        val wasDocked = docked
        docked = false
        if (wasDocked || surface.translationX != 0f || surface.translationY != 0f || surface.scaleX != 1f) {
            fit(durationOverride = durationMs, interpolator = dev.anyplay.webview.SheetMotion.accelerate)
        }
    }
    fun close(allowResume: Boolean) {
        if (closed) return
        closed = true
        val wasDocked = docked
        docked = false
        notifyPause = null
        if (editing) {
            editing = false
            restore()
        } else restore()
        if (!closeStarted && (wasDocked || surface.translationX != 0f || surface.translationY != 0f || surface.scaleX != 1f)) {
            fit()
        }
        if (resume && allowResume && current() && paused()) mpv.setPropertyBoolean("pause",false)
        resume = false
    }
}
