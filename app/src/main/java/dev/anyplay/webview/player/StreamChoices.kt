package dev.anyplay.webview.player

private val resolution = Regex("""\((auto|\d{2,5}p?)\)""", RegexOption.IGNORE_CASE)
internal fun cleanMirror(label: String) = label.trimEnd().removeSuffix("✓").trimEnd()

internal data class StreamOption(val label: String, val index: Int, val videoId: String? = null, val detail:String = "")
internal data class StreamChoices(val items: List<StreamOption>, val selected: Int) {
    val current get() = items.getOrNull(selected)?.label
}

// Keep the original wire indexes. A late mirror update can append new qualities.
private data class Rendition(val index: Int, val name: String, val quality: String?)
private fun MenuItems.renditions() = labels.mapIndexed { index, raw ->
    val label = cleanMirror(raw)
    val match = resolution.find(label)
    val value = match?.groupValues?.get(1)?.lowercase()
    val quality = when (value) {
        null -> null
        "auto" -> "Auto"
        else -> value.removeSuffix("p") + "p"
    }
    val name = if (match == null) label else label.removeRange(match.range).replace("  "," ").trim()
    Rendition(index,name,quality)
}

internal fun MenuItems.sources(): StreamChoices {
    val all = renditions()
    val active = all.getOrNull(current)
    val groups = all.groupBy { it.name }
    val items = groups.map { (name, group) ->
        val target = group.firstOrNull { it.index == current }
            ?: group.firstOrNull { it.quality == active?.quality } ?: group.first()
        StreamOption(name.ifBlank { cleanMirror(labels[target.index]) },target.index)
    }
    return StreamChoices(items,items.indexOfFirst { it.index == current })
}

internal fun MenuItems.qualities(variants: List<Pair<Int,String>>, vid: Int?, height: Int?): StreamChoices {
    val all = renditions()
    val active = all.getOrNull(current)
    val actual = variants.firstOrNull { it.first == vid }?.second ?: height?.takeIf { it > 0 }?.let { "${it}p" }
    val items = linkedMapOf<String,StreamOption>()
    for (row in all) {
        if (row.name != active?.name) continue
        val label = row.quality ?: continue
        items.putIfAbsent(label, StreamOption(label,row.index))
    }
    // Prefer native switching when mpv exposes multiple tracks. Keep explicit
    // fixed renditions selectable even when Auto currently decodes that height.
    if (variants.size > 1 || active?.quality != "Auto") {
        for ((id,label) in variants) {
            if (variants.size > 1 || label !in items) items[label] = StreamOption(label,current,id.toString())
        }
    }
    if (variants.size > 1 && active?.quality == "Auto") {
        items["Auto"] = StreamOption("Auto",current,"auto")
    }
    val selected = if (variants.size > 1) actual else active?.quality ?: actual
    if (selected != null) items[selected] = StreamOption(selected,current)
    val list = items.values.toList()
    return StreamChoices(list,list.indexOfFirst { it.label == selected })
}

internal data class StreamGroup(val name:String, val choices:StreamChoices, val active:Boolean)

private val trackPrefix = Regex("""^\[(Softsub|Hardsub|Sub|Dub|Raw|Multi-Sub)]\s*""",RegexOption.IGNORE_CASE)

private fun Rendition.trackLabel() = when (trackPrefix.find(name)?.groupValues?.get(1)?.lowercase()) {
    "softsub", "sub" -> "Sub"
    "hardsub" -> "Hardsub"
    "multi-sub" -> "Multi-Sub"
    "dub" -> "Dub"
    "raw" -> "Raw"
    else -> ""
}

// Only the active track family can use mpv's local video IDs. Other families
// still dispatch their original mirror indexes, even at the same resolution.
internal fun MenuItems.groups(variants:List<Pair<Int,String>>, vid:Int?, height:Int?):List<StreamGroup> {
    val live = qualities(variants,vid,height)
    if (labels.isEmpty()) return listOf(StreamGroup("Video",live,true))
    val all = renditions()
    val playing = all.getOrNull(current)
    return all.groupBy { it.name.replaceFirst(trackPrefix,"").ifBlank { "Video" } }.map { (name,rows) ->
        val active = rows.any { it.index == current }
        var selected = -1
        val items = mutableListOf<StreamOption>()
        for ((family,tracks) in rows.groupBy { it.name }.entries.sortedByDescending { it.key == playing?.name }) {
            val prefix = tracks.first().trackLabel()
            val currentFamily = family == playing?.name
            val choices = if (currentFamily && live.items.isNotEmpty()) live else StreamChoices(
                tracks.map { StreamOption(it.quality ?: "Default",it.index) }.distinctBy { it.label },
                if (currentFamily) 0 else -1)
            if (choices.selected >= 0) selected = items.size + choices.selected
            for (option in choices.items) {
                val detail = if (option.videoId == null && all.getOrNull(option.index)?.quality == option.label)
                    details.getOrNull(option.index).orEmpty() else ""
                val label = if (prefix.isBlank()) option.label else "$prefix - "+option.label
                items.add(option.copy(label=label,detail=detail))
            }
        }
        StreamGroup(name,StreamChoices(items,selected),active)
    }.sortedByDescending { it.active }
}
