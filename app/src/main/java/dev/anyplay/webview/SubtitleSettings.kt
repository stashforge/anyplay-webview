package dev.anyplay.webview

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import dev.anyplay.webview.player.MpvFiles
import java.io.File
import java.nio.ByteBuffer

internal class SubtitleSettings(val context: Context) {
    val prefs = context.getSharedPreferences("subtitles",0)
    private val legacy = context.getSharedPreferences("library",0)
    val overrides by lazy {
        val files = MpvFiles(context)
        if (files.enabled("mpv.conf")) configSubtitleKeys(files.read("mpv.conf")) else emptySet()
    }
    val fonts = File(context.filesDir,"subtitle-fonts")
    val imported get() = prefs.getString("family","").orEmpty()
    val family get() = if (prefs.getBoolean("customFont",false)) imported else ""
    val language get() = prefs.getString("language","").orEmpty()
    val embedded get() = prefs.getBoolean("embedded",legacy.getBoolean("captions",true))
    fun flag(key: String) = prefs.getBoolean(key,key!="rememberSpeed")
    fun color(key: CaptionColor) = prefs.getInt(key.name,key.default)
    fun number(key: CaptionNumber) = prefs.getInt(key.name,
        if (key == CaptionNumber.Size && legacy.getBoolean("largeSub",false)) 127 else key.default)
    val outlineEnabled get() = prefs.getBoolean("outlineEnabled",number(CaptionNumber.Outline)>0)
    val shadowEnabled get() = prefs.getBoolean("shadowEnabled",number(CaptionNumber.Shadow)>0)
    val boxEnabled get() = prefs.getBoolean("boxEnabled",number(CaptionNumber.Opacity)>0)
    private val custom = context.getSharedPreferences("custom-subtitle-style",0)
    val hasCustom get() = custom.contains(CaptionNumber.Size.name)
    private val styleFlags = listOf("bold","italic","customFont","respect","boxEnabled","outlineEnabled","shadowEnabled")
    fun saveCustom() {
        custom.edit().apply {
            CaptionNumber.values().forEach { putInt(it.name,number(it)) }
            CaptionColor.values().forEach { putInt(it.name,color(it)) }
            styleFlags.forEach { putBoolean(it,prefs.getBoolean(it,it=="respect")) }
            putBoolean("boxEnabled",boxEnabled)
            putBoolean("outlineEnabled",outlineEnabled)
            putBoolean("shadowEnabled",shadowEnabled)
        }.apply()
    }
    fun preset(name: String) {
        if (name=="Custom" && hasCustom) {
            prefs.edit().apply {
                CaptionNumber.values().forEach { putInt(it.name,custom.getInt(it.name,it.default)) }
                CaptionColor.values().forEach { putInt(it.name,custom.getInt(it.name,it.default)) }
                styleFlags.forEach {
                    if (custom.contains(it)) putBoolean(it,custom.getBoolean(it,false)) else remove(it)
                }
            }.apply()
            return
        }
        val style = when (name) {
            "Cinema" -> CaptionStyle(size=110,outline=2,shadow=2,text=0xffffedb0.toInt())
            "High contrast" -> CaptionStyle(size=120,outline=1,opacity=80,bold=true)
            else -> CaptionStyle()
        }
        resetStyle()
        prefs.edit().putInt(CaptionNumber.Size.name,style.size).putInt(CaptionNumber.Outline.name,style.outline)
            .putInt(CaptionNumber.Shadow.name,style.shadow).putInt(CaptionNumber.Opacity.name,style.opacity)
            .putInt(CaptionColor.Text.name,style.text).putBoolean("bold",style.bold).apply()
    }
    fun activePreset(): String? {
        val current = style()
        val matches = listOf("Default", "Cinema", "High contrast").firstOrNull { name ->
            val target = when (name) {
                "Cinema" -> CaptionStyle(size = 110, outline = 2, shadow = 2, text = 0xffffedb0.toInt())
                "High contrast" -> CaptionStyle(size = 120, outline = 1, opacity = 80, bold = true)
                else -> CaptionStyle()
            }
            current.size == target.size && current.outline == target.outline &&
                current.shadow == target.shadow && current.opacity == target.opacity &&
                current.position == target.position && current.bold == target.bold &&
                current.italic == target.italic && current.text == target.text &&
                current.edge == target.edge && current.shade == target.shade &&
                current.box == target.box && current.font.isEmpty()
        }
        if (matches != null) return matches
        if (hasCustom) {
            val saved = CaptionStyle(
                size = custom.getInt(CaptionNumber.Size.name, CaptionNumber.Size.default),
                outline = if (custom.getBoolean("outlineEnabled", custom.getInt(CaptionNumber.Outline.name, CaptionNumber.Outline.default) > 0)) custom.getInt(CaptionNumber.Outline.name, CaptionNumber.Outline.default) else 0,
                shadow = if (custom.getBoolean("shadowEnabled", custom.getInt(CaptionNumber.Shadow.name, CaptionNumber.Shadow.default) > 0)) custom.getInt(CaptionNumber.Shadow.name, CaptionNumber.Shadow.default) else 0,
                opacity = if (custom.getBoolean("boxEnabled", custom.getInt(CaptionNumber.Opacity.name, CaptionNumber.Opacity.default) > 0)) custom.getInt(CaptionNumber.Opacity.name, CaptionNumber.Opacity.default) else 0,
                position = custom.getInt(CaptionNumber.Position.name, CaptionNumber.Position.default),
                bold = custom.getBoolean("bold", false),
                italic = custom.getBoolean("italic", false),
                respect = custom.getBoolean("respect", true),
                font = if (custom.getBoolean("customFont", false)) imported else "",
                text = custom.getInt(CaptionColor.Text.name, CaptionColor.Text.default),
                edge = custom.getInt(CaptionColor.Edge.name, CaptionColor.Edge.default),
                shade = custom.getInt(CaptionColor.Shade.name, CaptionColor.Shade.default),
                box = custom.getInt(CaptionColor.Box.name, CaptionColor.Box.default),
            )
            if (current == saved) return "Custom"
        }
        return null
    }
    fun style() = CaptionStyle(number(CaptionNumber.Size),if(outlineEnabled) number(CaptionNumber.Outline) else 0,
        if(shadowEnabled) number(CaptionNumber.Shadow) else 0,if (boxEnabled) number(CaptionNumber.Opacity) else 0,number(CaptionNumber.Position),
        prefs.getBoolean("bold",false),prefs.getBoolean("italic",false),flag("respect"),family,
        color(CaptionColor.Text),color(CaptionColor.Edge),color(CaptionColor.Shade),color(CaptionColor.Box))

    fun resetStyle() {
        prefs.edit().apply {
            CaptionNumber.values().forEach { remove(it.name) }
            CaptionColor.values().forEach { remove(it.name) }
            putInt(CaptionNumber.Size.name,100)
            remove("boxEnabled"); remove("shadowEnabled"); remove("outlineEnabled")
            remove("bold"); remove("italic"); remove("customFont"); remove("respect")
        }.apply()
    }
    fun importFont(uri: Uri) {
        require(uri.scheme == "content")
        fonts.mkdirs()
        val tmp = File.createTempFile("font",".tmp",context.cacheDir)
        try {
            context.contentResolver.openInputStream(uri)!!.use { input ->
                tmp.outputStream().use { out ->
                    val buffer = ByteArray(16384)
                    var total = 0
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        total += n
                        require(total <= 32*1024*1024)
                        out.write(buffer,0,n)
                    }
                }
            }
            val name = fontFamily(ByteBuffer.wrap(tmp.readBytes()))
            require(Typeface.Builder(tmp).build() != null)
            check(tmp.renameTo(File(fonts,"custom.ttf")))
            prefs.edit().putString("family",name).putBoolean("customFont",true).apply()
        } finally { tmp.delete() }
    }
}

// Use the actual family from the OpenType name table, independent of the filename.
internal fun fontFamily(data: ByteBuffer): String {
    require(data.getInt(0) in listOf(0x00010000,0x4f54544f))
    fun u16(at: Int) = data.getShort(at).toInt() and 65535
    val record = (0 until u16(4)).map { 12+16*it }.first { data.getInt(it)==0x6e616d65 }
    val table = data.getInt(record+8)
    val strings = table+u16(table+4)
    var best = -1
    var family = ""
    for (i in 0 until u16(table+2)) {
        val at = table+6+12*i
        val id = u16(at+6)
        val platform = u16(at)
        if ((id!=1 && id!=16) || platform !in 0..3 || platform==2) continue
        val score = (if (id==16) 4 else 0)+(if (u16(at+4)==0x409) 2 else 0)+(if (platform==3) 1 else 0)
        val len = u16(at+8)
        if (score <= best || len !in 1..512) continue
        val bytes = ByteArray(len)
        data.position(strings+u16(at+10))
        data.get(bytes)
        val name = String(bytes,if (platform==1) Charsets.US_ASCII else Charsets.UTF_16BE).trim()
        if (name.isNotBlank() && name.none { it.isISOControl() }) { family = name; best = score }
    }
    require(family.isNotEmpty())
    return family
}

/** Only style preferences participate. Track selections and files are outside the edit session. */
internal class SubtitleHistory(private val settings: SubtitleSettings) {
    private val prefs = settings.prefs
    private val keys = CaptionNumber.values().map { it.name } + CaptionColor.values().map { it.name } +
        listOf("bold","italic","respect","customFont","outlineEnabled","shadowEnabled","boxEnabled","lift")
    private fun snapshot() = prefs.all.filterKeys { it in keys }
    private var current = snapshot()
    private val undo = ArrayDeque<Map<String,Any?>>()
    private val redo = ArrayDeque<Map<String,Any?>>()
    val canUndo get() = undo.isNotEmpty()
    val canRedo get() = redo.isNotEmpty()
    fun commit() {
        val next=snapshot()
        if(next==current) return
        if(undo.size>=50) undo.removeFirst()
        undo.addLast(current)
        redo.clear()
        current=next
    }
    fun move(forward:Boolean) {
        val target=(if(forward) redo else undo).removeLastOrNull() ?: return
        (if(forward) undo else redo).addLast(current)
        prefs.edit().apply {
            keys.forEach { key ->
                when(val v=target[key]) {
                    is Boolean -> putBoolean(key,v)
                    is Int -> putInt(key,v)
                    else -> remove(key)
                }
            }
        }.apply()
        current=target
    }
}
