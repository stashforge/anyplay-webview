package dev.anyplay.webview

import android.app.Activity
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.*

internal fun radioChoices(host: Activity, title: String, options: Map<String, String>,
                          selected: String, choose: (String) -> Unit) {
    libraryDialog(host, title).apply {
        options.forEach { (key, label) ->
            choiceRow(label, selected = key == selected) { choose(key) }
        }
        cancelAction()
    }.show()
}

internal fun languageName(code: String) = languageSummary(code)

/**
 * Multi-select ordered language picker using a plain comma-separated EditText
 * (no chips/tags) synchronized live with a scrollable checkbox list.
 */
internal fun languagePicker(host: Activity, title: String, current: String, choose: (String) -> Unit) {
    val palette = menuAppearance(host)
    val accent = palette.color(R.color.accent)
    val ink = palette.color(R.color.text_primary)
    val muted = palette.settingsMuted()
    val dialog = libraryDialog(host, title)

    val initialParsed = parseLanguageInput(current, commitAll = true)
    var selectedCodes = initialParsed.codes
    var customCodes = initialParsed.customCodes
    val allOptions = canonicalLanguageOptions(selectedCodes)
    var syncingText = false

    val clearButton = ImageView(host).apply {
        setImageResource(R.drawable.ms_close)
        setColorFilter(muted)
        contentDescription = "Clear languages"
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        val pad = host.px(12)
        setPadding(pad, pad, pad, pad)
        pressFeedback(24)
        visibility = if (selectedCodes.isEmpty()) View.GONE else View.VISIBLE
    }

    val input = EditText(host).apply {
        hint = "e.g. eng,tel,jpn"
        textSize = DialogMetrics.optionSize
        useSettingsFont(400)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        setSingleLine()
        setTextColor(ink)
        setHintTextColor(muted)
        accentSelection(palette)
        background = null
        minimumHeight = host.px(48)
        setPaddingRelative(0, host.px(10), 0, host.px(10))
        contentDescription = "Language codes, comma separated"
        setText(formatLanguageList(selectedCodes))
        setSelection(text.length)
    }

    val errorView = TextView(host).apply {
        textSize = 12.5f
        setTextColor(if (palette.light) 0xffa62121.toInt() else 0xffffb4ab.toInt())
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        setPadding(0, host.px(4), 0, 0)
        visibility = View.GONE
    }

    fun showError(message: String?) {
        errorView.text = message.orEmpty()
        errorView.visibility = if (message.isNullOrBlank()) View.GONE else View.VISIBLE
    }

    val fieldContainer = LinearLayout(host).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(host.px(DialogMetrics.padH), 0, host.px(DialogMetrics.padH), host.px(12))
        addView(TextView(host).apply {
            text = "Language codes (in priority order)"
            textSize = 12f
            useSettingsFont(500)
            setTextColor(accent)
            setPadding(0, 0, 0, host.px(6))
        }, LinearLayout.LayoutParams(-1, -2))
        addView(LinearLayout(host).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = palette.filledInputBackground(host, focused = true)
            setPaddingRelative(host.px(14), 0, host.px(4), 0)
            addView(input, LinearLayout.LayoutParams(0, -2, 1f))
            addView(clearButton, LinearLayout.LayoutParams(host.px(48), host.px(48)))
        }, LinearLayout.LayoutParams(-1, -2))
        addView(TextView(host).apply {
            text = "Separate codes with commas. Clear for Auto."
            textSize = 12.5f
            setTextColor(muted)
            setPadding(0, host.px(6), 0, 0)
        }, LinearLayout.LayoutParams(-1, -2))
        addView(errorView, LinearLayout.LayoutParams(-1, -2))
    }
    dialog.pinned(fieldContainer)

    val emptyView = TextView(host).apply {
        textSize = DialogMetrics.secondarySize
        setPadding(host.px(DialogMetrics.padH), host.px(16), host.px(DialogMetrics.padH), host.px(16))
        visibility = View.GONE
    }

    var displayList: List<LanguageOption> = emptyList()

    class RowHolder(
        val root: LinearLayout,
        val check: CheckBox,
        val name: TextView,
        val code: TextView,
        val badge: TextView,
        var boundChecked: Boolean = false,
        var boundCode: String = "",
        var boundRank: Int = -1,
        var boundCustom: Boolean = false,
    )

    val listView = ListView(host).apply {
        divider = null
        dividerHeight = 0
        selector = android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT)
        isVerticalScrollBarEnabled = false
        isVerticalFadingEdgeEnabled = true
        setFadingEdgeLength(host.px(20))
        setPadding(0, host.px(2), 0, host.px(6))
        clipToPadding = false
        isFastScrollEnabled = false
    }

    val errorInk = if (palette.light) 0xffa62121.toInt() else 0xffffb4ab.toInt()
    val onAccent = palette.color(R.color.on_accent)
    val accentTint = android.content.res.ColorStateList.valueOf(accent)
    val mutedTint = android.content.res.ColorStateList.valueOf(muted)
    val mediumFace = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
    val regularFace = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL)
    val padCodeStart = host.px(8)
    val padCodeEndChecked = host.px(10)

    var onRowToggle: ((LanguageOption) -> Unit)? = null

    val adapter = object : BaseAdapter() {
        override fun hasStableIds(): Boolean = true
        override fun getCount(): Int = displayList.size
        override fun getItem(position: Int): LanguageOption = displayList[position]
        override fun getItemId(position: Int): Long = displayList[position].code.hashCode().toLong()
        override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup?): View {
            val holder: RowHolder
            if (convertView == null) {
                val check = CheckBox(host).apply {
                    isClickable = false
                    isFocusable = false
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    background = null
                    buttonTintList = mutedTint
                }
                val name = TextView(host).apply {
                    textSize = DialogMetrics.optionSize
                    setTextColor(ink)
                    typeface = regularFace
                    setPaddingRelative(host.px(DialogMetrics.controlGap), host.px(8), host.px(8), host.px(8))
                }
                val code = TextView(host).apply {
                    textSize = DialogMetrics.secondarySize
                    setTextColor(muted)
                    typeface = regularFace
                    setPaddingRelative(padCodeStart, 0, 0, 0)
                }
                val badge = TextView(host).apply {
                    textSize = 12f
                    typeface = mediumFace
                    gravity = Gravity.CENTER
                    minWidth = host.px(22)
                    setPadding(host.px(6), host.px(2), host.px(6), host.px(2))
                    setTextColor(onAccent)
                    background = host.sheetShape(accent, 100)
                    visibility = View.GONE
                }
                val row = LinearLayout(host).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    minimumHeight = host.px(DialogMetrics.rowMinHeight)
                    setPaddingRelative(host.px(DialogMetrics.padH - 4), host.px(4), host.px(DialogMetrics.padH), host.px(4))
                    isClickable = true
                    isFocusable = true
                    background = null
                    pressFeedback(0)
                    addView(check, LinearLayout.LayoutParams(-2, -2))
                    addView(name, LinearLayout.LayoutParams(0, -2, 1f))
                    addView(code, LinearLayout.LayoutParams(-2, -2))
                    addView(badge, LinearLayout.LayoutParams(-2, -2))
                }
                holder = RowHolder(row, check, name, code, badge)
                row.tag = holder
            } else {
                holder = convertView.tag as RowHolder
            }
            val option = displayList[position]
            val priorityIdx = selectedCodes.indexOf(option.code)
            val checked = priorityIdx >= 0
            val isCustom = option.code in customCodes || !isKnownLanguageCode(option.code)
            if (holder.boundChecked != checked) {
                holder.check.isChecked = checked
                holder.check.jumpDrawablesToCurrentState()
                holder.check.buttonTintList = if (checked) accentTint else mutedTint
                holder.name.typeface = if (checked) mediumFace else regularFace
                holder.code.setPaddingRelative(padCodeStart, 0, if (checked) padCodeEndChecked else 0, 0)
                holder.badge.visibility = if (checked) View.VISIBLE else View.GONE
                holder.boundChecked = checked
            }
            if (holder.boundCode != option.code || holder.boundCustom != isCustom) {
                holder.name.text = option.name
                holder.code.text = if (isCustom) "${option.code} · custom" else option.code
                holder.boundCode = option.code
                holder.boundCustom = isCustom
            }
            if (checked && holder.boundRank != priorityIdx) {
                holder.badge.text = (priorityIdx + 1).toString()
                holder.boundRank = priorityIdx
            } else if (!checked) {
                holder.boundRank = -1
            }
            holder.root.contentDescription = if (checked) "${option.name}, ${option.code}, priority ${priorityIdx + 1}"
                else "${option.name}, ${option.code}"
            holder.root.setOnClickListener {
                it.selectionPulse()
                onRowToggle?.invoke(option)
            }
            return holder.root
        }
    }
    listView.adapter = adapter
    val windowHeight = host.window.decorView.height.takeIf { it > 0 } ?: host.resources.displayMetrics.heightPixels
    val fixedListHeight = minOf(host.px(DialogMetrics.rowMinHeight * 9), (windowHeight * 0.50f).toInt())
        .coerceAtLeast(host.px(DialogMetrics.rowMinHeight * 3))
    val listWrapper = LinearLayout(host).apply {
        orientation = LinearLayout.VERTICAL
        addView(emptyView, LinearLayout.LayoutParams(-1, -2))
        addView(listView, LinearLayout.LayoutParams(-1, fixedListHeight, 1f))
        minimumHeight = fixedListHeight
    }
    dialog.replaceScrollContent(listWrapper)

    fun renderRows(filterQuery: String) {
        val combinedOptions = if (selectedCodes.all { sel -> allOptions.any { it.code == sel } }) allOptions
        else allOptions + selectedCodes
            .filter { code -> allOptions.none { it.code == code } }
            .map { code -> LanguageOption(code, languageDisplayName(code)) }
        displayList = if (filterQuery.isNotBlank()) {
            combinedOptions.filter { languageOptionMatchesQuery(it, filterQuery) }
        } else {
            val rank = selectedCodes.withIndex().associate { it.value to it.index }
            combinedOptions.sortedWith(compareBy({ rank[it.code] ?: Int.MAX_VALUE }))
        }
        adapter.notifyDataSetChanged()
        listView.setSelection(0)
        if (displayList.isEmpty() && filterQuery.isNotBlank()) {
            val resolved = resolveLanguageToken(filterQuery)
            val message = when (resolved) {
                is LanguageToken.Known -> "Press , or Apply to add ${languageDisplayName(resolved.code)} (${resolved.code})"
                is LanguageToken.Custom -> "Press , or Apply to add custom code “${resolved.code}”"
                is LanguageToken.Invalid -> invalidLanguageMessage(listOf(resolved.raw)).orEmpty()
            }
            emptyView.text = message
            emptyView.setTextColor(if (resolved is LanguageToken.Invalid) errorInk else muted)
            emptyView.visibility = View.VISIBLE
            listView.visibility = View.GONE
        } else {
            emptyView.visibility = View.GONE
            listView.visibility = View.VISIBLE
        }
    }

    onRowToggle = { option ->
        val draft = parseLanguageInput(input.text.toString())
        selectedCodes = toggleLanguageCode(draft.codes, option.code)
        customCodes = customCodes.filter { it in selectedCodes }.toSet()
        val formatted = (selectedCodes + draft.invalidTokens).joinToString(",")
        syncingText = true
        input.setText(formatted)
        input.setSelection(formatted.length)
        syncingText = false
        clearButton.visibility = if (formatted.isEmpty()) View.GONE else View.VISIBLE
        showError(invalidLanguageMessage(draft.invalidTokens))
        renderRows("")
    }

    clearButton.setOnClickListener {
        it.selectionPulse()
        selectedCodes = emptyList()
        customCodes = emptySet()
        syncingText = true
        input.setText("")
        syncingText = false
        clearButton.visibility = View.GONE
        showError(null)
        renderRows("")
    }

    input.addTextChangedListener(afterEdit {
        if (syncingText) return@afterEdit
        val raw = input.text.toString()
        clearButton.visibility = if (raw.isBlank()) View.GONE else View.VISIBLE
        val parsed = parseLanguageInput(raw, commitAll = false)
        selectedCodes = parsed.codes
        customCodes = parsed.customCodes
        showError(invalidLanguageMessage(parsed.invalidTokens))
        // Keep the original text, caret and IME composition intact while typing.
        renderRows(parsed.filterQuery)
    })

    renderRows("")
    dialog.confirm("Apply") {
        val parsed = parseLanguageInput(input.text.toString(), commitAll = true)
        val error = invalidLanguageMessage(parsed.invalidTokens)
        if (error != null) {
            showError(error)
            false
        } else {
            choose(formatLanguageList(parsed.codes))
            true
        }
    }
    dialog.show()
}
