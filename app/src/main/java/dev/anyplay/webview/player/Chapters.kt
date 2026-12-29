package dev.anyplay.webview.player

internal data class Chapter(val start: Double, val title: String)

internal fun chapterMarks(chapters: List<Chapter>, duration: Double): List<Float> {
    if (!duration.isFinite() || duration <= 0) return emptyList()
    return chapters.mapNotNull { chapter ->
        chapter.start.takeIf { it > 0 && it < duration }?.let { (it / duration).toFloat() }
    }.distinct()
}

internal fun currentChapter(chapters: List<Chapter>, seconds: Double) =
    chapters.indexOfLast { it.start <= seconds }

internal fun readChapters(body: org.json.JSONObject): List<Chapter> {
    val rows = body.optJSONArray("chapters") ?: return emptyList()
    return (0 until minOf(rows.length(), 256)).mapNotNull { i ->
        val row = rows.optJSONObject(i) ?: return@mapNotNull null
        val start = row.optDouble("start")
        if (!start.isFinite() || start < 0) return@mapNotNull null
        val name = row.optString("title").take(120).lines().joinToString(" ").trim()
        Chapter(start, name.ifBlank { "Chapter ${i+1}" })
    }
}

internal fun mergeChapters(embedded: List<Chapter>, supplied: List<Chapter>, duration: Double) =
    (embedded + supplied).filter { duration <= 0 || it.start < duration }
        .distinctBy { kotlin.math.round(it.start * 1000) }
        .sortedBy { it.start }

// Never infer an ending from the end of the file. Post-credit scenes may follow.
internal data class SkipSegment(val start: Double, val end: Double, val label: String)

internal fun skipSegments(chapters: List<Chapter>, duration: Double) =
    chapters.zipWithNext().mapNotNull { (chapter, next) ->
        val label = when (chapter.title.trim().lowercase()) {
            "op", "opening" -> "opening"
            "ed", "ending" -> "ending"
            else -> return@mapNotNull null
        }
        if (next.start < duration && next.start - chapter.start in 1.0..240.0)
            SkipSegment(chapter.start, next.start, label) else null
    }

internal fun skipRanges(chapters: List<Chapter>, duration: Double): String {
    val ranges = org.json.JSONArray()
    for (segment in skipSegments(chapters,duration)) {
        ranges.put(org.json.JSONArray().put(segment.start).put(segment.end).put(segment.label))
    }
    return ranges.toString()
}
