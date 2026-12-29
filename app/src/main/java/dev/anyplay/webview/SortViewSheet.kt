package dev.anyplay.webview

import android.app.Activity
import android.view.*
import android.widget.*
import android.widget.LinearLayout.LayoutParams

internal class SortViewSheet(private val host: Activity, initial: LibraryView, private val temporary: Boolean = false,
                            private val changed: (LibraryView) -> Unit) :
    AnyplayBottomSheet(host,"Sort & view") {
    private val palette = SheetColors(host)
    private val prefs = host.getSharedPreferences("library",0)
    private var state = initial
    private val initialView = initial
    private val details = detailLabels.keys.associateWith {
        prefs.getBoolean(it,it != "folderDuration" || prefs.getBoolean("duration",true))
    }.toMutableMap()
    private val initialDetails = details.toMap()
    private fun dp(n: Int) = host.px(n)

    private val defaults = LibraryView()
    private var updateResetUi: (() -> Unit)? = null

    private fun isAtDefault(): Boolean {
        val baseMatch = state.sort == defaults.sort &&
            state.descending == defaults.descending &&
            state.grid == defaults.grid &&
            (temporary || state.mode == defaults.mode)
        return baseMatch && details.values.all { it }
    }

    private fun save(next: LibraryView) {
        if (temporary) {
            state = next.copy(mode = "Tree")
            prefs.edit().apply {
                remove("detailOrder")
                details.forEach { (key,value) -> putBoolean(key,value) }
            }.apply()
            updateResetUi?.invoke()
            changed(state)
            return
        }
        state = next
        prefs.edit().apply {
            putString("mode",state.mode)
            putString("sort",state.sort)
            putBoolean("descending",state.descending)
            putBoolean("grid",state.grid)
            remove("detailOrder")
            details.forEach { (key,value) -> putBoolean(key,value) }
        }.apply()
        updateResetUi?.invoke()
        changed(next)
    }

    private fun label(value: String, size: Float, tint: Int, weight: Int = 500) = TextView(host).apply {
        text = value
        textSize = size
        useSettingsFont(weight)
        setTextColor(tint)
        gravity = Gravity.CENTER_VERTICAL
        includeFontPadding = false
    }
    private fun caption(name: String) = label(name,SettingsUi.sectionLabel,palette.muted).apply {
        isAccessibilityHeading = true
    }
    private fun section(gap: Int) = LinearLayout(host).apply {
        orientation = LinearLayout.VERTICAL
        body.addView(this,LayoutParams(-1,-2).apply { topMargin = dp(gap) })
    }

    init {
        val reset = label("Reset",14f,palette.muted).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            sheetPress()
        }
        updateResetUi = {
            val active = !isAtDefault()
            reset.isEnabled = active
            reset.alpha = if (active) 1f else 0.38f
        }
        updateResetUi?.invoke()
        header.addView(reset,LayoutParams(-2,dp(48)).apply { reset.minWidth = dp(60) })
        val modes = listOf("Tree","Folders","Library")
        val viewMode = SegmentedControl(host,palette,listOf(
            Segment("Tree"),
            Segment("Folders"),
            Segment("Videos")
        ),modes.indexOf(initial.mode).coerceAtLeast(0)) { save(state.copy(mode = modes[it])) }
        val layout = SegmentedControl(host,palette,listOf(
            Segment("List",R.drawable.ic_material_view_list),Segment("Grid",R.drawable.ic_material_grid_view)
        ),if (initial.grid) 1 else 0,!temporary) { save(state.copy(grid = it == 1)) }
        val stack = host.resources.configuration.screenWidthDp < 360 || host.resources.configuration.fontScale > 1.15f
        section(0).apply {
            addView(caption("View"))
            val row = LinearLayout(host).apply {
                orientation = if (stack) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
                if (!temporary) addView(viewMode,if (stack) LayoutParams(-1,-2) else LayoutParams(0,-2,1f))
                addView(layout,if (temporary) LayoutParams(-1,-2) else LayoutParams(dp(96),-2).apply {
                    if (stack) topMargin = dp(8) else marginStart = dp(8)
                })
            }
            addView(row,LayoutParams(-1,-2).apply { topMargin = dp(3) })
        }
        lateinit var direction: DirectionPill
        direction = DirectionPill(host,palette,initial) {
            save(state.copy(descending = !state.descending))
            direction.render(state)
        }
        val sorts = sortLabels.keys.toList()
        val sort = SegmentedControl(host,palette,sorts.map { Segment(it.removeSuffix(" added")) },
            sorts.indexOf(initial.sort).coerceAtLeast(0)) {
            save(state.copy(sort = sorts[it]))
            direction.render(state)
        }
        section(10).apply {
            val row = LinearLayout(host).apply {
                gravity = Gravity.BOTTOM
                addView(caption("Sort by"),LayoutParams(0,-2,1f).apply { bottomMargin = dp(2) })
                addView(direction,LayoutParams(-2,dp(30)))
            }
            addView(row)
            addView(sort,LayoutParams(-1,-2).apply { topMargin = dp(0) })
        }
        val tags = TagRow(host)
        val chips = linkedMapOf<String,ToggleChip>()
        fun arrange() = tags.arrange(chips.values.toList())
        detailLabels.forEach { (key,name) ->
            chips[key] = ToggleChip(host,palette,name,details.getValue(key)) {
                details[key] = it
                arrange()
                save(state)
            }.also { tags.addView(it,ViewGroup.LayoutParams(-2,-2)) }
        }
        arrange()
        section(15).apply {
            addView(caption("Show on each item"))
            addView(tags,LayoutParams(-1,-2).apply { topMargin = -dp(1) })
        }
        if (!temporary) TransferService.job?.let { job ->
            section(8).addView(label("Cancel file operation",Ui.secondary,palette.accent).apply {
                minimumHeight = dp(Ui.touch)
                setOnClickListener {
                    if (TransferService.job === job) TransferService.cancelled = true
                    closeSheet()
                }
            })
        }
        reset.setOnClickListener {
            reset.selectionPulse()
            chips.forEach { (key,chip) -> details[key] = true; chip.update(true) }
            arrange()
            save(LibraryView())
            if (!temporary) viewMode.select(modes.indexOf(state.mode))
            layout.select(0)
            sort.select(sorts.indexOf(state.sort))
            direction.render(state)
        }
        fun actionText(name: String, tint: Int, flushEnd: Boolean = false, onClick: () -> Unit) = label(name,14f,tint,500).apply {
            gravity = if (flushEnd) Gravity.END or Gravity.CENTER_VERTICAL else Gravity.CENTER
            minHeight = dp(Ui.touch)
            minWidth = dp(if (flushEnd) 48 else 64)
            setPadding(dp(12),0,if (flushEnd) 0 else dp(12),0)
            isFocusable = true
            isClickable = true
            sheetPress()
            setOnClickListener { onClick() }
        }
        val actions = LinearLayout(host).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            addView(actionText("Cancel",palette.muted) {
                details.clear()
                details.putAll(initialDetails)
                save(initialView)
                closeSheet()
            },LayoutParams(-2,-2).apply { marginEnd = dp(8) })
            addView(actionText("Done",palette.accent,flushEnd = true) { closeSheet() })
        }
        footer(actions)
    }
}
