package dev.anyplay.webview

internal data class LibraryView(
    val mode: String = "Folders", val sort: String = "Name",
    val descending: Boolean = false, val grid: Boolean = false
)

internal val sortLabels = linkedMapOf(
    "Name" to ("A–Z" to "Z–A"),
    "Duration" to ("Shortest" to "Longest"),
    "Date added" to ("Oldest" to "Newest"),
    "Size" to ("Smallest" to "Largest")
)

internal val detailLabels = linkedMapOf(
    "duration" to "Duration", "folderDuration" to "Folder time", "size" to "File size",
    "location" to "Folder name", "progress" to "Progress", "badges" to "Unwatched"
)

internal fun LibraryView.directionLabel(): String {
    val pair = sortLabels.getValue(sort)
    return if (descending) pair.second else pair.first
}

/** Six chips allow an exact search. Minimize rows, then raggedness, preserving ties. */
internal fun packChips(widths: List<Int>, enabled: List<Boolean>, available: Int, gap: Int): List<Int> {
    val order = IntArray(widths.size)
    var best = emptyList<Int>()
    var bestLines = Int.MAX_VALUE
    var bestCost = Long.MAX_VALUE
    val checked = enabled.count { it }
    fun place(n: Int, used: Int, lines: Int, x: Int, cost: Long) {
        if (lines > bestLines) return
        if (n == widths.size) {
            val total = cost + (available-x).toLong()*(available-x)
            if (lines < bestLines || total < bestCost) {
                bestLines = lines
                bestCost = total
                best = order.toList()
            }
            return
        }
        for (i in widths.indices) {
            val bit = 1 shl i
            if (used and bit != 0 || enabled[i] != (n < checked)) continue
            val next = x + (if (n == 0) 0 else gap) + widths[i]
            order[n] = i
            if (n > 0 && next > available)
                place(n+1,used or bit,lines+1,widths[i],cost+(available-x).toLong()*(available-x))
            else place(n+1,used or bit,lines,next,cost)
        }
    }
    place(0,0,1,0,0L)
    return best
}

internal enum class WatchAction { MARK, CLEAR, BOTH }

internal fun watchAction(count: Int, watched: Int) = when (watched) {
    0 -> WatchAction.MARK
    count -> WatchAction.CLEAR
    else -> WatchAction.BOTH
}

internal data class SelectionHeader(val title: String, val kind: String)

internal fun selectionHeader(single: LibraryEntry?, selection: String, count: Int): SelectionHeader {
    if (single?.count == 0) {
        val dot = single.name.lastIndexOf('.')
        if (dot in 1 until single.name.lastIndex) {
            return SelectionHeader(single.name.take(dot),single.name.substring(dot+1).uppercase())
        }
        return SelectionHeader(single.name,"Video")
    }
    return SelectionHeader(single?.name ?: selection, if (count == 1) "1 video" else "$count videos")
}

/** True at each chip that starts a new line. Keep the user's detail order. */
internal fun chipLineStarts(widths: List<Int>, available: Int, gap: Int): BooleanArray {
    var used = 0
    return BooleanArray(widths.size) { index ->
        val width = widths[index]
        val wrap = index > 0 && used + gap + width > available
        used = if (index == 0 || wrap) width else used + gap + width
        wrap
    }
}

internal fun LibraryView.rollForwardFrom(previous: LibraryView): Boolean =
    if (sort == previous.sort) descending
    else sortLabels.keys.indexOf(sort) > sortLabels.keys.indexOf(previous.sort)

/** Offset the leading edge, then let the trailing edge catch up. */
internal fun segmentStretch(progress: Float, travel: Float, width: Float): Float {
    val edge = minOf(progress,1f-progress).coerceAtLeast(0f)
    val peak = width * .125f
    return minOf(kotlin.math.abs(travel)*edge,peak*4f*progress*(1f-progress))
}
