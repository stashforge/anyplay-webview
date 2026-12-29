package dev.anyplay.webview

import java.util.Locale
import kotlin.math.*

internal enum class ColorFormat(val hint:String, val label:String = "") {
    HEX("#RRGGBB"), ARGB("0xAARRGGBB"), RGB("R, G, B"), HSL("H, S%, L%"),
    HSV("H, S%, V%", "HSV / HSB"), HWB("H, W%, B%"), CMYK("C%, M%, Y%, K%"),
    SRGB("R G B (0–1)", "sRGB"), LAB("L, a, b","Lab"), LCH("L, C, H"),
    OKLAB("L, a, b","OKLab"), OKLCH("L, C, H","OKLCH");
    val title get() = label.ifEmpty { name }
}

/** Formats are projections of one exact RGB value. Never parse formatted output on Apply. */
internal object ColorParser {
    private val wrapper=Regex("""([a-z-]+)\(([^()]*)\)""")
    private val hex=Regex("[0-9a-f]+")
    private val number=Regex("""[+-]?(?:\d+(?:\.\d*)?|\.\d+)(?:e[+-]?\d+)?""")
    private val separators=Regex("""\s*,\s*|\s+""")
    private val formats=ColorFormat.entries.associateBy { it.name.lowercase() } + mapOf(
        "rgba" to ColorFormat.RGB,"hsla" to ColorFormat.HSL,"hsb" to ColorFormat.HSV,
        "hsva" to ColorFormat.HSV,"device-cmyk" to ColorFormat.CMYK)

    fun parse(raw:String, selected:ColorFormat=ColorFormat.HEX):Pair<ColorFormat,Int>? {
        val text=raw.trim().lowercase(Locale.ROOT)
        if (text.length !in 1..128) return null
        val digits=if(text.startsWith("#")) text.drop(1) else text.removePrefix("0x")
        if (hex.matches(digits) && (selected in listOf(ColorFormat.HEX,ColorFormat.ARGB) || text.startsWith("#") || text.startsWith("0x") || digits.length==6 || digits.length==8)) {
            val android=text.startsWith("0x") || selected==ColorFormat.ARGB
            val expanded=when(digits.length) {
                3,4 -> digits.map { "$it$it" }.joinToString("")
                6,8 -> digits
                else -> return null
            }
            val rgb=if(android) expanded.takeLast(6) else expanded.take(6)
            return (if(android) ColorFormat.ARGB else ColorFormat.HEX) to (rgb.toInt(16) or -0x1000000)
        }
        val match=wrapper.matchEntire(text)
        val tag=match?.groupValues?.get(1)
        var body=match?.groupValues?.get(2)?.trim() ?: text
        val format=when {
            tag=="color" && body.startsWith("srgb ") -> { body=body.removePrefix("srgb ").trim(); ColorFormat.SRGB }
            tag=="argb" -> {
                val components=body.split(separators)
                if(components.size!=4 || components[0].toIntOrNull() !in 0..255) return null
                body=components.drop(1).joinToString(" ")
                ColorFormat.RGB
            }
            tag!=null -> formats[tag] ?: return null
            selected==ColorFormat.HEX || selected==ColorFormat.ARGB ->
                if ('%' in body || '°' in body) ColorFormat.HSL else ColorFormat.RGB
            else -> selected
        }
        fun scalar(s:String):Double? = if(number.matches(s)) s.toDoubleOrNull()?.takeIf { it.isFinite() } else null
        fun alpha(s:String):Boolean {
            val a=scalar(s.removeSuffix("%")) ?: return false
            return a in 0.0..(if(s.endsWith("%")) 100.0 else 1.0)
        }
        if ('/' in body) {
            if(!alpha(body.substringAfter('/').trim())) return null
            body=body.substringBefore('/').trim()
        }
        val parts=body.split(separators)
        val count=if(format==ColorFormat.CMYK) 4 else 3
        if(tag in listOf("rgba","hsla","hsva") && parts.size==count && '/' !in text) return null
        if(parts.size!=count && !(parts.size==count+1 && '/' !in text && alpha(parts.last()))) return null
        fun component(i:Int, max:Double, min:Double=0.0, percentage:Boolean=true):Double? {
            val s=parts[i]
            val pct=s.endsWith("%")
            if (pct && !percentage) return null
            val n=scalar(s.removeSuffix("%")) ?: return null
            return (if(pct) n/100*max else n).takeIf { it in min..max }
        }
        fun angle(i:Int):Double? {
            val s=parts[i]
            val unit=listOf("turn","grad","rad","deg","°").firstOrNull { s.endsWith(it) }.orEmpty()
            val n=scalar(s.removeSuffix(unit)) ?: return null
            val degrees=n*when(unit) { "turn"->360.0; "grad"->.9; "rad"->180/PI; else->1.0 }
            return if(degrees.isFinite()) (degrees%360+360)%360 else null
        }
        val color=when(format) {
            ColorFormat.RGB,ColorFormat.SRGB -> {
                val max=if(format==ColorFormat.RGB) 255.0 else 1.0
                val (r,g,b)=(0..2).map { (component(it,max) ?: return null)/max }
                opaqueRgb(r,g,b)
            }
            ColorFormat.CMYK -> {
                val (c,m,y,k)=(0..3).map { (component(it,100.0) ?: return null)/100 }
                opaqueRgb((1-c)*(1-k),(1-m)*(1-k),(1-y)*(1-k))
            }
            ColorFormat.HSL,ColorFormat.HSV,ColorFormat.HWB -> {
                val h=(angle(0) ?: return null)/60
                val s=(component(1,100.0) ?: return null)/100
                val v=(component(2,100.0) ?: return null)/100
                val c=when(format) {
                    ColorFormat.HSL -> (1-abs(2*v-1))*s
                    ColorFormat.HWB -> max(0.0,1-s-v)
                    else -> v*s
                }
                val offset=when(format) {
                    ColorFormat.HSL -> v-c/2
                    ColorFormat.HWB -> s/max(1.0,s+v)
                    else -> v-c
                }
                fun channel(n:Int)=offset+c*(abs((h+n)%6-3)-1).coerceIn(0.0,1.0)
                opaqueRgb(channel(0),channel(4),channel(2))
            }
            ColorFormat.LAB,ColorFormat.LCH,ColorFormat.OKLAB,ColorFormat.OKLCH -> {
                val ok=format==ColorFormat.OKLAB || format==ColorFormat.OKLCH
                val polar=format==ColorFormat.LCH || format==ColorFormat.OKLCH
                val l=component(0,if(ok) 1.0 else 100.0) ?: return null
                fun axis(i:Int):Double? {
                    val scale=if(ok) .4 else if(polar) 150.0 else 125.0
                    val value=scalar(parts[i].removeSuffix("%")) ?: return null
                    return (if(parts[i].endsWith("%")) value*scale/100 else value).takeIf { abs(it)<=1000 }
                }
                val a=axis(1) ?: return null
                if(polar && a<0) return null
                (if(polar) Lab.polar(l,a,angle(2) ?: return null) else Lab(l,a,axis(2) ?: return null)).rgb(ok)
            }
            else -> return null
        }
        return format to color
    }

    fun format(color:Int, format:ColorFormat=ColorFormat.HEX):String {
        fun n(d:Double)=String.format(Locale.ROOT,"%.6f",d).trimEnd('0').trimEnd('.').let { if(it=="-0") "0" else it }
        fun pct(x:Double)=n(x*100)+"%"
        val hex=String.format(Locale.ROOT,"%06X",color and 0xffffff)
        val rgb=channels(color)
        val (r,g,b)=rgb
        val v=rgb.max()
        val low=rgb.min()
        val d=v-low
        val l=(v+low)/2
        val hue=if(d==0.0) 0.0 else (360+60*when(v) { r->(g-b)/d; g->(b-r)/d+2; else->(r-g)/d+4 })%360
        return when(format) {
            ColorFormat.HEX -> "#$hex"
            ColorFormat.ARGB -> "0xFF$hex"
            ColorFormat.RGB -> rgb.joinToString { (it*255).roundToInt().toString() }
            ColorFormat.SRGB -> rgb.joinToString(" ") { n(it) }
            ColorFormat.HSL -> "${n(hue)}, ${pct(if(d==0.0) 0.0 else d/(1-abs(2*l-1)))}, ${pct(l)}"
            ColorFormat.HSV -> "${n(hue)}, ${pct(if(v==0.0) 0.0 else d/v)}, ${pct(v)}"
            ColorFormat.HWB -> "${n(hue)}, ${pct(low)}, ${pct(1-v)}"
            ColorFormat.CMYK -> (rgb.map { if(v==0.0) 0.0 else 1-it/v } + (1-v)).joinToString { pct(it) }
            else -> {
                val lab=Lab.from(color,format==ColorFormat.OKLAB || format==ColorFormat.OKLCH)
                val polar=format==ColorFormat.LCH || format==ColorFormat.OKLCH
                with(lab) { if(polar) "${n(this.l)}, ${n(chroma)}, ${n(this.hue)}" else "${n(this.l)}, ${n(this.a)}, ${n(this.b)}" }
            }
        }
    }
}
