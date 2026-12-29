package dev.anyplay.webview

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.view.Gravity
import android.widget.*
import dev.anyplay.webview.player.MpvFiles
import dev.anyplay.webview.player.MpvFolder

internal class MpvSettings(private val host: Activity, private val palette: Appearance) {
    private val files = MpvFiles(host)
    private val ink = palette.color(R.color.text_primary)
    private val accent = palette.color(R.color.accent)
    private val muted = palette.color(R.color.text_secondary)
    private fun dp(n: Int) = (n * host.resources.displayMetrics.density).toInt()
    private fun label(s: String, color: Int, size: Float = SettingsUi.body) = TextView(host).apply {
        text = s
        textSize = size
        setTextColor(color)
        setPadding(dp(16),dp(12),dp(16),dp(12))
    }
    private fun toggle(file: String) = AnyplaySwitch(host,palette).apply {
        contentDescription = "Enable $file"
        isChecked = files.enabled(file)
        minHeight = dp(48)
        var ignoring = false
        setOnCheckedChangeListener { _, checked ->
            if (ignoring) return@setOnCheckedChangeListener
            if (checked && file != "skip") {
                ignoring = true
                isChecked = false
                ignoring = false
                libraryDialog(host,"Enable $file?",
                    "Only enable files you trust. Scripts and commands can access Anyplay’s private data and the network.").apply {
                    confirm("Enable") {
                        files.enable(file,true)
                        ignoring = true
                        isChecked = true
                        ignoring = false
                        true
                    }
                }.show()
            } else files.enable(file,checked)
        }
    }
    private var busy = false
    fun sync(folder: MpvFolder,tree: Uri?,refresh: () -> Unit) {
        if (busy) return
        busy = true
        val snapshot = files.folders.first { it.kind==folder }
        Thread {
            val message = runCatching {
                if (tree==null) {
                    snapshot.disconnect()
                    "Folder disconnected"
                } else "Synced ${snapshot.sync(tree)} files. Review changes before enabling."
            }.getOrDefault("Cannot sync folder. Check access and file sizes (512 KB each, 8 MB total).")
            host.runOnUiThread {
                busy = false
                if (!host.isFinishing && !host.isDestroyed) {
                    Toast.makeText(host,message,Toast.LENGTH_LONG).show()
                    refresh()
                }
            }
        }.start()
    }
    private var autoRefreshed = false
    private fun autoRefreshFolders(refresh: () -> Unit) {
        if (autoRefreshed || busy) return
        val linked = files.folders.filter { it.uri != null }
        if (linked.isEmpty()) return
        autoRefreshed = true
        busy = true
        val before = (files.configs.filter(files::exists) + files.scripts + files.scriptOptions).toSet()
        Thread {
            linked.forEach { snapshot -> runCatching { snapshot.uri?.let(snapshot::sync) } }
            val after = (files.configs.filter(files::exists) + files.scripts + files.scriptOptions).toSet()
            host.runOnUiThread {
                busy = false
                if (!host.isFinishing && !host.isDestroyed && after != before) refresh()
            }
        }.start()
    }
    fun populate(rows: LinearLayout, refresh: () -> Unit) {
        autoRefreshFolders(refresh)
        val configFolder = files.folders.first { it.kind == MpvFolder.Config }
        val luaFolder = files.folders.first { it.kind == MpvFolder.Lua }

        fun SettingsGroup.folderRow(folder: dev.anyplay.webview.player.MpvSnapshot, fallbackSummary: String) {
            val kind = folder.kind
            val path = folder.uri?.let { android.provider.DocumentsContract.getTreeDocumentId(it) }
            addView(label("", ink, SettingsUi.body).apply {
                tag = kind.name
                text = this@folderRow.label(kind.label, path ?: fallbackSummary)
                setLineSpacing(dp(2).toFloat(), 1f)
                pressFeedback(0)
                setOnClickListener {
                    fun pick() {
                        try { host.startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), kind.request) }
                        catch (_: android.content.ActivityNotFoundException) { Toast.makeText(host, "Files unavailable", Toast.LENGTH_SHORT).show() }
                    }
                    if (path == null) pick() else libraryDialog(host, kind.label, path).apply {
                        row("Refresh", R.drawable.ic_refresh) { sync(kind, folder.uri, refresh) }
                        row("Choose folder", R.drawable.ic_material_folder_open) { pick() }
                        row("Disconnect", R.drawable.ms_close) { sync(kind, null, refresh) }
                        cancelAction()
                    }.show()
                }
            })
        }

        SettingsGroup(rows, palette, "Chapter skipping").apply { tag = "skip" }.option(
            "Auto-skip openings and endings",
            "Skip marked OP and ED chapters once per video",
            files.enabled("skip")
        ) { enabled -> files.enable("skip", enabled) }

        fun SettingsGroup.entry(name: String) {
            addView(LinearLayout(host).apply {
                isBaselineAligned = false
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, dp(16), 0)
                tag = name
                val exists = files.exists(name)
                val linked = files.source(name)
                val detail = when {
                    linked != null -> "From ${linked.kind.label}"
                    name == "mpv.conf" -> if (exists) "Player options · Local" else "Player options"
                    name == "input.conf" -> if (exists) "Key bindings · Local" else "Key bindings"
                    else -> "Local script"
                }
                addView(label(name, ink, SettingsUi.body).apply {
                    text = this@entry.label(name, detail)
                    setLineSpacing(dp(2).toFloat(), 1f)
                }, LinearLayout.LayoutParams(0, -2, 1f))
                if (exists) addView(toggle(name))
                else addView(label("Create", accent).apply { setPadding(0, 0, 0, 0) })
                pressFeedback(0)
                setOnClickListener { edit(name) }
            })
        }

        val config = SettingsGroup(rows, palette, "Configuration")
        config.folderRow(configFolder, "Choose folder (reads mpv.conf, input.conf, scripts/)")
        files.configs.forEach { config.entry(it) }

        val scripts = SettingsGroup(rows, palette, "Lua scripts")
        val luaFallback = if (configFolder.uri != null) "Using scripts/ in Configuration folder"
            else "Choose folder (optional override)"
        scripts.folderRow(luaFolder, luaFallback)
        files.scripts.forEach { scripts.entry(it) }
        scripts.addView(LinearLayout(host).apply {
            tag = "scripts"
            isBaselineAligned = false
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, dp(16), 0)
            addView(label("Lua script", ink, SettingsUi.body).apply {
                text = scripts.label("Lua script", "Player scripts")
                setLineSpacing(dp(2).toFloat(), 1f)
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(label("Create", accent).apply { setPadding(0, 0, 0, 0) })
            pressFeedback(0)
            setOnClickListener { edit(null) }
        })

        if (files.scriptOptions.isNotEmpty()) {
            val opts = SettingsGroup(rows, palette, "Script options")
            files.scriptOptions.forEach { opts.entry(it) }
        }

        rows.addView(label("Folder files open read-only in the editor. New and changed files start disabled until you turn them on. Changes apply next time the player opens.", muted, SettingsUi.support).apply {
            setLineSpacing(dp(2).toFloat(), 1f)
        })
    }

    fun importFile(uri: Uri) {
        if (uri.scheme == "content") edit(null,uri)
    }

    private fun edit(name: String?, uri: Uri? = null) {
        val intent = Intent(host,ConfigEditorActivity::class.java).putExtra("file",name)
        intent.data = uri
        host.startActivityForResult(intent,83)
        host.editorMotion(true)
    }
}
