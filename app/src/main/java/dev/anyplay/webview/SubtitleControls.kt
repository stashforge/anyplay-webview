package dev.anyplay.webview

import android.app.Activity
import android.content.Intent
import android.graphics.*
import android.view.Gravity
import android.view.View
import android.widget.*
import android.widget.LinearLayout.LayoutParams
import java.io.File
import dev.anyplay.webview.player.CaptionLayout

internal const val FONT_REQUEST = 84
internal const val SIDECAR_REQUEST = 85

/** The settings preview and live player panel use the same controls and values. */
internal class SubtitleControls(private val host: Activity, private val palette: Appearance,
                               private val rows: LinearLayout, private val settings: SubtitleSettings,
                               private val update: () -> Unit, private val rebuild: () -> Unit,
                               private val commit: () -> Unit = {}) {
    private fun changed() { update(); commit() }
    private val prefs = settings.prefs
    private val ink = palette.color(R.color.text_primary)
    private val accent = palette.color(R.color.accent)
    private fun dp(n: Int) = host.px(n)
    private fun group(name: String) = SettingsGroup(rows,palette,name)
    private fun SettingsGroup.toggle(key: String,title: String,summary: String,default: Boolean) {
        option(title,summary,prefs.getBoolean(key,default)) {
            prefs.edit().putBoolean(key,it).apply()
            changed()
        }
        getChildAt(childCount-1).tag=key
    }
    private fun SettingsGroup.slider(key: CaptionNumber) {
        val (name, icon) = when(key) {
            CaptionNumber.Size -> "Text size" to R.drawable.sub_size
            CaptionNumber.Position -> "Position" to R.drawable.sub_position
            CaptionNumber.Outline -> "Thickness" to R.drawable.sub_thickness
            CaptionNumber.Shadow -> "Strength" to R.drawable.sub_shadow
            CaptionNumber.Opacity -> "Opacity" to R.drawable.sub_box
        }
        addView(settingsSlider(host,palette,name,key.range,settings.number(key),key.unit,icon=icon,commit=commit) { n ->
            val edit = prefs.edit().putInt(key.name,n)
            // Keep the controls available while the user drags through zero.
            when (key) {
                CaptionNumber.Outline -> edit.putBoolean("outlineEnabled",true)
                CaptionNumber.Shadow -> edit.putBoolean("shadowEnabled",true)
                CaptionNumber.Opacity -> edit.putBoolean("boxEnabled",true)
                else -> Unit
            }
            edit.apply()
            update()
        }.apply { tag = key.name })
    }
    private fun SettingsGroup.color(key: CaptionColor) {
        val colors = linkedMapOf("White" to Color.WHITE,"Black" to Color.BLACK,"Yellow" to Color.YELLOW,
            "Cyan" to Color.CYAN,"Green" to 0xff87ef96.toInt())
        val current = settings.color(key)
        val matched = colors.entries.find { it.value == current }?.key
        val row = LinearLayout(host).apply {
            tag = key.name
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            addView(settingLabel(host, palette, key.label, R.drawable.sub_colour).apply {
                setPadding(0, 0, 0, dp(10))
            })
            addView(colourControls(host,palette,key.label,colors,matched ?: "Custom",current) { _, color ->
                prefs.edit().putInt(key.name, color).apply()
                changed()
                rebuild()
            })
        }
        addView(row)
    }
    private fun SettingsGroup.effect(key:String,title:String,active:Boolean,number:CaptionNumber,color:CaptionColor,
                                     onToggle: (Boolean) -> Unit = {}) {
        lateinit var controls: ExpandableSettings
        option(title,if(key=="boxEnabled") "Replaces the shadow when visible" else "",active,
            when(number) {
                CaptionNumber.Outline -> R.drawable.sub_outline
                CaptionNumber.Shadow -> R.drawable.sub_shadow
                else -> R.drawable.sub_box
            }) { enabled ->
            val edit=prefs.edit().putBoolean(key,enabled)
            if(enabled && settings.number(number)==0) edit.putInt(number.name,if(number==CaptionNumber.Opacity) 60 else number.default)
            edit.apply()
            changed()
            controls.show(enabled)
            onToggle(enabled)
        }
        getChildAt(childCount-1).tag=key
        controls = ExpandableSettings(this,active) {
            color(color)
            slider(number)
        }
    }
    private fun SettingsGroup.styleButtons() {
        val line = LinearLayout(host).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }
        listOf("bold","italic").forEachIndexed { idx, key ->
            val btn = TextView(host).apply {
                gravity=Gravity.CENTER
                contentDescription=key.replaceFirstChar { it.uppercase() }
                text=key.take(1).uppercase()
                typeface=if(key=="bold") Typeface.DEFAULT_BOLD else Typeface.create(Typeface.DEFAULT,Typeface.ITALIC)
                textSize=16f
                fun refresh() {
                    isSelected=prefs.getBoolean(key,false)
                    val fill = if (isSelected) palette.color(R.color.option_selected) else palette.settingsControl()
                    background = android.graphics.drawable.InsetDrawable(host.sheetShape(fill,12),dp(4))
                    setTextColor(if(isSelected) accent else ink)
                }
                refresh()
                pressFeedback(12,showPress=false)
                setOnClickListener {
                    selectionPulse()
                    prefs.edit().putBoolean(key,!isSelected).apply()
                    refresh()
                    if (host.motionStyle() != "Off") {
                        animate().cancel()
                        scaleX = 0.92f
                        scaleY = 0.92f
                        animate().scaleX(1f).scaleY(1f).setDuration(Ui.quick).setInterpolator(Ui.ease).start()
                    }
                    changed()
                }
            }
            line.addView(btn, LayoutParams(dp(44), dp(44)).apply {
                if (idx > 0) marginStart = dp(4)
            })
        }
        addView(adaptiveRow(host,settingLabel(host,palette,"Text style",R.drawable.sub_style),line).apply { tag="style" })
    }

    fun appearance(inPlayer: Boolean) {
        if (settings.overrides.isNotEmpty()) rows.addView(TextView(host).apply {
            text = host.getString(R.string.subtitle_overrides,settings.overrides.sorted().joinToString())
            setTextColor(palette.color(R.color.text_secondary))
            setPadding(dp(12),dp(8),dp(12),dp(4))
        })
        with(group("")) {
            entry("Presets",icon=R.drawable.sub_presets,detail=if (inPlayer) "" else "Apply a style or save your own") {
                libraryDialog(host,"Apply preset","Replaces your current appearance settings").apply {
                    val active = settings.activePreset()
                    val names = mutableListOf("Default","Cinema","High contrast")
                    if (settings.hasCustom) names.add("Custom")
                    for (name in names) choiceRow(name, selected = active == name) {
                        settings.preset(name)
                        changed()
                        rebuild()
                    }
                    divider()
                    row("Save current as Custom",R.drawable.lib_edit) {
                        settings.saveCustom()
                        Toast.makeText(host,"Custom preset saved",Toast.LENGTH_SHORT).show()
                    }
                    cancelAction()
                }.show()
            }.tag="presets"
            entry("Font",settings.family.ifBlank { "Built-in" },R.drawable.sub_font) {
                libraryDialog(host,"Subtitle font").apply {
                    fun use(custom: Boolean) {
                        prefs.edit().putBoolean("customFont",custom).apply()
                        changed()
                        rebuild()
                    }
                    choiceRow("Built-in", selected = settings.family.isEmpty()) { use(false) }
                    if (settings.imported.isNotBlank()) choiceRow(settings.imported, selected = settings.family.isNotEmpty()) { use(true) }
                    if (!inPlayer) {
                        divider()
                        row("Import TTF or OTF",R.drawable.ic_material_folder_open) {
                            pick(Intent.ACTION_OPEN_DOCUMENT,FONT_REQUEST)
                        }
                    }
                    cancelAction()
                }.show()
            }.tag="font"
            slider(CaptionNumber.Size)
            color(CaptionColor.Text)
            styleButtons()
        }
        with(group("")) {
            effect("outlineEnabled","Outline",settings.outlineEnabled,CaptionNumber.Outline,CaptionColor.Edge)
            lateinit var shadow: ExpandableSettings
            effect("boxEnabled","Subtitle background",settings.boxEnabled,CaptionNumber.Opacity,CaptionColor.Box) {
                shadow.show(!it,reveal=false)
            }
            shadow = ExpandableSettings(this,!settings.boxEnabled) {
                effect("shadowEnabled","Shadow",settings.shadowEnabled,CaptionNumber.Shadow,CaptionColor.Shade)
            }
        }
        with(group("")) {
            slider(CaptionNumber.Position)
            toggle("lift","Move subtitles above controls","Keep dialogue visible when controls open",true)
            toggle("respect","Respect ASS/SSA styling","Keep the track’s own fonts and positioning",true)
            entry("Reset appearance",icon=R.drawable.pref_reset,arrow=false) {
                libraryDialog(host,"Reset subtitle appearance?").apply {
                    confirm("Reset") { settings.resetStyle(); changed(); rebuild(); true }
                }.show()
            }.tag="resetStyle"
        }
    }
    private fun pick(action: String, request: Int) {
        val intent = Intent(action)
        if (request == FONT_REQUEST) intent.addCategory(Intent.CATEGORY_OPENABLE).type = "*/*"
        try { host.startActivityForResult(intent,request) }
        catch (_: android.content.ActivityNotFoundException) { Toast.makeText(host,"Files unavailable",Toast.LENGTH_SHORT).show() }
    }
    fun behavior(specs:List<SettingSpec>) {
        specs.filter { it.page=="Subtitles" && it.section in listOf("Playback","Remember per video") }
            .groupBy { it.section }.forEach { (section,entries) ->
                with(group(section)) {
                    for(s in entries) when(s.key) {
                        "access" -> entry(s.title,detail="Choose a folder if Android hides matching files") {
                            pick(Intent.ACTION_OPEN_DOCUMENT_TREE,SIDECAR_REQUEST)
                        }.tag=s.key
                        "language" -> entry(s.title,languageName(settings.language),detail="Preferred languages in order") {
                            languagePicker(host,s.title,settings.language) {
                                prefs.edit().putString(s.key,it).apply()
                                rebuild()
                            }
                        }.tag=s.key
                        else -> toggle(s.key,s.title,s.hint,if(s.key=="embedded") settings.embedded else s.toggle==true)
                    }
                }
            }
    }
}

internal fun subtitlePreview(host: Activity, settings: SubtitleSettings): View = object : View(host) {
    private val brush = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val custom = if (settings.imported.isNotBlank())
        runCatching { Typeface.createFromFile(File(settings.fonts,"custom.ttf")) }.getOrNull() else null
    private val builtIn = runCatching { Typeface.createFromAsset(host.assets,"subfont.ttf") }.getOrNull()
    private val builtInRatio = captionEmRatio { host.assets.open("subfont.ttf") }
    private val customRatio = if (custom == null) builtInRatio else
        captionEmRatio { File(settings.fonts, "custom.ttf").inputStream() }
    private var mode = settings.prefs.getInt("previewMode",0)
    private val scenes = intArrayOf(R.drawable.scene_1470071459604,R.drawable.scene_1464822759023,R.drawable.scene_1419242902214)
    private val images = scenes.map { id -> lazy { BitmapFactory.decodeResource(resources,id) } }
    private val photo = Paint(Paint.FILTER_BITMAP_FLAG)
    private var previous = mode
    private var fade = 1f
    private var animation: android.animation.ValueAnimator? = null
    private fun image(canvas: Canvas, index: Int, opacity: Float) {
        val bitmap = images[index].value
        val scale = maxOf(width.toFloat()/bitmap.width,height.toFloat()/bitmap.height)
        val left = (width-bitmap.width*scale)/2
        val top = (height-bitmap.height*scale)/2
        photo.alpha = (opacity*255).toInt()
        canvas.drawBitmap(bitmap,null,RectF(left,top,width-left,height-top),photo)
    }
    init {
        background = host.sheetShape(Color.BLACK,18)
        clipToOutline = true
        contentDescription = "Subtitle preview. Tap to change scene or hold to edit text"
        setOnLongClickListener {
            libraryDialog(host,"Preview text").prompt(settings.prefs.getString("sample","").orEmpty(),"Apply",
                helper="Leave empty to restore the sample",label="Caption text",
                validate = { if (it.length>180) "Maximum 180 characters" else null }) {
                settings.prefs.edit().putString("sample",it.trim().take(180)).apply()
                invalidate()
            }
            true
        }
        setOnClickListener {
            previous = mode
            mode = (mode+1)%scenes.size
            settings.prefs.edit().putInt("previewMode",mode).apply()
            animation?.cancel()
            animation = android.animation.ValueAnimator.ofFloat(0f,1f).apply {
                duration = if (host.motionStyle()=="Off") 0 else Ui.change
                addUpdateListener { fade = it.animatedValue as Float; invalidate() }
                start()
            }
        }
    }
    override fun onDetachedFromWindow() { animation?.cancel(); super.onDetachedFromWindow() }
    override fun onDraw(canvas: Canvas) {
        val clipPath = Path().apply {
            val rad = host.px(18).toFloat()
            addRoundRect(0f, 0f, width.toFloat(), height.toFloat(), rad, rad, Path.Direction.CW)
        }
        val savedClip = canvas.save()
        canvas.clipPath(clipPath)
        if (fade<1f) image(canvas,previous,1f)
        image(canvas,mode,fade)
        for (i in scenes.indices) {
            photo.color = if (i==mode) Color.WHITE else 0x88000000.toInt()
            canvas.drawCircle(width-host.px(16+10*(2-i)).toFloat(),host.px(14).toFloat(),host.px(3).toFloat(),photo)
        }
        val style = settings.style()
        val useCustom = style.font.isNotEmpty() && custom != null
        brush.typeface = Typeface.create(if (useCustom) custom else builtIn,
            when { style.bold && style.italic -> Typeface.BOLD_ITALIC; style.bold -> Typeface.BOLD; style.italic -> Typeface.ITALIC; else -> Typeface.NORMAL })
        // The card crops the scene. Use the full playback window for caption sizing.
        val window = host.window.decorView
        val w = window.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val h = window.height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
        val scale = style.size / 100.0
        val pixels = CaptionLayout.pixels(CaptionLayout.font(w, h), h, scale)
        brush.textSize = pixels * if (useCustom) customRatio else builtInRatio
        val sample = settings.prefs.getString("sample","").orEmpty().ifBlank { "The last light fades across the valley." }
        val available = (width-host.px(24)).coerceAtLeast(1)
        val layout = android.text.StaticLayout.Builder.obtain(sample,0,sample.length,brush,available)
            .setAlignment(android.text.Layout.Alignment.ALIGN_CENTER).setIncludePad(false)
            .setMaxLines(if (style.size>160) 1 else 2).setEllipsize(android.text.TextUtils.TruncateAt.END).build()
        // Model a landscape player on the same screen for outline, shadow and box padding.
        val offset = pixels / CaptionLayout.base.toFloat()
        val y = host.px(10)+(height-host.px(20)-layout.height)*style.position/100f
        canvas.save()
        canvas.translate(host.px(12).toFloat(),y)
        brush.style = Paint.Style.FILL
        if (style.opacity>0) {
            brush.color = style.background
            val pad = offset*4
            canvas.drawRect((0 until layout.lineCount).minOf { layout.getLineLeft(it) }-pad,-pad,
                (0 until layout.lineCount).maxOf { layout.getLineRight(it) }+pad,layout.height+pad,brush)
        } else if (style.shadow>0) {
            brush.color = style.shade
            canvas.save()
            canvas.translate(offset*style.shadow,offset*style.shadow)
            layout.draw(canvas)
            canvas.restore()
        }
        if (style.outline>0) {
            brush.style = Paint.Style.STROKE
            brush.strokeJoin = Paint.Join.ROUND
            brush.strokeWidth = 2*offset*style.outline
            brush.color = style.edge
            layout.draw(canvas)
        }
        brush.style = Paint.Style.FILL
        brush.color = style.text
        layout.draw(canvas)
        canvas.restore()
        canvas.restoreToCount(savedClip)
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = host.px(1).toFloat()
            color = 0x1AFFFFFF
        }
        val rad = host.px(18).toFloat()
        canvas.drawRoundRect(0.5f, 0.5f, width - 0.5f, height - 0.5f, rad, rad, stroke)
    }
}
