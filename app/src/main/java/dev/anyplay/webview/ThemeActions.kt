package dev.anyplay.webview

import android.app.Activity
import android.view.View
import android.widget.LinearLayout
import java.util.UUID

internal fun themeSwatches(host:Activity, colors:List<Int>, ink:Int) = LinearLayout(host).apply {
    colors.forEachIndexed { index,shade ->
        addView(View(host).apply {
            background=host.sheetShape(shade,9,blendColor(shade,ink,.28f))
        },LinearLayout.LayoutParams(host.px(18),host.px(18)).apply {
            if(index>0) marginStart=-host.px(5)
        })
    }
}

internal fun confirmThemeDelete(host:Activity,p:ThemePalette,refresh:()->Unit) {
    libraryDialog(host,"Delete ${p.label}?","This removes the saved theme.").apply {
        confirm("Delete",true) { CustomThemes(host).delete(p.id); refresh(); true }
    }.show()
}

internal fun themeActions(host:Activity,palette:Appearance,p:ThemePalette,
                          edit:(ThemePalette)->Unit,refresh:()->Unit) {
    val custom=p.id.startsWith("custom:")
    fun name(copy:Boolean) {
        val target=if(copy) p.copy(id="custom:"+UUID.randomUUID()) else p
        val initial=if(copy) p.label.take(19)+" copy" else p.label
        libraryDialog(host,if(copy) "Duplicate theme" else "Rename theme").prompt(
            initial,"Save",label="Theme name",validate={ palette.nameProblem(it,target.id) }) {
            CustomThemes(host).save(target.copy(label=it.trim()),activate=false)
            refresh()
        }
    }
    val shades=listOf(Role.BACKGROUND,Role.CONTROL).map { p.value(palette.light,it) } + p.accent
    val sample=themeSwatches(host,shades,palette.color(R.color.text_primary))
    libraryDialog(host,p.label,titleEnd=sample).apply {
        if(custom) {
            row("Edit colours",R.drawable.ms_palette,tone=ActionTone.PRIMARY) { edit(p) }
            row("Rename",R.drawable.lib_edit) { name(false) }
        }
        row("Duplicate",R.drawable.lib_copy) { name(true) }
        if(custom) {
            divider()
            row("Delete theme",R.drawable.action_delete,tone=ActionTone.DESTRUCTIVE) {
                confirmThemeDelete(host,p,refresh)
            }
        }
        cancelAction()
    }.show()
}
