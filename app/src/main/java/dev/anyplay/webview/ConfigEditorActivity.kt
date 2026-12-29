package dev.anyplay.webview

import android.app.Activity
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.widget.*
import android.widget.LinearLayout.LayoutParams
import dev.anyplay.webview.player.MpvFiles

@Suppress("DEPRECATION")
internal fun Activity.editorMotion(open: Boolean) {
    val (enter,exit) = when (motionStyle()) {
        PARALLAX -> if (open) R.anim.page_in to R.anim.page_recede else R.anim.page_return to R.anim.page_out
        ZOOM -> if (open) R.anim.zoom_in to android.R.anim.fade_out else android.R.anim.fade_in to R.anim.zoom_out
        SLIDE -> if (open) R.anim.sidebar_enter to 0 else 0 to R.anim.sidebar_exit
        else -> 0 to 0
    }
    overridePendingTransition(enter,exit)
}

class ConfigEditorActivity : Activity() {
    private val palette by lazy { Appearance(this) }
    private val files by lazy { MpvFiles(this) }
    private val accent by lazy { palette.color(R.color.accent) }
    private val ink by lazy { palette.color(R.color.text_primary) }
    private val muted by lazy { palette.color(R.color.text_secondary) }
    private val surface by lazy { palette.color(R.color.card_surface) }
    private val importing get() = intent.data != null
    private lateinit var field: CodeField
    private var scriptTitle = "untitled"
    private lateinit var search: EditText
    private lateinit var status: TextView
    private lateinit var document: Draft
    private val rename get() = document.name == null || (importing && document.name !in files.configs)
    private fun dp(n: Int) = (n*resources.displayMetrics.density).toInt()
    private fun message(value: String) = Toast.makeText(this,value,Toast.LENGTH_SHORT).show()
    private fun rounded(color: Int,radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    // Keep the edit buffer in memory across rotation, outside the size-limited state Bundle.
    private data class Draft(val name: String?,val original: String,val text: String = original,
                             val script: String = name?.removeSuffix(".lua") ?: "untitled",
                             val cursor: Int = 0,val x: Int = 0,val y: Int = 0,
                             val readOnly: Boolean = false,val sourceLabel: String = "")

    override fun onRetainNonConfigurationInstance(): Any? =
        if (!::field.isInitialized) null else document.copy(text = field.text.toString(),
            script = scriptTitle,cursor = field.selectionStart,x = field.scrollX,y = field.scrollY)

    override fun onCreate(state: Bundle?) {
        if (palette.light) setTheme(android.R.style.Theme_Material_Light_NoActionBar)
        super.onCreate(state)
        val bg = palette.color(R.color.app_background)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        if (palette.light) window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
            if (Build.VERSION.SDK_INT >= 35) setOnApplyWindowInsetsListener { v, insets ->
                val safe = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
                v.setPadding(safe.left,safe.top,safe.right,safe.bottom)
                insets
            }
        }
        setContentView(root)
        val restored = lastNonConfigurationInstance as? Draft
        if (restored != null) { showEditor(root,restored); return }
        root.addView(ProgressBar(this),LayoutParams(dp(40),dp(40)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        Thread {
            val loaded = runCatching { load() }
            runOnUiThread {
                if (!isFinishing && !isDestroyed) loaded.fold({ showEditor(root,it) }, {
                    message("Choose a UTF-8 .lua, mpv.conf or input.conf file up to 512 KB.")
                    finish()
                })
            }
        }.start()
    }

    private fun load(): Draft {
        val uri = intent.data
        if (uri == null) {
            val name = intent.getStringExtra("file")
            val source = name?.let(files::source)
            return Draft(
                name,
                name?.let(files::read).orEmpty(),
                readOnly = source != null,
                sourceLabel = source?.kind?.label.orEmpty(),
            )
        }
        require(uri.scheme == "content")
        val name = contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: error("Missing name")
        require(name in files.configs || name.endsWith(".lua"))
        val bytes = contentResolver.openInputStream(uri)!!.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(8192)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                require(out.size() + n <= 524288)
                out.write(buf,0,n)
            }
            out.toByteArray()
        }
        val value = bytes.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
        require('\u0000' !in value)
        return Draft(name,value)
    }

    private fun row() = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
    private fun label(value: String,size: Float,color: Int) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
    }
    private fun button(value: String, action: () -> Unit) = label(value,14f,accent).apply {
        gravity = Gravity.CENTER
        typeface = compactTitleFace
        minHeight = dp(48)
        minWidth = dp(48)
        setPadding(dp(12),0,dp(12),0)
        pressFeedback(12)
        setOnClickListener { action() }
    }
    private fun icon(res: Int, description: String, action: () -> Unit) = ImageButton(this).apply {
        setImageResource(res)
        contentDescription = description
        setColorFilter(ink)
        background = null
        minimumWidth = dp(48)
        minimumHeight = dp(48)
        pressFeedback(24)
        setOnClickListener { action() }
    }
    private fun input(prompt: String) = EditText(this).apply {
        setSingleLine()
        textSize = 15f
        setTextColor(ink)
        setHintTextColor(muted)
        hint = prompt
        contentDescription = prompt
        setPadding(dp(12),0,dp(12),0)
        background = rounded(surface,12)
    }

    private fun showEditor(root: LinearLayout,draft: Draft) {
        root.removeAllViews()
        document = draft
        scriptTitle = draft.script.ifBlank { "untitled" }
        search = input("Find in file")
        field = CodeField(this,palette).apply {
            hint = when (draft.name) {
                "input.conf" -> "RIGHT seek 10\nLEFT seek -10"
                "mpv.conf" -> "sub-scale=1.1"
                else -> "-- Lua script"
            }
            setText(draft.text)
            setSelection(draft.cursor.coerceIn(0,length()))
            if (draft.readOnly) {
                keyListener = null
                setTextIsSelectable(true)
            }
            post { scrollTo(draft.x,draft.y) }
        }
        val header = row().apply { setPadding(dp(8),dp(8),dp(16),dp(8)) }
        header.addView(icon(R.drawable.ic_back,"Back") { close() })
        status = label("",12f,muted)
        fun updateStatus(line: Int) {
            if (draft.readOnly) {
                status.text = if (draft.sourceLabel.isNotBlank()) "From ${draft.sourceLabel} · Read-only" else "Read-only"
                return
            }
            val dirty = importing || !android.text.TextUtils.equals(field.text,draft.original)
            status.text = getString(if (dirty) R.string.editor_dirty else R.string.editor_line,line)
        }
        updateStatus(1)
        field.onCursor = { line,_ -> updateStatus(line) }
        field.addTextChangedListener(afterEdit {
            updateStatus((field.layout?.getLineForOffset(field.selectionStart.coerceAtLeast(0)) ?: 0)+1)
        })
        val titleLabel = label(if (rename) getString(R.string.lua_filename, scriptTitle) else draft.name!!,Ui.compact,ink).apply {
            typeface = compactTitleFace
            setSingleLine()
            maxWidth = dp(188)
            ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
        }
        val titleRow = row().apply {
            addView(titleLabel, LayoutParams(-2,-2))
            if (rename) {
                addView(ImageView(this@ConfigEditorActivity).apply {
                    setImageResource(R.drawable.lib_edit)
                    setColorFilter(muted)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }, LayoutParams(dp(16),dp(16)).apply { marginStart = dp(6); marginEnd = dp(4) })
                pressFeedback(12)
                setOnClickListener {
                    libraryDialog(this@ConfigEditorActivity, "Rename script").prompt(
                        initial = scriptTitle,
                        action = "Done",
                        label = "Script name",
                        helper = "Saved as .lua",
                        validate = { value ->
                            if (scriptName(value) == null) "Use 1–80 letters, digits, hyphens or underscores"
                            else null
                        },
                    ) { updated ->
                        scriptTitle = updated.trim().removeSuffix(".lua")
                        titleLabel.text = getString(R.string.lua_filename, scriptTitle)
                        updateStatus((field.layout?.getLineForOffset(field.selectionStart.coerceAtLeast(0)) ?: 0)+1)
                    }
                }
            }
        }
        header.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(titleRow)
            addView(status)
        }, LayoutParams(0,-2,1f))
        val find = row().apply {
            visibility = View.GONE
            setPadding(dp(16),0,dp(8),dp(8))
            addView(search, LayoutParams(0,dp(48),1f))
            addView(button("Next") { findNext() })
            addView(icon(R.drawable.ms_close,"Close search") { hideSearch() })
        }
        header.addView(icon(R.drawable.ic_material_search,"Find in file") {
            if (find.visibility == View.VISIBLE) hideSearch() else {
                find.visibility = View.VISIBLE
                find.revealControls()
                search.requestFocus()
                search.selectAll()
                search.post { getSystemService(android.view.inputmethod.InputMethodManager::class.java).showSoftInput(search,0) }
            }
        })
        search.imeOptions = EditorInfo.IME_ACTION_SEARCH
        search.setOnEditorActionListener { _,_,_ -> findNext(); true }
        if (draft.readOnly) {
            if (draft.name?.startsWith("script-opts/") != true) {
                header.addView(button("Edit copy") {
                    showEditor(root, draft.copy(readOnly = false, original = "", text = field.text.toString()))
                })
            }
        } else {
            header.addView(icon(R.drawable.ic_material_round_save,"Save") { save() }.apply {
                setColorFilter(accent)
            })
        }
        ThemeTrial.bar(this) { action ->
            close { ThemeTrial.respond(this,action) }
        }?.let { root.addView(it,LayoutParams(-1,-2)) }
        root.addView(header)
        root.addView(find)
        root.addView(field, LayoutParams(-1,0,1f))
        if (!draft.readOnly) {
            val keys = row().apply { setPadding(dp(8),0,dp(8),0) }
            keys.addView(button("Undo") { field.onTextContextMenuItem(android.R.id.undo) })
            keys.addView(button("Redo") { field.onTextContextMenuItem(android.R.id.redo) })
            editorKeys(draft.name).forEach { key ->
                keys.addView(button(if (key.isBlank()) "Tab" else key.trimEnd()) {
                    val start = minOf(field.selectionStart,field.selectionEnd).coerceAtLeast(0)
                    val end = maxOf(field.selectionStart,field.selectionEnd).coerceAtLeast(start)
                    field.requestFocus()
                    field.text.replace(start,end,key)
                    field.setSelection(start+key.length)
                }.apply { typeface = Typeface.MONOSPACE; setTextColor(ink) })
            }
            if (!importing && draft.name != null && files.source(draft.name)==null && draft.original.isNotEmpty()) {
                keys.addView(button("Delete") {
                    confirm("Delete ${draft.name}?","Delete") {
                        runCatching { files.remove(draft.name) }.onSuccess { done() }
                            .onFailure { message("Could not delete file") }
                    }
                })
            }
            root.addView(HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                addView(keys)
            })
        }
    }

    private fun hideSearch() {
        (search.parent as View).visibility = View.GONE
        field.requestFocus()
    }

    private fun findNext() {
        val value = search.text.toString()
        if (value.isEmpty()) return
        val start = nextMatch(field.text,value,field.selectionEnd)
        if (start < 0) { search.error = "No matches"; return }
        field.requestFocus()
        field.setSelection(start,start+value.length)
        field.bringPointIntoView(start)
    }

    private fun confirm(title: String, action: String, run: () -> Unit) {
        libraryDialog(this,title).apply {
            confirm(action,danger = true) { run(); true }
        }.show()
    }

    private fun save() {
        val name = if (rename) scriptName(scriptTitle) else document.name
        if (name == null) {
            message("Use 1–80 letters, digits, hyphens or underscores. anyplay_skip is reserved.")
            return
        }
        val value = field.text.toString()
        if (value.isBlank()) { field.error = "Enter text first"; return }
        if (!rename && !importing && value == document.original) { finish(); return }
        fun write() {
            runCatching {
                files.save(name,value)
                files.enable(name,false)
            }.onSuccess {
                message("Saved $name. Enable it to use it during playback.")
                done()
            }.onFailure { message("Could not save file. Maximum size is 512 KB.") }
        }
        if ((rename || importing) && files.exists(name)) confirm("Replace $name?","Replace",::write) else write()
    }

    private fun done() { setResult(RESULT_OK); finish() }
    private fun close(leave:()->Unit={ finish() }) {
        if (!::field.isInitialized || document.readOnly) { leave(); return }
        if (search.isShown) { hideSearch(); return }
        if (importing || field.text.toString() != document.original || (rename && scriptTitle != document.script.ifBlank { "untitled" })) {
            confirm("Discard unsaved changes?","Discard",leave)
        } else leave()
    }

    @Deprecated("Legacy activity back handling")
    override fun onBackPressed() = close()

    override fun finish() {
        super.finish()
        editorMotion(false)
    }
}
