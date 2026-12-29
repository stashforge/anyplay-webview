package dev.anyplay.webview.player

import dev.jdtech.mpv.MPVLib
import org.json.JSONObject
import java.util.Locale

internal data class BufferSpan(val start: Float, val end: Float)

internal fun bufferSpan(start: Double, end: Double, duration: Double): BufferSpan? {
    if (!duration.isFinite() || duration <= 0 || !start.isFinite() || !end.isFinite()) return null
    val left = (start / duration).coerceIn(0.0,1.0)
    val right = (end / duration).coerceIn(0.0,1.0)
    return if (right > left) BufferSpan(left.toFloat(), right.toFloat()) else null
}

internal fun MPVLib.bufferSeconds() =
    getPropertyDouble("demuxer-cache-duration")?.takeIf { it.isFinite() && it >= 0 }

internal const val STATS_KEY = "user-data/anyplay-stats"

internal class StreamStats(private val values: JSONObject = JSONObject()) {
    private fun number(key: String) = values.optDouble(key, Double.NaN).takeIf { it.isFinite() }

    fun spans(position: Double, duration: Double, ahead: Double?): List<BufferSpan> {
        val ranges = values.optJSONArray("ranges")
        val result = (0 until (ranges?.length() ?: 0)).mapNotNull { i ->
            val pair = ranges?.optJSONArray(i) ?: return@mapNotNull null
            bufferSpan(pair.optDouble(0), pair.optDouble(1), duration)
        }
        if (result.isNotEmpty() || ahead == null) return result
        return listOfNotNull(bufferSpan(position, position + ahead, duration))
    }

    fun report(): JSONObject = JSONObject().apply {
        for (key in listOf("avsync", "audio_delay", "sub_delay", "sub_speed", "cache_bytes", "width", "height"))
            put(key, number(key))
        put("decoder", values.optString("decoder"))
        put("format", values.optString("format"))
    }

    fun rows(source: String?, route: String, ahead: Double?): List<Pair<String,String>> {
        fun seconds(key: String) = number(key)?.let { "%+.3f s".format(Locale.US,it) } ?: "—"
        val width = number("width")?.toInt()
        val height = number("height")?.toInt()
        return listOfNotNull(
            source?.let { "Source" to it },
            "Transport" to route,
            "Format" to values.optString("format").uppercase(Locale.ROOT).ifBlank { "—" },
            "Resolution" to if (width != null && height != null) "$width × $height" else "—",
            "Decoder" to values.optString("decoder").ifBlank { "—" },
            "Buffered" to (ahead?.let { "%d:%02d".format(it.toInt()/60,it.toInt()%60) } ?: "—"),
            "Cache" to (number("cache_bytes")?.let { "%.1f MB".format(Locale.US,it/1000000) } ?: "—"),
            "A/V sync" to seconds("avsync"),
            "Audio delay" to seconds("audio_delay"),
            "Subtitle delay" to seconds("sub_delay"),
            "Subtitle speed" to (number("sub_speed")?.let { "%.3f×".format(Locale.US,it) } ?: "—")
        )
    }
}

// Some mpv builds return user-data strings wrapped in quotes.
internal fun cacheSnapshot(raw: String?): JSONObject {
    val values = JSONObject()
    val fields = raw?.trim()?.trim('"')?.takeIf { it.startsWith("cache:") }?.split(';') ?: return values
    values.put("cache_bytes", fields.first().substringAfter(':').toLongOrNull()?.takeIf { it >= 0 })
    val ranges = org.json.JSONArray()
    for (pair in fields.drop(1).take(32)) {
        val start = pair.substringBefore(':').toDoubleOrNull() ?: continue
        val end = pair.substringAfter(':').toDoubleOrNull() ?: continue
        if (start.isFinite() && end.isFinite() && end > start)
            ranges.put(org.json.JSONArray().put(start).put(end))
    }
    return values.put("ranges", ranges)
}

// All three consumers share a sample. Only the nested cache map needs Lua.
internal class StreamStatsReader {
    private var sampled = -1L
    private var current = StreamStats()

    fun reset() {
        sampled = -1L
        current = StreamStats()
    }

    fun read(mpv: MPVLib): StreamStats {
        val now = android.os.SystemClock.elapsedRealtime()
        if (sampled >= 0 && now - sampled < 400) return current
        sampled = now
        val values = cacheSnapshot(mpv.getPropertyString(STATS_KEY))
        for (key in listOf("avsync","audio-delay","sub-delay","sub-speed","width","height")) {
            values.put(key.replace('-', '_'), mpv.getPropertyDouble(key)?.takeIf { it.isFinite() })
        }
        values.put("format",mpv.getPropertyString("file-format"))
        values.put("decoder",mpv.getPropertyString("hwdec-current"))
        current = StreamStats(values)
        return current
    }
}
