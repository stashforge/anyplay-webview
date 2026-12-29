package dev.anyplay.webview.player

import dev.anyplay.webview.R

internal enum class RotationMode(val label:String,val icon:Int,val fixed:VideoOrientation.Mode?) {
    MATCH("Match video",R.drawable.ic_rotation_match,null),
    PORTRAIT("Portrait lock",R.drawable.ic_rotation_portrait,VideoOrientation.Mode.PORTRAIT),
    LANDSCAPE("Landscape lock",R.drawable.ic_rotation_landscape,VideoOrientation.Mode.LANDSCAPE),
    FREE("Free rotation",R.drawable.ic_material_round_screen_rotation,VideoOrientation.Mode.SYSTEM)
}

/** One instance per load, even when binge playback reuses the activity. */
internal class VideoOrientation(initial:RotationMode = RotationMode.MATCH) {
    enum class Mode { SYSTEM, PORTRAIT, LANDSCAPE }

    private var detected: Mode? = null
    var selection = initial
        private set
    private val override get() = selection.fixed
    fun select(value:RotationMode) { selection = value }
    val automatic get() = override == null
    val pending get() = detected == null
    // While matching a pending video, keep the launch or previous orientation.
    // SYSTEM explicitly releases the orientation lock and can cause a portrait flash.
    val mode: Mode? get() = override ?: detected

    fun detect(width: Int, height: Int, rotation: Int) {
        if (!pending || width <= 0 || height <= 0) return
        // mpv's video-params/dw and dh include pixel aspect but precede rotation.
        detected = when {
            width == height -> Mode.SYSTEM
            (width > height) xor (rotation % 180 != 0) -> Mode.LANDSCAPE
            else -> Mode.PORTRAIT
        }
    }

    fun rotate(currentlyLandscape: Boolean) {
        selection = if (currentlyLandscape) RotationMode.PORTRAIT else RotationMode.LANDSCAPE
    }

    fun reset() { selection = RotationMode.MATCH }
}
