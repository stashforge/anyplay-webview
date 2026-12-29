package dev.anyplay.webview

import android.view.View
import android.view.ViewGroup
import android.app.Activity
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.*

internal class PreferencesPage(private val host: Activity, private val palette: Appearance,
                              initial: String?, private val changeAppearance: (Boolean) -> Unit,
                              private val home: () -> Unit) : LinearLayout(host) {
    private val prefs = host.getSharedPreferences("library",0)
    private val accent = palette.color(R.color.accent)
    private val ink = palette.color(R.color.text_primary)
    private val muted = palette.color(R.color.text_secondary)
    private fun dp(n: Int) = (n*resources.displayMetrics.density).toInt()
    private fun box(color: Int, r: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(r).toFloat()
    }
    private fun text(value: String, size: Float, color: Int) = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(color)
    }
    var refreshSources: () -> Unit = {}
    private var editor:SettingsEditor?=null
    private var pendingScroll: Int? = null
    private var pendingIndex: Int? = null
    private var scrollPost: Runnable? = null
    private var indexPost: Runnable? = null
    fun sourceAdded(uri: android.net.Uri) {
        editor?.picked(uri)
        refreshSources()
    }
    fun indexed() { editor?.refresh() }
    internal fun openEditor(route:String,state:android.os.Bundle?=null) {
        if (editor!=null) return
        val child = when(route) {
            "sources" -> SourceEditor(host,state,{ refreshSources() },::closeEditor)
            "included","excluded","shortIncluded","shortExcluded" ->
                FolderEditor(host,route,{ folderChoices() },state,::closeEditor)
            else -> ThemeEditor(host,palette.themePresets.find { it.id==route },state,::closeEditor)
        }
        val outgoing=if(isLaidOut) outgoingPage() else null
        master.visibility=GONE
        detail.visibility=GONE
        editor=child
        addView(child.view,LayoutParams(-1,-1))
        child.view.requestFocus()
        if (state!=null) child.view.post { child.restoreScroll(state.getInt("editorScroll")) }
        else if (isLaidOut) child.view.enterPage(true,outgoing)
    }
    private fun closeEditor(theme:Boolean) {
        val child=editor ?: return
        val outgoing=child.view.outgoingPage()
        hideKeyboard()
        removeView(child.view)
        editor=null
        if (theme) { changeAppearance(true); return }
        render(page)
        if(child is FolderEditor) refreshSources()
        (if(page==null) master else detail).enterPage(false,outgoing)
    }
    var folderChoices: () -> List<String> = { emptyList() }
    var onLibraryChange: () -> Unit = {}
    private lateinit var mainHeader: SettingsScaffold
    private val pageHeader: SettingsScaffold
    private val rows = LinearLayout(context).apply { orientation = VERTICAL }
    private val content = LinearLayout(context).apply { orientation = VERTICAL }
    private val scroll = SettingsScroll(context).apply { isVerticalScrollBarEnabled = false; addView(content) }
    private val search = LibrarySearch(host,palette,null,"Search settings…") {
        if (searching) {
            mainHeader.resetScroll()
            renderIndex()
        }
    }
    var page: String? = initial
        private set
    private val mpvSettings = MpvSettings(host,palette)
    private val captions by lazy { SubtitleSettings(host) }
    private val previewSlot = FrameLayout(host)
    fun subtitleFile(request: Int, uri: android.net.Uri) {
        Thread {
            val result = runCatching {
                if (request == FONT_REQUEST) captions.importFont(uri)
                else {
                    host.contentResolver.takePersistableUriPermission(uri,android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    LibrarySources(host).shareGrant(uri)
                }
            }
            host.runOnUiThread {
                if (!host.isDestroyed && !host.isFinishing) {
                    val msg = if (request == FONT_REQUEST) {
                        if (result.isSuccess) "Font imported" else "Choose a valid TTF or OTF up to 32 MB"
                    } else if (result.isSuccess) "Folder access saved" else "Could not keep folder access"
                    Toast.makeText(host,msg,Toast.LENGTH_SHORT).show()
                    if (page == "Subtitles") {
                        if (request==FONT_REQUEST && result.isSuccess) previewSlot.removeAllViews()
                        render(page)
                    }
                }
            }
        }.start()
    }
    fun editorClosed() { if (page == "Advanced") render(page) }
    fun linkFolder(folder: dev.anyplay.webview.player.MpvFolder, uri: android.net.Uri) =
        mpvSettings.sync(folder,uri,::editorClosed)
    fun importMpvFile(uri: android.net.Uri) = mpvSettings.importFile(uri)
    private val entries = settingsCategories
    private val catalog = settingsIndex()
    private val wide = resources.configuration.screenWidthDp>=720 && resources.configuration.orientation==2 && host !is ShortsDestination
    private val index = LinearLayout(host).apply { orientation=VERTICAL; setPadding(0,0,0,dp(20)) }
    private val overview = LinearLayout(host).apply { orientation=VERTICAL }
    private val list = ScrollView(host).apply { isFillViewport=true; isVerticalScrollBarEnabled=false; addView(overview) }
    private val searchPrompt = text("Search settings…",SettingsUi.body,palette.settingsMuted()).apply {
        useSettingsFont(400)
        gravity = Gravity.CENTER_VERTICAL
        minHeight = dp(SettingsUi.searchHeight)
        background = box(palette.settingsSearch(),SettingsUi.searchRadius)
        leading(R.drawable.pref_search,accent)
        setPaddingRelative(dp(20),dp(8),dp(16),dp(8))
        pressFeedback(SettingsUi.searchRadius)
        setOnClickListener { startSearch() }
    }
    private val searchSlot = FrameLayout(host).apply {
        setPadding(0,0,0,dp(8))
        addView(search,FrameLayout.LayoutParams(-1,-2))
        visibility = GONE
    }
    private val empty = EmptyState(host,palette,R.drawable.ic_tab_settings)
    private val master = LinearLayout(host).apply { orientation=VERTICAL }
    private val detail = LinearLayout(host).apply { orientation=VERTICAL }
    private var searching = false
    private val reset = button(R.drawable.pref_reset,"Reset page") { resetPage() }
    private val back = button(R.drawable.pref_back,"Back") { up() }

    val hideDock get() = editor!=null || !wide && (page!=null || searching)
    private fun button(icon:Int,label:String,click:()->Unit) = ImageButton(host).apply {
        setImageResource(icon); contentDescription=label; setColorFilter(ink)
        background = android.graphics.drawable.InsetDrawable(box(palette.settingsControl(),24),dp(5))
        pressFeedback(24, inset = dp(5))
        setOnClickListener { click() }
        layoutParams=LayoutParams(dp(48),dp(48))
    }
    init {
        orientation=HORIZONTAL
        setBackgroundColor(palette.settingsBackground())
        isFocusableInTouchMode=true
        setPadding(dp(16),0,dp(16),0)
        addView(master,if (wide) LayoutParams(dp(272),-1).apply { marginEnd=dp(16) } else LayoutParams(-1,-1))
        addView(detail,LayoutParams(0,-1,1f))
        overview.addView(searchPrompt,LayoutParams(-1,-2))
        overview.addView(searchSlot,LayoutParams(-1,-2))
        overview.addView(FrameLayout(host).apply {
            addView(index,FrameLayout.LayoutParams(-1,-2))
            addView(empty,FrameLayout.LayoutParams(-1,-2,Gravity.CENTER))
        },LayoutParams(-1,-2,1f))
        mainHeader = SettingsScaffold(master,palette,back,View(host).apply { visibility=GONE },list,overview,searchSlot)
        mainHeader.title("Settings")
        val innerBack = button(R.drawable.pref_back,"Back") { up() }
        if (wide) innerBack.visibility = GONE
        content.addView(previewSlot,LayoutParams(-1,-2))
        content.addView(rows)
        pageHeader = SettingsScaffold(detail,palette,innerBack,reset,scroll,content,previewSlot)
        render(initial ?: if (wide) "Appearance" else null)
    }
    private fun hideKeyboard() {
        requestFocus()
        host.getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(windowToken,0)
    }
    private fun startSearch() {
        mainHeader.resetScroll()
        searching=true
        renderIndex()
        if (host.motionStyle() != "Off") {
            search.alpha = .65f
            search.animate().alpha(1f).setDuration(Ui.change).setInterpolator(Ui.ease).start()
        }
        search.focusInput()
    }
    fun up():Boolean {
        editor?.let { it.back(); return true }
        if(page=="Shorts" && host is ShortsDestination) { host.finish(); return true }
        if(page!=null && !wide) render(null)
        else if(searching) {
            mainHeader.resetScroll()
            searching=false
            search.restore("")
            hideKeyboard()
            renderIndex()
        } else home()
        return true
    }
    fun savePosition(state:android.os.Bundle) {
        editor?.snapshot(state)
        state.putInt("settingsScroll",scroll.scrollY)
        state.putInt("settingsIndex",list.scrollY)
        state.putInt("themeCarouselScroll",AppearanceOptions.carouselScrollX)
        state.putString("settingsSearch",search.query)
        state.putBoolean("settingsSearching",searching)
    }
    private fun cancelScrollPost() {
        scrollPost?.let { scroll.removeCallbacks(it) }
        scrollPost = null
    }
    private fun cancelIndexPost() {
        indexPost?.let { list.removeCallbacks(it) }
        indexPost = null
    }
    fun applyPendingScroll() {
        cancelScrollPost()
        cancelIndexPost()
        val indexTarget = pendingIndex
        if (indexTarget != null && master.visibility == VISIBLE && list.isLaidOut && list.height > 0 && overview.height > 0) {
            list.scrollTo(0, indexTarget)
            pendingIndex = null
            mainHeader.sync()
        }
        val scrollTarget = pendingScroll
        if (scrollTarget != null && detail.visibility == VISIBLE && scroll.isLaidOut && scroll.height > 0 && content.height > 0) {
            scroll.scrollTo(0, scrollTarget)
            pendingScroll = null
            pageHeader.sync()
        }
    }
    fun restorePosition(state:android.os.Bundle) {
        cancelScrollPost()
        cancelIndexPost()
        searching=state.getBoolean("settingsSearching")
        search.restore(state.getString("settingsSearch").orEmpty())
        pendingScroll = state.getInt("settingsScroll")
        pendingIndex = state.getInt("settingsIndex")
        AppearanceOptions.carouselScrollX = state.getInt("themeCarouselScroll", AppearanceOptions.carouselScrollX)
        renderIndex()
        state.getString("editor")?.let { openEditor(it,state) }
        scrollPost = Runnable { applyPendingScroll() }.also { scroll.post(it) }
    }
    private fun render(name:String?) {
        val navigating = name!=page
        val outgoing = if (navigating && isLaidOut) (if (page == null) master else detail).outgoingPage() else null
        if (navigating) pendingScroll = null
        val y = if (navigating) 0 else scroll.scrollY
        page=name
        detail.visibility=if(name==null) GONE else VISIBLE
        master.visibility=if(wide || name==null) VISIBLE else GONE
        rows.removeAllViews()
        if (name!="Subtitles") previewSlot.removeAllViews()
        previewSlot.visibility=if(name=="Subtitles") VISIBLE else GONE
        if (name!=null) {
            if (search.hasFocus()) hideKeyboard()
            pageHeader.title(name)
            reset.visibility=if (name in listOf("About","Advanced","Appearance")) INVISIBLE else VISIBLE
            rows.setPadding(0,if (name=="Subtitles") 0 else dp(12),0,dp(24))
            details(name)
            cancelScrollPost()
            scrollPost = Runnable {
                scrollPost = null
                if (page == name) {
                    val target = pendingScroll ?: y
                    scroll.scrollTo(0,target)
                    pendingScroll = null
                    pageHeader.sync()
                }
            }.also { scroll.post(it) }
        }
        if(master.visibility==VISIBLE) {
            renderIndex()
            if (pendingIndex != null) {
                cancelIndexPost()
                indexPost = Runnable {
                    indexPost = null
                    val target = pendingIndex ?: return@Runnable
                    if (master.visibility == VISIBLE) {
                        list.scrollTo(0, target)
                        pendingIndex = null
                        mainHeader.sync()
                    }
                }.also { list.post(it) }
            }
        }
        if(navigating && isLaidOut) (if(name==null) master else detail).enterPage(name!=null,outgoing)
    }
    private fun current(s:SettingSpec):String = when(s.key) {
        "theme" -> palette.mode.orEmpty()
        "appTheme" -> palette.activeTheme.label
        "badgeShape" -> palette.badgeShape
        "amoled" -> if (palette.amoled) "On" else "Off"
        "accent" -> palette.choice
        "motion" -> host.preferredMotionStyle()
        "version" -> BuildConfig.VERSION_NAME
        "language" -> languageName(captions.language)
        "alang" -> languageName(prefs.getString("alang","").orEmpty())
        "font" -> captions.family.ifEmpty { "Built-in" }
        "hwdec" -> decoder()
        else -> when {
            s.choices.isNotEmpty() -> prefs.getString(s.key,s.choices.first()).orEmpty()
            s.range!=null -> prefs.getInt(s.key,s.initial).let { if(it==0) "No minimum" else "$it ${s.unit}" }
            else -> CaptionNumber.values().find { it.name==s.key }?.let { "${captions.number(it)}${it.unit}" }.orEmpty()
        }
    }
    private fun decoder()=listOf("HW+","HW","Auto","SW").getOrNull(dev.anyplay.webview.player.decoderModes.indexOf(
        prefs.getString("hwdec",dev.anyplay.webview.player.DIRECT_DECODER))).orEmpty()
    private fun enabled(s:SettingSpec) = when(s.dependency) {
        "Volume boost" -> prefs.getBoolean("boost",false)
        "Outline" -> captions.outlineEnabled
        "Shadow" -> captions.shadowEnabled && !captions.boxEnabled
        "Subtitle background" -> captions.boxEnabled
        else -> true
    }
    private fun showSearchState(noMatch: Boolean) {
        empty.show(
            if (noMatch) R.drawable.ms_close else R.drawable.pref_search,
            if (noMatch) "No settings found" else "Find a setting",
            if (noMatch) "Try another name or keyword" else "Search by name or keyword"
        )
    }
    private fun renderIndex() {
        if (searching != (searchSlot.visibility == VISIBLE)) {
            mainHeader.title(if (searching) "Search settings" else "Settings")
            searchSlot.visibility = if (searching) VISIBLE else GONE
        }
        searchPrompt.visibility = if (searching) GONE else VISIBLE
        search.visibility = if (searching) VISIBLE else GONE
        index.removeAllViews()
        val query=search.query
        if (searching && query.isBlank()) {
            showSearchState(false)
            return
        }
        if (!searching) {
            empty.hide(false)
            entries.groupBy { it.group }.values.forEach { group ->
                val card=SettingsGroup(index,palette,group.first().group)
                group.forEach { e ->
                    card.entry(e.title,icon=e.icon,detail=e.detail,badge=e.badge) { render(e.title) }.apply {
                        isSelected = wide && e.title==page
                    }
                }
            }
            return
        }
        val mpv=dev.anyplay.webview.player.MpvFiles(host)
        val files = mpv.scripts.map { SettingSpec("Advanced","Lua scripts",it,it) } +
            mpv.scriptOptions.map { SettingSpec("Advanced","Script options",it,it) }
        val hits=(catalog+files).map { it to it.score(query,current(it)) }.filter { it.second>=0 }.sortedBy { it.second }
        val categories=entries.filter { it.title.contains(query,true) || it.detail.contains(query,true) }
        if (hits.isEmpty() && categories.isEmpty()) {
            showSearchState(true)
            return
        }
        empty.hide(true)
        if(categories.isNotEmpty()) {
            val g=SettingsGroup(index,palette,"Pages")
            categories.forEach { e -> g.entry(e.title,icon=e.icon,detail=e.detail,badge=e.badge) { render(e.title) } }
        }
        if(hits.isEmpty()) return
        val group=SettingsGroup(index,palette,"Settings")
        for ((s,_) in hits) {
            val active=enabled(s)
            val hint="${s.page} › ${s.section}" + when {
                captions.boxEnabled && (s.key=="shadowEnabled" || s.dependency=="Shadow") -> "\nTurn off subtitle background first"
                !active -> "\nRequires ${s.dependency}"
                else -> ""
            }
            val go={ render(s.page); highlight(s) }
            val row=group.entry(s.title,if(active) current(s) else "",detail=hint,click=go)
            if (s.toggle!=null && active) {
                row.removeViewAt(row.childCount-1)
                row.addView(AnyplaySwitch(host,palette,rowFeedback=false).apply {
                    contentDescription=s.title
                    isChecked=checked(s)
                    setOnCheckedChangeListener { _,on ->
                        toggle(s,on)
                        post { if (wide && page==s.page) render(page) else renderIndex() }
                    }
                },LayoutParams(dp(52),dp(48)))
            } else if(active && (s.range!=null || s.key in listOf("language","alang") || s.choices.isNotEmpty() && s.key!="boostLimit")) {
                (row.getChildAt(row.childCount-1) as ImageView).apply {
                    layoutParams = LayoutParams(dp(Ui.touch),dp(Ui.touch)).apply { marginEnd = -dp(16) }
                    scaleType = ImageView.ScaleType.CENTER
                    contentDescription="Change ${s.title}"
                    setOnClickListener { editValue(s) { if(wide && page==s.page) render(page) else renderIndex() } }
                }
            }
        }
    }
    private fun highlight(s:SettingSpec) {
        val target=when {
            s.key=="sample" -> previewSlot
            s.key=="shadowEnabled" && captions.boxEnabled -> rows.findViewWithTag<View>("boxEnabled")
            !enabled(s) -> rows.findViewWithTag<View>(when(s.dependency) {
                "Volume boost" -> "boost"
                "Outline" -> "outlineEnabled"
                "Shadow" -> if(captions.boxEnabled) "boxEnabled" else "shadowEnabled"
                else -> "boxEnabled"
            })
            else -> rows.findViewWithTag<View>(s.key)
        } ?: return
        scroll.post {
            if(!target.isAttachedToWindow) return@post
            if(target!==previewSlot) {
                val rect=android.graphics.Rect()
                target.getDrawingRect(rect)
                scroll.offsetDescendantRectToMyCoords(target,rect)
                val pinned = if (previewSlot.isShown) previewSlot.height else 0
                val y=(rect.top-pinned-(scroll.height-pinned-rect.height()).coerceAtLeast(0)/2).coerceAtLeast(0)
                if(host.motionStyle()=="Off") scroll.scrollTo(0,y) else scroll.smoothScrollTo(0,y)
            }
            val mark=box(palette.color(R.color.option_selected),12)
            mark.setBounds(0,0,target.width,target.height)
            target.overlay.add(mark)
            target.postDelayed({
                if(host.motionStyle()=="Off") target.overlay.remove(mark)
                else android.animation.ValueAnimator.ofInt(mark.alpha,0).apply {
                    duration=Ui.page
                    addUpdateListener { mark.alpha=it.animatedValue as Int; if(mark.alpha==0) target.overlay.remove(mark) }
                    start()
                }
            },1300L)
        }
    }
    private fun checked(s:SettingSpec) = if(s.page=="Subtitles") {
        if(s.key=="embedded") captions.embedded else captions.flag(s.key)
    } else prefs.getBoolean(s.key,s.toggle==true)
    private fun toggle(s:SettingSpec,on:Boolean) {
        val store=if (s.page=="Subtitles") captions.prefs else prefs
        store.edit().putBoolean(s.key,on).apply()
        if(!on && s.key in listOf("boost","rememberBoost")) prefs.edit().remove("boostPercent").apply()
        if(s.key=="shorts") onLibraryChange()
        if (s.key in listOf("automatic","nomedia","hidden","autoRefresh")) refreshSources()
    }
    private fun editValue(s:SettingSpec,refresh:()->Unit) {
        when {
            s.key=="toolOrder" -> editToolOrder(host,refresh)
            s.key in listOf("language","alang") -> {
                val store=if(s.key=="alang") prefs else captions.prefs
                languagePicker(host,s.title,store.getString(s.key,"").orEmpty()) {
                    store.edit().putString(s.key,it).apply()
                    refresh()
                }
            }
            s.range!=null -> {
                val range=s.range
                val bounds="%,d–%,d".format(range.first,range.last)
                libraryDialog(host,s.title).prompt(prefs.getInt(s.key,s.initial).toString(),"Save",true,s.unit,
                    if(range.first==0) "$bounds ${s.unit} · 0 disables the minimum" else "$bounds ${s.unit}",
                    label = if (s.unit.isNotEmpty()) "Value (${s.unit})" else "Value",
                    validate = { if(it.toIntOrNull() in range) null else "Enter $bounds" }) {
                    prefs.edit().putInt(s.key,it.toInt()).apply()
                    refresh()
                }
            }
            else -> radioChoices(host,s.title,s.choices.associateWith { it },current(s)) {
                prefs.edit().putString(s.key,it).apply()
                refresh()
            }
        }
    }
    private fun resetPage() {
        val name=page ?: return
        libraryDialog(host,"Reset $name?","Restore this page’s defaults. Files, folder choices and playback history are kept.").apply {
            confirm("Reset") {
                val store=when(name) {
                    "Subtitles" -> captions.prefs
                    "Appearance" -> host.getSharedPreferences("appearance",0)
                    else -> prefs
                }
                val edit=store.edit()
                catalog.filter { it.page==name && it.section!="Folders" }.forEach { edit.remove(it.key) }
                if (name=="Audio") edit.remove("boostPercent")
                if (name=="Subtitles") { previewSlot.removeAllViews(); captions.resetStyle(); edit.putBoolean("embedded",true).putInt("Size",100).remove("previewMode") }
                if (name=="Appearance") { edit.remove("mode").remove("theme").remove("badgeShape").remove("accent").remove("custom").remove("amoled"); prefs.edit().remove("motion").apply() }
                edit.apply()
                onLibraryChange()
                if(name=="Appearance") changeAppearance(true) else render(name)
                true
            }
        }.show()
    }
    private fun details(name:String) {
        fun group(heading:String)=SettingsGroup(rows,palette,heading)
        when(name) {
            "Appearance" -> if(ThemeTrial.current!=null) {
                group("Theme preview").entry("Edit trial theme",detail="Save or discard the trial to change other appearance settings.") {
                    ThemeTrial.respond(host,ThemeTrial.Action.EDIT)
                }
            } else AppearanceOptions(rows,palette,changeAppearance) { openEditor(it?.id ?: "create") }
            "Decoder" -> {
                val modes = dev.anyplay.webview.player.decoderModes
                val section = group("Video decoding")
                val buttons = RadioGroup(context)
                buttons.tag="hwdec"
                section.addView(buttons)
                val selected = prefs.getString("hwdec",modes.first())
                listOf(
                    "Hardware" to "Send MediaCodec frames directly to the display",
                    "Hardware copy" to "Copy decoded frames back to memory",
                    "Automatic" to "Let mpv choose a compatible decoder",
                    "Software" to "Decode with FFmpeg on the CPU"
                ).forEachIndexed { i,(label,detail) ->
                    val button = RadioButton(context).apply {
                        id = generateViewId()
                        text = section.label(label,detail)
                        textSize = SettingsUi.body
                        setTextColor(ink)
                        setLineSpacing(dp(2).toFloat(),1f)
                        setPadding(dp(12),dp(12),dp(16),dp(12))
                        buttonTintList = android.content.res.ColorStateList(
                            arrayOf(intArrayOf(android.R.attr.state_checked),intArrayOf()),intArrayOf(accent,muted))
                        background = null
                        pressFeedback(12,showPress=false)
                        minHeight = dp(SettingsUi.rowMinHeight)
                        setOnClickListener { prefs.edit().putString("hwdec",modes[i]).apply() }
                    }
                    buttons.addView(button, RadioGroup.LayoutParams(-1,-2).apply { marginStart = dp(12) })
                    if (selected == modes[i]) buttons.check(button.id)
                }
            }
            "Subtitles" -> {
                val preview = previewSlot.getChildAt(0) ?: subtitlePreview(host,captions)
                preview.invalidate()
                previewSlot.setPadding(0,dp(6),0,dp(14))
                if (preview.parent==null) previewSlot.addView(preview,FrameLayout.LayoutParams(-1,dp((resources.configuration.screenHeightDp/5).coerceIn(64,152))))
                val controls = SubtitleControls(host,palette,rows,captions,{ preview.invalidate() },{ render(page) })
                controls.appearance(false)
                controls.behavior(catalog)
            }
            "Advanced" -> mpvSettings.populate(rows,::editorClosed)
            "About" -> {
                val app = group("Application")
                app.addView(text("Anyplay",SettingsUi.body,ink).apply {
                    tag="version"
                    text = app.label("Anyplay",BuildConfig.VERSION_NAME)
                    setPadding(dp(16),dp(16),dp(16),dp(16))
                })
                group("Open source licenses").addView(text(context.assets.open("THIRD_PARTY_NOTICES.md").bufferedReader().use { it.readText() },13f,muted).apply {
                    tag="licenses"
                    setPadding(dp(16),dp(16),dp(16),dp(16))
                })
            }
            else -> catalog.filter { it.page==name }.groupBy { it.section }.forEach { (heading,specs) ->
                if (heading=="Folders") {
                    val card = group(heading)
                    specs.forEach { spec ->
                        val rules = FolderPicker(host,spec.key) { openEditor(it) }
                        card.entry(spec.title,detail=rules.summary(),icon=R.drawable.pref_folder) {
                            rules.show()
                        }.tag=spec.key
                    }
                }
                else with(group(heading)) {
                    fun SettingsGroup.addSetting(s: SettingSpec) {
                        var dependent: ExpandableSettings? = null
                        if(s.key=="videoSources") {
                            val count = LibrarySources(host).roots.size
                            entry(s.title,detail=if (count==0) "Add a folder from Termux or another provider" else "$count added · Manage and refresh",icon=R.drawable.pref_folder) {
                                openEditor("sources")
                            }
                        } else if(s.toggle!=null) {
                            val hint=s.hint
                            option(s.title,hint,checked(s),s.icon) {
                                toggle(s,it)
                                dependent?.show(it)
                            }
                        } else if (s.key=="boostLimit") {
                            addView(settingsSlider(host,palette,s.title,125..200,current(s).removeSuffix("%").toIntOrNull() ?: 150,"%",25) {
                                prefs.edit().putString(s.key,"$it%").apply()
                            })
                        } else {
                            entry(s.title,current(s),s.icon,detail=s.description) { editValue(s) { render(name) } }
                        }
                        getChildAt(childCount-1).tag=s.key
                        if (s.key=="boost") {
                            dependent = ExpandableSettings(this,checked(s)) {
                                specs.filter { it.dependency=="Volume boost" }.forEach { addSetting(it) }
                            }
                        }
                    }
                    specs.filter { it.dependency==null }.forEach { addSetting(it) }
                }
            }
        }
    }
}
