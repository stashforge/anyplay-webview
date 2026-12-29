package dev.anyplay.webview

import kotlin.math.abs

internal val shortControlModes = listOf("Immersive","Minimal","Always visible")
internal fun showShortControls(requested: Boolean, paused: Boolean, empty: Boolean, mode: String) =
    requested || paused || empty || mode == "Always visible"

internal enum class ShortAxis { SEEK, PAGE }
internal fun shortAxis(dx: Float, dy: Float) =
    if (abs(dx) > abs(dy)) ShortAxis.SEEK else ShortAxis.PAGE
internal fun centreTap(y: Float, height: Int) = y in height*.2f..height*.8f
internal fun volumeLevel(muted: Boolean, percent: Int) = when {
    muted || percent <= 0 -> 0
    percent <= 33 -> 1
    percent <= 66 -> 2
    else -> 3
}

internal data class ShortCursor(val id: String, val seconds: Double)
internal fun feedIndex(items: List<LibraryEntry>, cursor: ShortCursor?) =
    items.indexOfFirst { it.documentId == cursor?.id }.coerceAtLeast(0)

internal object ShortIcons {
    val levels = intArrayOf(R.drawable.action_volume_off,R.drawable.action_volume_mute,
        R.drawable.action_volume_down,R.drawable.action_volume_up)
    fun heart(saved: Boolean) = if (saved) R.drawable.action_favorite_fill1 else R.drawable.action_favorite
}

internal val shortFitModes = listOf("Auto","Fit","Fill")

internal fun displayAspect(width: Int,height: Int,rotation: Int): Float = when {
    width <= 0 || height <= 0 -> 0f
    rotation % 180 == 0 -> width.toFloat()/height
    else -> height.toFloat()/width
}

// In Auto, keep at least 80% of a portrait frame. Never crop wide or square clips.
internal fun cropShort(mode: String, aspect: Float, viewport: Float): Boolean = when (mode) {
    "Fill" -> true
    "Auto" -> aspect > 0 && aspect < 1f && viewport > 0 &&
        minOf(aspect,viewport) >= .8f*maxOf(aspect,viewport)
    else -> false
}

internal fun previewWindow(size: Int, index: Int): List<Int> =
    if (size == 0) emptyList() else listOf(index,(index+1)%size,Math.floorMod(index-1,size)).distinct()

internal fun pageDirection(drag: Float,height: Int,velocity: Float,fling: Int): Int {
    if (height <= 0 || drag == 0f) return 0
    if (abs(velocity) > fling) {
        if (velocity * drag < 0) return 0
    } else if (abs(drag) < height*.2f) return 0
    return if (drag < 0) 1 else -1
}
