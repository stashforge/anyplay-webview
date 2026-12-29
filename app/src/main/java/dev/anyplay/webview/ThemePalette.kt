package dev.anyplay.webview

internal data class ThemePalette(
    val id: String,
    val label: String,
    val darkBg: Int,
    val darkCard: Int,
    val darkSearch: Int,
    val darkControl: Int,
    val lightBg: Int,
    val lightCard: Int,
    val lightSearch: Int,
    val lightControl: Int,
    val accent: Int,
    val secondaryDot: Int,
    val darkStyle: ModeStyle = ModeStyle(),
    val lightStyle: ModeStyle = ModeStyle(),
    val linked: Boolean = false,
)

internal enum class Role(val title:String) {
    BACKGROUND("Background"), CARD("Cards"), SEARCH("Search bar"), CONTROL("Controls"),
    PANEL("Dialogs and sheets"), PRIMARY("Primary text"), SECONDARY("Secondary text");
    val isSurface get() = this != PRIMARY && this != SECONDARY
    companion object {
        val surfaces = entries.filter { it.isSurface }
    }
}

internal data class ModeStyle(
    val seed:Int? = null,
    val panel:Int? = null,
    val primary:Int? = null,
    val secondary:Int? = null,
    val overrides:Set<Role> = emptySet()
)

internal fun ThemePalette.style(light:Boolean) = if(light) lightStyle else darkStyle
internal fun ThemePalette.withStyle(light:Boolean,s:ModeStyle) =
    if(light) copy(lightStyle=s) else copy(darkStyle=s)

internal fun ThemePalette.value(light:Boolean, role:Role):Int {
    val s=style(light)
    return when(role) {
        Role.BACKGROUND -> if(light) lightBg else darkBg
        Role.CARD -> if(light) lightCard else darkCard
        Role.SEARCH -> if(light) lightSearch else darkSearch
        Role.CONTROL -> if(light) lightControl else darkControl
        Role.PANEL -> s.panel ?: if(light) lightCard else blendColor(darkCard,darkBg,.92f)
        Role.PRIMARY -> s.primary ?: if(light) 0xff161618.toInt() else 0xffdedee1.toInt()
        Role.SECONDARY -> s.secondary ?: if(light) 0xff505055.toInt() else 0xffadadb3.toInt()
    }
}

internal fun ThemePalette.withValue(light:Boolean, role:Role, color:Int):ThemePalette {
    val s=style(light)
    return when(role) {
        Role.BACKGROUND -> if(light) copy(lightBg=color) else copy(darkBg=color)
        Role.CARD -> if(light) copy(lightCard=color) else copy(darkCard=color)
        Role.SEARCH -> if(light) copy(lightSearch=color) else copy(darkSearch=color)
        Role.CONTROL -> if(light) copy(lightControl=color) else copy(darkControl=color)
        Role.PANEL -> withStyle(light,s.copy(panel=color))
        Role.PRIMARY -> withStyle(light,s.copy(primary=color))
        Role.SECONDARY -> withStyle(light,s.copy(secondary=color))
    }
}

internal object ThemeContrast {
    private fun luminance(color:Int):Double {
        val (r,g,b)=channels(color).map { if(it<=.04045) it/12.92 else Math.pow((it+.055)/1.055,2.4) }
        return .2126*r+.7152*g+.0722*b
    }
    fun onColor(color:Int) = if(luminance(color)>.17913) -0x1000000 else -1
    fun ratio(a:Int,b:Int):Double {
        val x=luminance(a)+.05
        val y=luminance(b)+.05
        return maxOf(x,y)/minOf(x,y)
    }
    fun minimum(p:ThemePalette,light:Boolean,color:Int) =
        Role.surfaces.minOf { ratio(p.value(light,it),color) }

    fun readable(p:ThemePalette,light:Boolean,color:Int,threshold:Double=4.5):Int {
        if(minimum(p,light,color)>=threshold) return color
        val source=Lab.from(color)
        val target=if(light) 0.0 else 1.0
        var lo=0.0
        var hi=1.0
        repeat(12) {
            val mid=(lo+hi)/2
            val candidate=source.copy(l=source.l+(target-source.l)*mid).rgb()
            if(minimum(p,light,candidate)>=threshold) hi=mid else lo=mid
        }
        return source.copy(l=source.l+(target-source.l)*hi).rgb()
    }
}

internal fun ThemePalette.readableAccent(light:Boolean,color:Int=accent) =
    ThemeContrast.readable(this,light,color,5.5)
