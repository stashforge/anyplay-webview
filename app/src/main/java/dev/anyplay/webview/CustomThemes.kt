package dev.anyplay.webview

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** The first eleven fields remain compatible with older saved palettes. */
internal object ThemeCodec {
    private fun encodeStyle(s:ModeStyle) = JSONObject().apply {
        put("seed",s.seed)
        put("panel",s.panel)
        put("primary",s.primary)
        put("secondary",s.secondary)
        put("overrides",JSONArray(s.overrides.map { it.name }))
    }
    private fun decodeStyle(o:JSONObject?):ModeStyle {
        if(o==null) return ModeStyle()
        fun color(name:String)=if(o.isNull(name)) null else o.getInt(name)
        val keys=o.optJSONArray("overrides") ?: JSONArray()
        val locks=(0 until keys.length()).mapNotNull { i -> Role.entries.find { it.name==keys.optString(i) } }
        return ModeStyle(color("seed"),color("panel"),color("primary"),color("secondary"),locks.toSet())
    }
    fun encode(p:ThemePalette)=JSONArray(listOf(p.label,p.darkBg,p.darkCard,p.darkSearch,p.darkControl,
        p.lightBg,p.lightCard,p.lightSearch,p.lightControl,p.accent,p.secondaryDot))
        .put(encodeStyle(p.darkStyle)).put(encodeStyle(p.lightStyle)).put(p.linked).toString()

    fun decode(id:String,raw:String):ThemePalette {
        val a=JSONArray(raw)
        return ThemePalette(id,a.getString(0),a.getInt(1),a.getInt(2),a.getInt(3),a.getInt(4),
            a.getInt(5),a.getInt(6),a.getInt(7),a.getInt(8),a.getInt(9),a.getInt(10),
            decodeStyle(a.optJSONObject(11)),decodeStyle(a.optJSONObject(12)),a.optBoolean(13,false))
    }
}

internal fun Appearance.nameProblem(name:String,id:String):String? = when {
    name.isBlank() -> "Enter a name"
    name.trim().length>24 -> "Use up to 24 characters"
    themePresets.any { it.id!=id && it.label.equals(name.trim(),true) } -> "Name already used"
    else -> null
}

internal class CustomThemes(context:Context) {
    private val prefs=context.getSharedPreferences("appearance",0)
    private val ids get()=prefs.getStringSet("savedThemes",null).orEmpty()
    fun list()=ids.mapNotNull { id ->
        runCatching { ThemeCodec.decode(id,prefs.getString(id,null).orEmpty()) }.getOrNull()
    }.sortedBy { it.label.lowercase() }
    fun save(p:ThemePalette,activate:Boolean=p.id !in ids) {
        require(p.id.startsWith("custom:"))
        val edit=prefs.edit().putStringSet("savedThemes",ids+p.id).putString(p.id,ThemeCodec.encode(p))
        if(activate) edit.putString("theme",p.id).remove("accent")
        edit.apply()
    }
    fun delete(id:String) {
        require(id.startsWith("custom:"))
        val edit=prefs.edit().putStringSet("savedThemes",ids-id).remove(id)
        if(prefs.getString("theme",null)==id) edit.remove("theme").remove("accent")
        edit.apply()
    }
}
