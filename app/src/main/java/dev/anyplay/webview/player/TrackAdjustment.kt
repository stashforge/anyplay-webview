package dev.anyplay.webview.player

import java.math.BigDecimal
import kotlin.math.roundToInt

/** Integer ticks preserve millisecond precision for typed values. */
internal enum class TrackAdjustment(
    val title: String, val unit: String, val drag: IntRange, val step: Int,
    val exact: IntRange, val marker: Int?, val decimals: Int
) {
    SIZE("Text size","%",25..300,1,25..300,null,0),
    DELAY("Delay","s",-10000..10000,100,-3600000..3600000,0,1),
    SPEED("Speed","×",500..1500,10,10..10000,1000,2);

    private val digits get() = if (this==SIZE) 0 else 3
    fun ticks(value: Double) = (value * (if (digits==0) 1 else 1000)).roundToInt().coerceIn(exact)
    fun value(n: Int) = BigDecimal.valueOf(n.toLong(),digits).toDouble()
    fun format(n: Int): String {
        val number = BigDecimal.valueOf(n.toLong(),digits).stripTrailingZeros()
        return number.setScale(maxOf(number.scale(),decimals)).toPlainString()
    }
    fun parse(text: String): Int? {
        val n = text.trim().replace(',','.').toDoubleOrNull() ?: return null
        if (!n.isFinite() || n !in value(exact.first)..value(exact.last)) return null
        return ticks(n).takeIf { value(it)==n }
    }
}
