package dev.anyplay.webview.player

import android.content.SharedPreferences

internal enum class PlayerTool(val label:String) {
    LOCK("Lock"), SPEED("Playback speed"), ROTATE("Rotate"), AUDIO("Background audio"),
    REPEAT("Repeat"), SHUFFLE("Shuffle"), CHAPTERS("Chapters"), DIVIDER("Split here"),
    PIP("Picture in picture"), FIT("Video size")
}

internal class PlayerLayout(prefs:SharedPreferences) {
    companion object {
        val timestamps = listOf("Above timeline","Inline","Combined")
        val alignments = listOf("Automatic","Centred","Split")
        val sizes = listOf("Automatic","Compact","Standard")
        fun parseOrder(raw:String?):List<PlayerTool> {
            val saved = raw.orEmpty().split(',').mapNotNull { name -> PlayerTool.values().find { it.name==name } }
            return (saved + PlayerTool.values()).distinct()
        }
    }
    val customOrder = prefs.contains("toolOrder")
    val order = parseOrder(prefs.getString("toolOrder",null))
    val timestamp = prefs.getString("timestampPosition",timestamps.first())
    private val alignment = prefs.getString("toolAlignment",alignments.first())
    private val size = prefs.getString("toolSize",sizes.first())
    fun split(landscape:Boolean) = alignment=="Split" || (alignment!="Centred" && landscape)
    fun glyph(width:Int,landscape:Boolean) = when {
        size=="Compact" -> 20
        size=="Standard" || landscape -> 24
        width<360 -> 20
        else -> 22
    }
}

internal data class ToolPlan(val visible:Set<PlayerTool>, val overflow:List<PlayerTool>)

internal fun planTools(available:List<PlayerTool>, slots:Int, customOrder:Boolean=false):ToolPlan {
    val capacity = slots.coerceAtLeast(1)
    val priority = if (customOrder) listOf(PlayerTool.LOCK)+available.filterNot { it==PlayerTool.LOCK } else listOf(PlayerTool.LOCK,PlayerTool.SPEED,PlayerTool.ROTATE,PlayerTool.FIT,
        PlayerTool.PIP,PlayerTool.AUDIO,PlayerTool.CHAPTERS,PlayerTool.REPEAT,PlayerTool.SHUFFLE)
    val visible = priority.filter { it in available }.take(capacity).toSet()
    return ToolPlan(visible,available.filterNot { it in visible })
}
