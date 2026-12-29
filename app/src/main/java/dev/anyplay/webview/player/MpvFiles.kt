package dev.anyplay.webview.player

import android.content.Context
import java.io.File

internal class MpvFiles(private val context: Context) {
    private val prefs = context.getSharedPreferences("mpv-files", 0)
    private val root = File(context.filesDir, "mpv-files")
    private val runtime = File(context.filesDir, "mpv-runtime")
    val configs = listOf("mpv.conf", "input.conf")
    val folders = MpvFolder.values().reversed().map { MpvSnapshot(context,it) }
    val scripts get() = (root.listFiles().orEmpty().map { it.name } + folders.flatMap { it.entries() })
        .filter { it.endsWith(".lua") }.distinct().sorted()
    val scriptOptions get() = folders.flatMap { it.entries("script-opts") }.distinct().sorted().map { "script-opts/$it" }
    fun source(name: String): MpvSnapshot? {
        require('/' !in name || name in scriptOptions)
        return if (File(root,name).isFile) null else folders.firstOrNull { it.root?.resolve(name)?.isFile==true }
    }
    private fun key(name: String) = source(name)?.let { it.root!!.name + "/" + name } ?: name
    private fun active(name: String) = source(name)?.root?.resolve(name) ?: file(name)
    fun enabled(name: String) = prefs.getBoolean(key(name), false)
    fun enable(name: String, value: Boolean) = prefs.edit().putBoolean(key(name), value).apply()
    private fun file(name: String): File {
        require(name in configs || (name.matches(Regex("[a-zA-Z0-9_-]{1,80}\\.lua")) && name != "anyplay_skip.lua"))
        return File(root, name)
    }
    fun exists(name: String) = active(name).isFile
    fun read(name: String) = active(name).takeIf { it.exists() }?.readText().orEmpty()
    fun save(name: String, content: String) {
        val target = file(name)
        require(content.toByteArray().size <= 524288 && '\u0000' !in content)
        root.mkdirs()
        val temp = File.createTempFile("draft", ".tmp", root)
        try {
            temp.writeText(content)
            check(temp.renameTo(target))
        } finally { temp.delete() }
    }
    fun remove(name: String) {
        enable(name, false)
        check(file(name).delete())
    }

    // This libass build has no Android font provider. mpv looks for subfont.ttf
    // in its config directory, and disables the lookup entirely with config=no.
    private fun installFallback(directory: File) {
        val font = File(directory,"subfont.ttf")
        if (font.length() == 14_700_060L) return // pinned engine v0.1.0
        val temp = File.createTempFile("font", ".tmp", directory)
        try {
            context.assets.open("subfont.ttf").use { input ->
                temp.outputStream().use { input.copyTo(it) }
            }
            check(temp.renameTo(font))
        } finally { temp.delete() }
    }

    fun options(): Map<String,String> {
        val configured = enabled("mpv.conf")
        // Never search the previous runtime config when the user has turned it off.
        val directory = if (configured) runtime else File(context.filesDir,"mpv-font-only")
        directory.mkdirs()
        runtime.mkdirs()
        if (configured) File(runtime,"mpv.conf").writeText(read("mpv.conf"))
        runCatching { installFallback(directory) }.onFailure {
            android.util.Log.w("Anyplay", "Could not install subtitle font", it)
        }
        val options = mutableMapOf("config" to "yes", "config-dir" to directory.absolutePath,
            "load-scripts" to "no", "sub-font-provider" to "none", "osd-font-provider" to "none")
        val opts = File(directory,"script-opts")
        opts.listFiles().orEmpty().forEach { check(it.delete()) }
        scriptOptions.filter(::enabled).forEach {
            opts.mkdirs()
            active(it).copyTo(File(directory,it),overwrite=true)
        }
        if (enabled("input.conf")) options["input-conf"] = active("input.conf").absolutePath
        val paths = scripts.filter(::enabled).map { active(it).absolutePath }.toMutableList()
        val builtins = listOfNotNull("anyplay_stats.lua", "anyplay_skip.lua")
        for (name in builtins) {
            val bundled = File(runtime, name)
            context.assets.open(bundled.name).use { input -> bundled.outputStream().use { input.copyTo(it) } }
            paths.add(bundled.absolutePath)
        }
        if (paths.isNotEmpty()) options["scripts"] = paths.joinToString(File.pathSeparator)
        return options
    }
}
