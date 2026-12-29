package dev.anyplay.webview

internal fun scriptName(value: String): String? {
    val base = value.trim().removeSuffix(".lua")
    return if (base != "anyplay_skip" && base.matches(Regex("[a-zA-Z0-9_-]{1,80}"))) "$base.lua" else null
}

internal fun nextMatch(text: CharSequence, query: String, offset: Int): Int {
    if (query.isEmpty()) return -1
    val match = text.indexOf(query,offset.coerceIn(0,text.length),ignoreCase = true)
    return if (match >= 0) match else text.indexOf(query,ignoreCase = true)
}

internal fun editorKeys(file: String?) = when (file) {
    "mpv.conf" -> listOf("#", "=", "-", "/", "yes", "no", "[", "]")
    "input.conf" -> listOf("#", "Ctrl+", "Alt+", "Shift+", "seek ", "cycle ", "set ")
    else -> listOf("--", "    ", "=", "(", ")", "[", "]", "'", ".")
}
