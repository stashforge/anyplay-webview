package dev.anyplay.webview

/** Each mode remembers the actual seed separately from its editable background. */
internal object ThemeGenerator {
    fun generate(p:ThemePalette,seed:Int,light:Boolean):ThemePalette {
        val source=Lab.from(seed)
        val c=source.chroma.coerceAtMost(if(light) .05 else .044)
        val l=if(light) {
            if(source.l<.84) .925 else source.l.coerceIn(.875,.953)
        } else if(source.l>.6) .235 else source.l.coerceIn(.18,.30)
        fun tone(level:Double,factor:Double)=Lab.polar(level,c*factor,source.hue).rgb()
        val s=p.style(light)
        val colors=if(light) listOf(
            tone(l,1.0),tone(l+.034,.54),tone(l-.046,1.04),tone(l-.086,1.13),
            tone(l+.018,.74),tone(.225,.37),tone(.425,.44)
        ) else listOf(
            tone(l,1.0),tone(l-.042,.8),tone(l+.054,.95),tone(l+.095,.92),
            tone(l+.028,.86),tone(.916,.28),tone(.76,.4)
        )
        var result=p.withStyle(light,s.copy(seed=seed))
        for(role in Role.entries) if(role !in s.overrides)
            result=result.withValue(light,role,colors[role.ordinal])
        for(role in listOf(Role.PRIMARY,Role.SECONDARY)) if(role !in s.overrides)
            result=result.withValue(light,role,ThemeContrast.readable(result,light,result.value(light,role)))
        return result
    }

    fun changeBase(p:ThemePalette,seed:Int,light:Boolean):ThemePalette {
        val updated=generate(p,seed,light)
        return if(p.linked) generate(updated,seed,!light) else updated
    }

    fun overrideColor(p:ThemePalette,light:Boolean,role:Role,color:Int):ThemePalette {
        val style=p.style(light)
        return p.withStyle(light,style.copy(seed=style.seed ?: p.value(light,Role.BACKGROUND),
            overrides=style.overrides+role)).withValue(light,role,color)
    }

    fun reset(p:ThemePalette,light:Boolean,role:Role?=null):ThemePalette {
        val style=p.style(light)
        val clean=style.copy(overrides=if(role==null) emptySet() else style.overrides-role)
        val seed=style.seed ?: p.value(light,Role.BACKGROUND)
        val generated=generate(p.withStyle(light,clean),seed,light)
        return if(role==null) generated else p.withStyle(light,clean.copy(seed=seed))
            .withValue(light,role,generated.value(light,role))
    }

    fun problem(p:ThemePalette,light:Boolean):String? {
        for(role in listOf(Role.PRIMARY,Role.SECONDARY)) {
            val color=p.value(light,role)
            val surface=Role.surfaces.firstOrNull { ThemeContrast.ratio(color,p.value(light,it))<4.5 }
            if(surface!=null) return "${role.title} needs more contrast against ${surface.title.lowercase()}"
        }
        return null
    }
}
