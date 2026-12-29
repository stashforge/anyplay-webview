package dev.anyplay.webview

import android.content.Context
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*

/** The input owns keyboard and clear-button state. Results reuse the library adapter. */
internal class LibrarySearch(ctx: Context, palette: Appearance, back: (() -> Unit)?,
                             prompt: String = "Search all videos…", submitted: () -> Unit = {},
                             queryChanged: (String) -> Unit) : LinearLayout(ctx) {
    private val keyboard = ctx.getSystemService(InputMethodManager::class.java)
    private val tint = palette.color(R.color.toolbar_icon)
    private val input = EditText(ctx).apply {
        hint = prompt
        setHintTextColor(palette.color(R.color.text_secondary))
        setTextColor(palette.color(R.color.text_bright))
        textSize = Ui.body
        isSingleLine = true
        background = null
        setPadding(ctx.px(Ui.gap),0,ctx.px(8),0)
        imeOptions = EditorInfo.IME_ACTION_SEARCH
        setOnEditorActionListener { _,action,_ ->
            if (action == EditorInfo.IME_ACTION_SEARCH) { submitted(); hideKeyboard(); true } else false
        }
    }
    private val clear = ctx.iconButton(R.drawable.ms_close,"Clear search",tint) {
        input.text.clear()
        focusInput()
    }
    init {
        gravity = Gravity.CENTER_VERTICAL
        visibility = GONE
        clear.visibility = GONE
        val size = ctx.px(Ui.touch)
        if (back != null) {
            addView(ctx.iconButton(R.drawable.ic_material_round_arrow_back,"Close search",tint,back),LayoutParams(size,size))
        } else {
            // Settings already has navigation in its collapsing header.
            minimumHeight = ctx.px(SettingsUi.searchHeight)
            background = ctx.sheetShape(palette.settingsSearch(),SettingsUi.searchRadius)
            input.apply {
                textSize = SettingsUi.body
                useSettingsFont(400)
                accentSelection(palette)
                leading(R.drawable.pref_search,palette.color(R.color.accent))
                setHintTextColor(palette.settingsMuted())
                setPaddingRelative(ctx.px(20),0,ctx.px(8),0)
            }
            setOnClickListener { focusInput() }
        }
        addView(input,LayoutParams(0,size,1f))
        addView(clear,LayoutParams(size,size))
        input.addTextChangedListener(afterEdit {
            clear.visibility = if (input.text.isEmpty()) GONE else VISIBLE
            queryChanged(input.text.toString().trim())
        })
    }
    val query get() = input.text.toString().trim()
    fun focusInput() {
        input.requestFocus()
        input.post { if (input.isShown && input.hasFocus()) keyboard.showSoftInput(input,0) }
    }
    fun hideKeyboard() { keyboard.hideSoftInputFromWindow(input.windowToken,0) }
    fun restore(value: String) {
        input.setText(value)
        input.setSelection(value.length)
    }
}
