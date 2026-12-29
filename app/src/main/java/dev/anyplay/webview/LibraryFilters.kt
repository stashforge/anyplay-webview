package dev.anyplay.webview

import android.content.SharedPreferences

internal fun SharedPreferences.accepts(v: LibraryEntry, shorts: Boolean = false): Boolean {
    val allow = getStringSet(if (shorts) "shortIncluded" else "included",null).orEmpty()
    val deny = getStringSet(if (shorts) "shortExcluded" else "excluded",null).orEmpty()
    if (allow.isNotEmpty() && allow.none { v.path.inside(it) }) return false
    if (deny.any { v.path.inside(it) }) return false
    if (!getBoolean("hidden",false) && (v.name.startsWith('.') || v.path.contains("/."))) return false
    if (shorts) return v.qualifies(getInt("limit",180),getString("orientationFilter",null) ?: "Portrait",getBoolean("squares",false))
    return v.duration >= getInt("minLength",0)*1000L && v.bytes >= getInt("minSize",0)*1048576L
}

/** Changing a child must never lift an exclusion on its parent or siblings. */
internal class FolderVisibility(private val before: Set<String>, folders: List<String>) {
    private val selected = folders.toSet()
    private val inherited = selected.filter { path ->
        before.any { it !in selected && path.inside(it) }
    }.toSet()
    private val editable = selected - inherited
    val canEdit get() = editable.isNotEmpty()
    val hasInherited get() = inherited.isNotEmpty()
    val hidden = selected.count { path -> before.any { path.inside(it) } }

    fun update(exclude: Boolean): Set<String> =
        if (exclude) rootsOnly(before + editable).toSet() else before - editable
}
