package dev.anyplay.webview

import android.app.Activity
import android.content.res.Configuration
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.*
import android.widget.LinearLayout.LayoutParams
import java.util.UUID

/** Curated base colours that derive balanced surface shades for Dark and Light modes. */
private val darkBaseChoices: LinkedHashMap<String, Int> = linkedMapOf(
    "Default" to 0xFF17171B.toInt(),
    "Slate" to 0xFF1E1E2E.toInt(),
    "Espresso" to 0xFF1B1714.toInt(),
    "Nord" to 0xFF212630.toInt(),
    "Plum" to 0xFF191724.toInt(),
    "Forest" to 0xFF151E19.toInt(),
)

private val lightBaseChoices: LinkedHashMap<String, Int> = linkedMapOf(
    "Neutral" to 0xFFF5F5F6.toInt(),
    "Cool" to 0xFFEFF1F5.toInt(),
    "Cream" to 0xFFF8F4F0.toInt(),
    "Ice" to 0xFFECEFF4.toInt(),
    "Rose" to 0xFFFAF4ED.toInt(),
    "Sage" to 0xFFECF2EF.toInt(),
)

internal class ThemeEditor(host:Activity, original:ThemePalette?, state:android.os.Bundle?,
                           finish:(Boolean)->Unit): SettingsEditor(host,original?.id ?: "create",
    if(original==null) "Create theme" else "Edit theme",finish) {
    private val store=CustomThemes(host)
    private val base=original ?: palette.activeTheme.copy(
        id=state?.getString("draftId") ?: "custom:"+UUID.randomUUID(),label="",accent=palette.raw,linked=true)
    private var draft=state?.getString("draftPalette")?.let { ThemeCodec.decode(base.id,it) } ?: base
    private var light=state?.getBoolean("previewLight",palette.light) ?: palette.light
    private var expanded=state?.getBoolean("fineTuneOpen") ?: false
    private val name=PromptField(host,palette,state?.getString("name") ?: base.label,false,"","","Theme name")
    private val preview=FrameLayout(host)
    private val fields=LinearLayout(host).apply { orientation=LinearLayout.VERTICAL }
    private var mode=PreviewMode.entries.firstOrNull { it.name==state?.getString("previewMode") }
        ?: if(host.resources.configuration.orientation==Configuration.ORIENTATION_LANDSCAPE)
            PreviewMode.LANDSCAPE else PreviewMode.PORTRAIT
    private val offsets=PreviewMode.entries.associateWith { state?.getInt("offset_$it") ?: 0 }.toMutableMap()
    private fun rememberPosition() {
        val previous=rendered?.third ?: return
        val child=preview.getChildAt(0) ?: return
        if(child.isLaidOut) offsets[previous]=if(previous==PreviewMode.LANDSCAPE) child.scrollX else child.scrollY
    }
    private var rendered:Triple<ThemePalette,Boolean,PreviewMode>?=null
    override val dirty get()=draft!=base || name.value.trim()!=base.label

    override fun snapshot(state:android.os.Bundle) {
        super.snapshot(state)
        state.putString("name",name.value)
        state.putBoolean("previewLight",light)
        rememberPosition()
        offsets.forEach { (key,value) -> state.putInt("offset_$key",value) }
        state.putString("previewMode",mode.name)
        state.putBoolean("fineTuneOpen",expanded)
        state.putString("draftId",draft.id)
        state.putString("draftPalette",ThemeCodec.encode(draft))
    }

    private fun button(title:String,height:Int=Ui.touch,primary:Boolean=false,rim:Int?=null,
                       run:()->Unit) = command(title,run).apply {
        val fill=if(primary) accent else palette.settingsControl()
        val inset=dp(if(primary) 18 else 16)
        minHeight=dp(height)
        setTextColor(if(primary) ThemeContrast.onColor(fill) else ink)
        setPaddingRelative(inset,0,inset,0)
        background=host.sheetShape(fill,height/2,rim)
        pressFeedback(height/2)
    }

    init {
        val save=button("Save",38,primary=true) {
            val activate=original==null || (original.id==palette.themePreset && original.accent!=draft.accent)
            store.save(draft.copy(label=name.value.trim()),activate)
            finishPage(true)
        }
        header.addView(host.iconButton(R.drawable.ic_material_round_screen_rotation,"Rotate preview",muted) {
            mode=if(mode==PreviewMode.PORTRAIT) PreviewMode.LANDSCAPE else PreviewMode.PORTRAIT
            renderPreview()
        },LayoutParams(dp(48),dp(48)))
        header.addView(save,LayoutParams(-2,dp(38)))
        val controlHeight=42
        val trial=button("Try in app",controlHeight,rim=blendColor(palette.settingsControl(),accent,.13f)) {
            val owner=host as? LaunchActivity ?: return@button
            owner.tryTheme(draft.copy(label=name.value.trim()),light,android.os.Bundle().also { snapshot(it) })
        }
        trial.textSize=SegmentedControl.segmentTextSize
        trial.includeFontPadding=false
        name.bind(null,save,trial) { palette.nameProblem(it,draft.id) }
        pinned.addView(preview,LayoutParams(-1,dp(240)))
        val options=LinearLayout(host).apply {
            gravity=Gravity.CENTER_VERTICAL
            addView(SegmentedControl(host,SheetColors(host),listOf(Segment("Dark"),Segment("Light")),
                if(light) 1 else 0,trackRadius=21,indicatorRadius=18,trackInsetDp=0) {
                light=it==1
                render()
            },LayoutParams(0,dp(controlHeight),1f))
            addView(trial,LayoutParams(-2,dp(controlHeight)).apply { marginStart=dp(10) })
        }
        pinned.addView(options,LayoutParams(-1,-2).apply { topMargin=dp(12); bottomMargin=dp(10) })
        body.addView(name.row)
        body.addView(fields)
        val actions=LinearLayout(host)
        actions.addView(button("Reset colours") { draft=base; render() },LayoutParams(0,-2,1f))
        if(original!=null) actions.addView(button("Delete theme") {
            confirmThemeDelete(host,original) { finishPage(true) }
        },LayoutParams(0,-2,1f).apply { marginStart=dp(8) })
        body.addView(actions,LayoutParams(-1,-2).apply { topMargin=dp(16) })
        render()
    }

    override fun beforeMeasure(height:Int) {
        val landscape=resources.configuration.orientation==Configuration.ORIENTATION_LANDSCAPE
        preview.layoutParams.height=(height / if(landscape) 4 else 3).coerceIn(dp(80),dp(if(landscape) 172 else 264))
        preview.visibility=if(height<dp(312)) View.GONE else View.VISIBLE
    }

    private fun SettingsGroup.colours(title:String,choices:Map<String,Int>,current:Int,allowReselect:Boolean=false,select:(Int)->Unit) {
        val selected=choices.entries.find { it.value==current }?.key ?: "Custom"
        addView(LinearLayout(host).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(dp(16),dp(14),dp(16),dp(12))
            addView(this@ThemeEditor.label(title,ink,14f).apply { useSettingsFont(500); setPadding(dp(2),0,dp(2),dp(8)) })
            addView(colourControls(host,palette,title,choices,selected,current,allowReselect=allowReselect) { _,color -> select(color) })
        })
    }

    private fun renderPreview() {
        val key=Triple(draft,light,mode)
        if(rendered != key) {
            rememberPosition()
            val offset=offsets.getValue(mode)
            preview.removeAllViews()
            preview.addView(homePreview(host,draft,light,mode,offset),FrameLayout.LayoutParams(-1,-1))
            rendered=key
        }
    }

    private fun render() {
        renderPreview()
        fields.removeAllViews()
        val style=draft.style(light)
        val seed=style.seed ?: draft.value(light,Role.BACKGROUND)
        val presets=if(light) lightBaseChoices else darkBaseChoices
        val group=SettingsGroup(fields,palette,"Colours")
        group.colours(if(draft.linked) "Base colour" else if(light) "Light base colour" else "Dark base colour",presets,seed,allowReselect=style.seed==null) {
            draft=ThemeGenerator.changeBase(draft,it,light)
            render()
        }
        group.colours("Accent · Both modes",palette.accents.mapValues { host.getColor(it.value) },draft.accent) {
            draft=draft.copy(accent=it)
            render()
        }
        val surfaces=SettingsGroup(fields,palette,if(light) "Light surfaces" else "Dark surfaces")
        val count=style.overrides.size
        val summary=when {
            !light && palette.amoled -> "AMOLED black overrides dark surfaces until you switch it off."
            count>0 -> if(count==1) "1 manual override" else "$count manual overrides"
            style.seed==null -> "Current palette"
            else -> "Generated from your base colour"
        }
        val summaryRow=surfaces.entry(if(expanded) "Hide fine-tuning" else "Fine-tune colours",detail=summary) {
            expanded=!expanded
            render()
        }
        if(!expanded) {
            val shades=themeSwatches(host,Role.surfaces.map { draft.value(light,it) },ink)
            summaryRow.addView(shades,summaryRow.childCount-1,LayoutParams(-2,-2).apply { marginStart=dp(8) })
        }
        surfaces.option("Link light and dark colours","Use the same base for both modes. Manual changes stay in place.",draft.linked) { linked ->
            draft=draft.copy(linked=linked)
            if(linked) draft=ThemeGenerator.changeBase(draft,seed,light)
            render()
        }
        if(!expanded) return
        for(role in Role.entries) {
            val color=draft.value(light,role)
            val locked=role in style.overrides
            val row=LinearLayout(host).apply {
                gravity=Gravity.CENTER_VERTICAL
                setPaddingRelative(dp(16),dp(4),dp(8),dp(4))
                minimumHeight=dp(60)
                addView(View(host).apply {
                    background=host.sheetShape(color,14,blendColor(color,ink,.32f))
                },LayoutParams(dp(28),dp(28)))
                addView(this@ThemeEditor.label(role.title).apply {
                    text=surfaces.label(role.title,ColorParser.format(color)+(if(locked) " · Custom" else ""))
                },LayoutParams(0,-2,1f).apply { marginStart=dp(Ui.gap) })
                if(locked) addView(host.iconButton(R.drawable.pref_reset,"Reset ${role.title}",muted) {
                    draft=ThemeGenerator.reset(draft,light,role)
                    render()
                }, LayoutParams(dp(Ui.touch),dp(Ui.touch)))
                pressFeedback(Ui.smallRadius)
                setOnClickListener {
                    fun candidate(c:Int)=ThemeGenerator.overrideColor(draft,light,role,c)
                    ColorPicker(host,palette,color,role.title,
                        if(role==Role.PRIMARY || role==Role.SECONDARY) emptyMap() else presets)
                        .show(validate={ c ->
                            val lum=Color.luminance(c)
                            when {
                                role.isSurface && light && lum<.56f -> "Choose a lighter surface"
                                role.isSurface && !light && lum>.085f -> "Choose a darker surface"
                                else -> ThemeGenerator.problem(candidate(c),light)
                            }
                        }) {
                            draft=candidate(it)
                            render()
                        }
                }
            }
            surfaces.addView(row)
        }
        if(count>0) surfaces.entry("Reset all overrides",detail="Regenerate this mode from the base colour",arrow=false) {
            draft=ThemeGenerator.reset(draft,light)
            render()
        }
    }
}
