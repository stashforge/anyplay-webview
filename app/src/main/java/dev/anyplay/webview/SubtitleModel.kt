package dev.anyplay.webview

import java.util.Locale

internal enum class CaptionNumber(val label: String, val range: IntRange, val default: Int, val unit: String = "") {
    Size("Text size",25..300,100,"%"),
    Outline("Outline thickness",0..10,3),
    Shadow("Shadow strength",0..10,1),
    Opacity("Background opacity",0..100,0,"%"),
    Position("Vertical position",0..100,100,"%")
}

internal enum class CaptionColor(val label: String, val default: Int) {
    Text("Text colour",-1), Edge("Outline colour",0xff000000.toInt()),
    Shade("Shadow colour",0xff000000.toInt()), Box("Background colour",0xff000000.toInt())
}

internal data class CaptionStyle(
    val size: Int = 100, val outline: Int = 3, val shadow: Int = 1, val opacity: Int = 0,
    val position: Int = 100, val bold: Boolean = false, val italic: Boolean = false,
    val respect: Boolean = true, val font: String = "", val text: Int = -1, val edge: Int = 0xff000000.toInt(),
    val shade: Int = 0xff000000.toInt(), val box: Int = 0xff000000.toInt()
) {
    val background get() = (box and 0xffffff) or (((opacity*255+50)/100) shl 24)
    fun options(): Map<String,String> {
        fun yes(value: Boolean) = if (value) "yes" else "no"
        fun color(value: Int) = "#%08X".format(Locale.ROOT,value)
        return linkedMapOf(
            "sub-font-size" to dev.anyplay.webview.player.CaptionLayout.base.toInt().toString(), "sub-scale" to (size/100.0).toString(),
            "sub-font" to font.ifEmpty { "sans-serif" }, "sub-bold" to yes(bold), "sub-italic" to yes(italic),
            "sub-color" to color(text), "sub-outline-color" to color(edge),
            "sub-outline-size" to outline.toString(), "sub-pos" to position.toString(),
            "sub-ass-override" to if (respect) "no" else "force",
            "sub-border-style" to if (opacity > 0) "background-box" else "outline-and-shadow",
            "sub-back-color" to color(if (opacity > 0) background else shade),
            "sub-shadow-offset" to if (opacity > 0) "4" else shadow.toString()
        )
    }
}

internal fun configSubtitleKeys(config: String): Set<String> = config.lineSequence().map {
    it.substringBefore('#').substringBefore('=').trim().removePrefix("--").removePrefix("no-")
}.map {
    when (it) {
        "sub-shadow-color" -> "sub-back-color"
        "sub-border-color" -> "sub-outline-color"
        "sub-border-size" -> "sub-outline-size"
        else -> it
    }
}.filter { it.startsWith("sub-") || it in listOf("sid","slang","embeddedfonts") }.toSet()

internal fun sidecarMatches(video: String, candidate: String): Boolean {
    val stem = video.substringBeforeLast('.')
    val sub = candidate.substringBeforeLast('.')
    return stem.isNotBlank() && candidate.substringAfterLast('.',"").lowercase(Locale.ROOT) in
        setOf("srt","ass","ssa","vtt") && (sub.equals(stem,true) || sub.startsWith("$stem.",true))
}

internal fun sidecarTags(video: String, candidate: String): String =
    candidate.substringBeforeLast('.').drop(video.substringBeforeLast('.').length).trimStart('.')

internal fun languageMatches(preferred: String, value: String): Boolean =
    languagePriorityRank(preferred, value) != Int.MAX_VALUE
