package dev.anyplay.webview

import android.content.Context

internal class ColorHistory(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("colour-picker", Context.MODE_PRIVATE)
    val colors get() = prefs.getString("recent",null).orEmpty().split(',')
        .mapNotNull(String::toIntOrNull).distinct().take(8)
    private fun write(values:List<Int>) =
        prefs.edit().putString("recent",values.distinct().take(8).joinToString(",")).apply()
    fun remember(color:Int) = write(listOf(color)+colors)
    fun forget(color:Int) = write(colors-color)
}
