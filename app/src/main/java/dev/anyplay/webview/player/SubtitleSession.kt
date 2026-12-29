package dev.anyplay.webview.player

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.widget.Toast
import dev.anyplay.webview.*
import dev.jdtech.mpv.MPVLib
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/** Only explicit user choices are remembered. Never save transient mpv track IDs for sidecars. */
internal class SubtitleSession(private val host: Activity, private val mpv: MPVLib,
                               private val descriptors: MutableList<ParcelFileDescriptor>,
                               private val refreshPlacement: () -> Unit) {
    val settings = SubtitleSettings(host)
    private val memory = host.getSharedPreferences("subtitle-tracks",0)
    private val worker = Executors.newSingleThreadExecutor()
    private var current: QueueVideo? = null
    private var generation = 0
    private var manual = false
    private val sources = mutableMapOf<String,Uri>()
    private val protected = settings.overrides
    private var position = settings.style().position
    private var lift: ValueAnimator? = null
    private var lastTarget = -1
    private var rendered = position.toFloat()
    private var applied = emptyMap<String,String>()
    private var codec = ""
    private val plain get() = codec in plainFormats || (codec in styledFormats && applied["sub-ass-override"]=="force" && "sub-ass-override" !in protected)
    private companion object {
        val plainFormats = setOf("subrip","srt","mov_text","text","webvtt","microdvd","subviewer","sami")
        val styledFormats = setOf("ass","ssa")
    }
    private var lastFont = CaptionLayout.base
    private val measure = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)

    fun defaults(): Map<String,String> {
        settings.fonts.mkdirs()
        val options = settings.style().options().toMutableMap()
        options["sub-fonts-dir"] = settings.fonts.absolutePath
        options["sid"] = if (settings.embedded) "auto" else "no"
        val slang = formatLanguageList(parseLanguageList(settings.language))
        if (slang.isNotBlank()) options["slang"] = slang
        applied = settings.style().options()
        return options.filterKeys { it !in protected }
    }

    fun restyle() {
        val style = settings.style()
        val options = style.options()
        for ((key,value) in options) {
            if (key in protected || applied[key]==value) continue
            if (key=="sub-pos") {
                lift?.cancel()
                position = style.position
                lastTarget = -1
                rendered = position.toFloat()
            }
            mpv.setPropertyString(key,value)
        }
        applied = options
        refreshPlacement()
    }
    fun size(percent: Double) {
        mpv.setPropertyDouble("sub-scale",percent/100)
    }
    fun saveSize() {
        val percent = ((mpv.getPropertyDouble("sub-scale") ?: 1.0)*100).roundToInt().coerceIn(25,300)
        applied = applied + ("sub-scale" to (percent/100.0).toString())
        settings.prefs.edit().putInt(CaptionNumber.Size.name,percent).apply()
        Toast.makeText(host,if ("sub-scale" in protected) "Size saved. mpv.conf overrides the default" else "Default size saved",Toast.LENGTH_SHORT).show()
    }
    private fun timing(key: String,flag: String,value: Double) {
        mpv.setPropertyDouble(key,value)
        current?.let { if (settings.flag(flag)) memory.edit().putFloat("$key:${it.uri}",value.toFloat()).apply() }
    }
    fun adjustDelay(value: Double) = timing("sub-delay","rememberDelay",value)
    fun adjustSpeed(value: Double) = timing("sub-speed","rememberSpeed",value)
    private fun remember(track: String) {
        manual = true
        current?.let { if (settings.flag("rememberTrack")) memory.edit().putString("track:${it.uri}",track).apply() }
    }
    fun select(id: String) {
        mpv.setPropertyString("sid",id)
        remember(sources[id]?.toString() ?: id)
        identify()
    }
    fun picked(uri: Uri, fd: ParcelFileDescriptor) {
        runCatching { host.contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        descriptors.add(fd)
        add(uri,fd,"Local subtitle",true)
        remember(uri.toString())
        identify()
    }
    private fun add(uri: Uri,fd: ParcelFileDescriptor,name: String,select: Boolean) {
        val path = "fd://"+fd.fd
        val lang = name.substringBeforeLast('.').substringAfterLast('.',"").takeIf { it.length in 2..3 }.orEmpty()
        mpv.command(arrayOf("sub-add",path,if (select) "select" else "auto",name,lang))
        for (i in tracks()) {
            if (mpv.getPropertyString("track-list/$i/external-filename")==path) {
                val id = mpv.getPropertyInt("track-list/$i/id") ?: continue
                sources[id.toString()] = uri
                break
            }
        }
    }
    private fun tracks() = 0 until (mpv.getPropertyInt("track-list/count") ?: 0).coerceIn(0,512)
    fun identify() {
        codec = mpv.getPropertyString("current-tracks/sub/codec").orEmpty()
        refreshPlacement()
    }

    fun trackOption() = if ("sid" in protected) "" else if (settings.embedded) ",sid=auto" else ",sid=no"

    // Inspect only the initially selected embedded stream, before sidecars attach.
    // Manual selections and local file preferences remain authoritative.
    fun ignoreUnknownStreamTrack() {
        if ("sid" in protected || manual) return
        val selected = mpv.getPropertyInt("sid") ?: return
        val index = tracks().firstOrNull {
            mpv.getPropertyString("track-list/$it/type") == "sub" &&
                mpv.getPropertyInt("track-list/$it/id") == selected
        } ?: return
        val key = "track-list/$index"
        if (mpv.getPropertyBoolean("$key/external") == true) return
        val title = mpv.getPropertyString("$key/title")
        val language = mpv.getPropertyString("$key/lang")
        if (unknownStreamTrack(language,title)) mpv.setPropertyString("sid","no")
    }

    fun loaded(video: QueueVideo?) {
        val token = ++generation
        lift?.cancel()
        current = video
        manual = false
        sources.clear()
        lastTarget = -1
        rendered = position.toFloat()
        if ("sub-pos" !in protected) mpv.setPropertyDouble("sub-pos",position.toDouble())
        if ("sub-scale" !in protected) size(settings.style().size.toDouble())
        for ((key,flag,default) in listOf(Triple("sub-delay","rememberDelay",0f),Triple("sub-speed","rememberSpeed",1f))) {
            if (key in protected) continue
            val n = if (video!=null && settings.flag(flag)) memory.getFloat("$key:${video.uri}",default) else default
            mpv.setPropertyDouble(key,n.toDouble())
        }
        identify()
        if (video == null) return
        val saved = if ("sid" !in protected && settings.flag("rememberTrack")) memory.getString("track:${video.uri}",null) else null
        val preferred = if ("slang" in protected) "" else settings.language
        val embedded = tracks().filter { mpv.getPropertyString("track-list/$it/type")=="sub" &&
            mpv.getPropertyBoolean("track-list/$it/external")!=true }
        val preferredEmbedded = bestLanguageMatch(embedded, preferred) {
            mpv.getPropertyString("track-list/$it/lang").orEmpty()
        }
        val embeddedRank = if (settings.embedded) preferredEmbedded?.second ?: Int.MAX_VALUE else Int.MAX_VALUE
        val embeddedIds = embedded.mapNotNull { mpv.getPropertyInt("track-list/$it/id")?.toString() }
        val explicit = saved=="no" || saved in embeddedIds
        val chosen = when {
            explicit -> saved
            !settings.embedded -> "no"
            preferredEmbedded!=null -> mpv.getPropertyInt("track-list/${preferredEmbedded.first}/id")?.toString()
            else -> null
        }
        if ("sid" !in protected && chosen!=null) mpv.setPropertyString("sid",chosen)
        identify()
        val remembered = saved?.takeIf { it.startsWith("content://") }?.let(Uri::parse)
        val discover = settings.flag("external") && "sub-auto" !in protected
        if (!discover && remembered==null) return
        worker.execute {
            val files = if (discover) runCatching { host.subtitleFiles(video) }.getOrDefault(emptyMap()) else emptyMap()
            val candidates = files.entries.sortedWith(compareBy<Map.Entry<String,Uri>> {
                languagePriorityRank(preferred,sidecarTags(video.name,it.key))
            }.thenBy { it.key.length }).associate { it.value to it.key }.toMutableMap()
            if (remembered!=null && remembered !in candidates) candidates[remembered] = "Local subtitle"
            val opened = mutableListOf<Triple<Uri,String,ParcelFileDescriptor>>()
            for ((uri,name) in candidates) {
                if (Thread.currentThread().isInterrupted) break
                val fd = runCatching { host.contentResolver.openFileDescriptor(uri,"r") }.getOrNull() ?: continue
                opened.add(Triple(uri,name,fd))
            }
            host.runOnUiThread {
                if (generation!=token || host.isFinishing || host.isDestroyed || host.intent.data!=video.uri) {
                    opened.forEach { it.third.close() }
                    return@runOnUiThread
                }
                val bestSidecar = bestLanguageMatch(opened, preferred, embeddedRank) {
                    sidecarTags(video.name, it.second)
                }?.first
                val desired = opened.firstOrNull { it.first==remembered } ?: bestSidecar
                    ?: opened.firstOrNull()?.takeIf { embeddedRank == Int.MAX_VALUE &&
                        (!settings.embedded || embedded.isEmpty() || mpv.getPropertyInt("sid")==null) }
                val select = !manual && !explicit && "sid" !in protected
                for (entry in opened) {
                    descriptors.add(entry.third)
                    add(entry.first,entry.third,entry.second,select && entry===desired)
                }
                identify()
                refreshPlacement()
            }
        }
    }

    /** Move plain text cleanly above the progress bar when controls are visible. */
    fun place(overlay: PlayerChrome,width:Int,height:Int) {
        if (height<=0 || width<=0) return
        val responsive = plain && "sub-font-size" !in protected && "sub-scale-by-window" !in protected &&
            "sub-scale-with-window" !in protected
        val font = if (responsive) CaptionLayout.font(width,height) else CaptionLayout.base
        if (lastFont!=font) {
            mpv.setPropertyDouble("sub-font-size",font)
            lastFont=font
        }
        if ("sub-pos" in protected) return
        val covered = overlay.coveredHeight()
        val clearance = if (covered>0 && plain && settings.flag("lift")) {
            val cue = mpv.getPropertyString("sub-text").orEmpty()
            val scale = mpv.getPropertyDouble("sub-scale") ?: 1.0
            measure.textSize = CaptionLayout.pixels(font, height, scale)
            CaptionLayout.clearance(cue,overlay.subtitleSpace(),overlay.timelineCoverage(),covered,measure::measureText)
        } else 0
        val target = CaptionLayout.position(position,clearance,height)
        if (target==lastTarget) return
        lastTarget = target
        lift?.cancel()
        if (rendered==target.toFloat()) return
        lift = ValueAnimator.ofFloat(rendered,target.toFloat()).apply {
            duration = if (host.motionStyle()=="Off") 0L else Ui.subtitleMotion
            interpolator = Ui.subtitleEase
            addUpdateListener {
                rendered = it.animatedValue as Float
                mpv.setPropertyDouble("sub-pos",rendered.toDouble())
            }
            start()
        }
    }
    fun close() {
        generation++
        lift?.cancel()
        worker.shutdownNow()
    }
}
