package dev.anyplay.webview.player

import android.content.SharedPreferences
import android.media.AudioDeviceInfo
import android.media.AudioManager
import kotlin.math.log10
import kotlin.math.roundToInt

internal data class VolumeStep(val index: Int, val gainDb: Double)

internal val boostLimits = listOf("150%","125%","175%","200%")
internal fun boostGain(percent: Int) = 20*log10(percent.coerceIn(100,200)/100.0)

/** Use Android's actual hardware volume through 100%, then apply software gain. */
internal fun volumeStep(percent: Int, min: Int, max: Int, db: (Int) -> Double): VolumeStep {
    val units = percent.coerceIn(0,100) * (max-min)
    val upper = min + (units+99)/100
    if (units == 0) return VolumeStep(min,-96.0)
    if (units%100 == 0) return VolumeStep(upper,0.0)
    val fraction = units%100 / 100.0
    val top = db(upper)
    val bottom = db(upper-1)
    val gain = when {
        upper == min+1 -> 20*log10(fraction)
        top.isFinite() && bottom.isFinite() && bottom < top -> (bottom-top)*(1-fraction)
        else -> 20*log10((units/100.0)/(upper-min))
    }
    return VolumeStep(upper,gain.coerceIn(-96.0,0.0))
}

internal fun playbackStep(percent: Int, min: Int, max: Int, db: (Int) -> Double) =
    if (percent>100) VolumeStep(max,boostGain(percent)) else volumeStep(percent,min,max,db)

internal class PlaybackVolume(private val audio: AudioManager, private val prefs: SharedPreferences? = null, private val applyGain: (Double) -> Unit) {
    private val stream = AudioManager.STREAM_MUSIC
    private var index = -1
    private var percent = 0

    val ceiling = if (prefs?.getBoolean("boost",false)==true)
        prefs.getString("boostLimit",null)?.takeIf { it in boostLimits }?.dropLast(1)?.toInt() ?: 150 else 100

    private fun remember() {
        if (prefs!=null && prefs.getBoolean("rememberBoost",false))
            prefs.edit().putInt("boostPercent",percent.coerceAtLeast(100)).apply()
    }

    private fun followSystem(actual: Int) {
        val first = index<0
        index = actual
        val min = audio.getStreamMinVolume(stream)
        val range = (audio.getStreamMaxVolume(stream)-min).coerceAtLeast(1)
        percent = ((index-min)*100.0/range).roundToInt().coerceIn(0,100)
        if (first && ceiling>100 && actual==audio.getStreamMaxVolume(stream) && !audio.isVolumeFixed &&
            prefs?.getBoolean("rememberBoost",false)==true) {
            percent = prefs.getInt("boostPercent",100).coerceIn(100,ceiling)
        }
        applyGain(boostGain(percent))
        if (!first) remember()
    }

    fun current(): Int {
        val actual = audio.getStreamVolume(stream)
        if (actual != index) followSystem(actual)
        return percent
    }

    @Suppress("DEPRECATION")
    private fun output() = when {
        audio.isBluetoothA2dpOn -> AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
        audio.isWiredHeadsetOn -> AudioDeviceInfo.TYPE_WIRED_HEADPHONES
        else -> AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
    }

    fun set(request: Int): Int {
        val target = request.coerceIn(0,ceiling)
        if (target == current() || audio.isVolumeFixed) return percent
        val device = output()
        val next = playbackStep(target,audio.getStreamMinVolume(stream),audio.getStreamMaxVolume(stream)) {
            runCatching { audio.getStreamVolumeDb(stream,it,device).toDouble() }.getOrDefault(Double.NaN)
        }
        // Apply attenuation first when stepping up so there is no spike in gain.
        if (next.index > index) applyGain(minOf(next.gainDb,0.0))
        if (next.index != index) {
            try { audio.setStreamVolume(stream,next.index,0) } catch (_: SecurityException) {
                followSystem(audio.getStreamVolume(stream))
                return percent
            }
            val actual = audio.getStreamVolume(stream)
            if (actual != next.index) {
                followSystem(actual)
                return percent
            }
        }
        if (next.index <= index || next.gainDb>0) applyGain(next.gainDb)
        index = next.index
        val changedBoost = percent>100 || target>100
        percent = target
        if (changedBoost) remember()
        return target
    }
}
