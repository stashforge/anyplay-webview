package dev.anyplay.webview.player

/** Predict only the rendered thumb between mpv samples. Seek commands always use real positions. */
internal class TimelineClock {
    private var sampledAt = 0L
    private var anchor = 0.0
    private var speed = 0.0
    private var length = 0.0
    private var offset = 0.0

    fun sample(seconds: Double, duration: Double, rate: Double, now: Long) {
        val error = position(now) - seconds
        // Smooth small decoder timestamp differences without easing across seeks.
        offset = if (rate > 0 && speed > 0 && duration == length &&
            kotlin.math.abs(error) < minOf(.15, .18 * rate)) error else 0.0
        anchor = seconds
        length = duration
        speed = rate
        sampledAt = now
    }

    fun position(now: Long): Double {
        // Stop extrapolating if updates stall or the activity leaves the foreground.
        val ms = (now - sampledAt).coerceIn(0L,750L)
        val correction = offset * (1.0 - ms / 220.0).coerceAtLeast(0.0)
        return (anchor + speed * ms / 1000.0 + correction).coerceIn(0.0,length.coerceAtLeast(0.0))
    }

    val predicting get() = speed > 0 && length > 0
    fun moving(now: Long) = speed > 0 && length > 0 && now - sampledAt < 750 && position(now) < length
    fun fraction(now: Long) = if (length > 0) (position(now) / length).toFloat() else 0f
}

internal fun seekFraction(x: Float,left: Int,right: Int): Double =
    ((x.toDouble()-left)/(right-left).coerceAtLeast(1)).coerceIn(0.0,1.0)
