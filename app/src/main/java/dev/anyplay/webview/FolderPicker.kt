package dev.anyplay.webview

import android.app.Activity
import android.net.Uri
import android.os.Bundle
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.View
import android.widget.*
import android.widget.LinearLayout.LayoutParams

internal class FolderTree(paths: Collection<String>, selected: Collection<String>) {
    val chosen = rootsOnly(selected).toMutableSet()
    val expanded = mutableSetOf<String>()
    private val children = mutableMapOf<String,MutableSet<String>>()
    init {
        for (path in (paths + selected).distinct().sortedWith(String.CASE_INSENSITIVE_ORDER)) {
            var parent = ""
            for (part in path.split('/')) {
                val next = if (parent.isEmpty()) part else "$parent/$part"
                children.getOrPut(parent) { linkedSetOf() }.add(next)
                parent = next
            }
        }
        expanded.add("Internal storage")
    }
    fun partial(path: String) = path !in chosen && chosen.any { it.inside(path) }
    fun branches(path:String) = children[path].orEmpty()
    fun toggle(path:String) {
        if (chosen.remove(path)) expanded.add(path)
        else {
            chosen.removeAll { it.inside(path) }
            chosen.add(path)
            expanded.remove(path)
        }
    }
}

internal class FolderPicker(private val host:Activity, private val key:String,private val open:(String)->Unit) {
    private val prefs = host.getSharedPreferences("library",0)
    private val include = key.endsWith("included",true)
    private val chosen = rootsOnly(prefs.getStringSet(key,null).orEmpty())
    fun summary() = when {
        chosen.isEmpty() && include -> "All available folders"
        chosen.isEmpty() -> "None"
        else -> chosen.size.toString() + (if (include) " selected" else " excluded") + " · Includes subfolders"
    }
    fun show() = open(key)
}

internal class FolderEditor(host:Activity,key:String,private val paths:()->List<String>,
                           state:Bundle?,finish:(Boolean)->Unit):FolderManagement(host,key,
    if(key.endsWith("included",true)) "Included folders" else "Excluded folders",
    if(key.endsWith("included",true)) "Only show videos from these folders and their subfolders. Exclusions still apply."
    else "Hide videos in these folders and all their subfolders from the library.",finish) {
    private val prefs=host.getSharedPreferences("library",0)
    private val manager=LibrarySources(host)
    private val include=key.endsWith("included",true)
    private val saved get()=rootsOnly(prefs.getStringSet(route,null).orEmpty()).toSet()
    private val denied get()=if(!include) emptySet() else prefs.getStringSet(
        if(route=="shortIncluded") "shortExcluded" else "excluded",null).orEmpty()
    private var picker:FolderSelection?=null
    private var listScroll=state?.getInt("editorScroll") ?: 0
    override val dirty get()=picker?.dirty==true

    init {
        action("Choose folders",R.drawable.lib_folder) { choose() }
        action("Browse for folder…",R.drawable.action_open_in_new,outline=true) { manager.pick(host) }
        refresh()
        if(state?.getBoolean("selecting")==true) choose(state)
    }

    private fun choose(state:Bundle?=null,path:String?=null) {
        if(state==null) listScroll=scroll.scrollY
        val selection=FolderSelection(host,route,paths,saved,denied,state,path) { additions ->
            if(additions!=null) persist(saved+additions)
            picker=null
            switchPicker(null)
            view.post { restoreScroll(listScroll) }
        }
        picker=selection
        switchPicker(selection.view,state==null)
    }

    private fun persist(paths:Set<String>) {
        prefs.edit().putStringSet(route,rootsOnly(paths).toSet()).apply()
        refreshList()
    }
    private fun refreshList() {
        val current=saved
        if(include) resetList(current.isEmpty(),R.drawable.ic_material_folder_open,"All folders included",
            "Choose folders to limit which videos appear here.")
        else resetList(current.isEmpty(),R.drawable.folder_hide,"No folders excluded",
            "Choose a folder to hide it and its subfolders.")
        for(path in current.sortedWith(String.CASE_INSENSITIVE_ORDER)) card(path,{
            val hint=if(include && current.size==1) "All available folders will be included again." else "Your files will stay on your device."
            libraryDialog(host,"Remove folder?","$path\n\n$hint").apply {
                confirm("Remove",true) { persist(saved-path); true }
            }.show()
        })
    }
    override fun refresh() { refreshList(); picker?.refresh() }
    override fun back() { picker?.back() ?: super.back() }
    override fun snapshot(state:Bundle) {
        super.snapshot(state)
        picker?.let {
            state.putInt("editorScroll",listScroll)
            val child=Bundle()
            it.snapshot(child)
            state.putBundle("selection",child)
            state.putBoolean("selecting",true)
        }
    }
    override fun picked(uri:Uri) {
        val path=manager.path(uri)
        fun select()=choose(path=path)
        if(saved.any { path.inside(it) }) {
            Toast.makeText(host,"Already covered by a saved folder",Toast.LENGTH_SHORT).show()
        } else if(denied.any { path.inside(it) }) {
            Toast.makeText(host,"Remove this exclusion first",Toast.LENGTH_SHORT).show()
        } else if(!include || paths().any { it.inside(path) } || manager.roots.any { path.inside(manager.label(it)) }) select()
        else libraryDialog(host,"Add folder?","$path will be added to your video sources, even if you discard the selection.").apply {
            confirm("Add folder") {
                runCatching { manager.add(uri) }.onSuccess { select() }.onFailure {
                    Toast.makeText(host,"Could not keep folder access",Toast.LENGTH_LONG).show()
                }.isSuccess
            }
        }.show()
    }
}

private class FolderSelection(host:Activity,key:String,private val paths:()->List<String>,
    private val saved:Set<String>,private val denied:Set<String>,parent:Bundle?,path:String?,
    done:(Set<String>?)->Unit):SettingsEditor(host,key,
    if(key.endsWith("included",true)) "Include folders" else "Exclude folders",{ done(null) }) {
    private val include=key.endsWith("included",true)
    private val state=parent?.getBundle("selection")
    private val extra=state?.getString("extra") ?: path
    private fun choices()=paths()+listOfNotNull(extra)+saved
    private var model=FolderTree(choices(),state?.getStringArrayList("chosen") ?: listOfNotNull(path))
    private val count=label("",muted,Ui.secondary)
    private val clear=command("Clear") { model.chosen.clear(); drawTree() }
    private val applyButton=actionButton("",if(include) R.drawable.folder_add else R.drawable.folder_hide,
        palette.color(R.color.on_accent)) { done(model.chosen) }
    override val dirty get()=model.chosen.isNotEmpty()
    init {
        header.removeViewAt(0)
        header.addView(host.iconButton(R.drawable.ms_close,"Close",ink) { back() },0,LayoutParams(dp(48),dp(48)))
        (header.getChildAt(1) as TextView).apply { setTextColor(ink); useSettingsFont(); setPaddingRelative(dp(4),0,0,0) }
        footer.orientation=LinearLayout.VERTICAL
        footer.setPadding(dp(8),0,dp(8),dp(16))
        footer.addView(View(host).apply { setBackgroundColor(palette.settingsControl()) },LayoutParams(-1,dp(1)))
        footer.addView(LinearLayout(host).apply {
            gravity=Gravity.CENTER_VERTICAL
            addView(count,LayoutParams(0,-2,1f))
            addView(clear)
        },LayoutParams(-1,-2))
        footer.addView(applyButton.apply {
            background=host.sheetShape(accent,36)
            pressFeedback(36)
        },LayoutParams(-1,-2))
        state?.getStringArrayList("expanded")?.let { model.expanded.addAll(it) }
        if(path!=null) {
            var parentPath=path.substringBeforeLast('/',"")
            while(parentPath.isNotBlank()) {
                model.expanded.add(parentPath)
                parentPath=parentPath.substringBeforeLast('/',"")
            }
        }
        drawTree()
        if(state!=null) view.post { restoreScroll(state.getInt("editorScroll")) }
        else if(path!=null) view.post { body.findViewWithTag<View>(path)?.let { v ->
            val r=android.graphics.Rect()
            v.getDrawingRect(r)
            v.requestRectangleOnScreen(r)
        } }
    }
    override fun snapshot(state:Bundle) {
        super.snapshot(state)
        state.putStringArrayList("chosen",ArrayList(model.chosen))
        state.putStringArrayList("expanded",ArrayList(model.expanded))
        state.putString("extra",extra)
    }
    override fun refresh() {
        val previous=model
        model=FolderTree(choices(),previous.chosen)
        model.expanded.addAll(previous.expanded)
        drawTree()
    }
    private fun drawTree() {
        body.removeAllViews()
        val total=model.chosen.size
        count.text=if(dirty) resources.getQuantityString(R.plurals.selected_folders,total,total) else "Select folders to continue"
        clear.visibility=if(dirty) View.VISIBLE else View.INVISIBLE
        val action=if(include) R.plurals.include_folders else R.plurals.exclude_folders
        (applyButton.getChildAt(0) as TextView).text=when {
            dirty -> resources.getQuantityString(action,total,total)
            include -> host.getString(R.string.include_folders)
            else -> host.getString(R.string.exclude_folders)
        }
        applyButton.isEnabled=dirty
        applyButton.alpha=if(dirty) 1f else .35f
        body.addView(label(if(include) "Selecting a folder includes its subfolders." else "Excluding a folder also hides its subfolders.",muted,Ui.secondary).apply {
            setPadding(dp(8),dp(12),dp(8),dp(12))
        })
        if(model.branches("").isEmpty()) body.addView(label(host.getString(R.string.no_video_folders),muted))
        for(root in model.branches("")) {
            if(model.branches(root).isEmpty() || root==extra || root in saved) {
                branch(body,root,0)
                continue
            }
            body.addView(label(root,accent,Ui.secondary).apply {
                leading(R.drawable.folder_storage,accent)
                isAccessibilityHeading=true
                setPaddingRelative(dp(12),dp(16),0,dp(8))
            })
            for(child in model.branches(root)) branch(body,child,0)
        }
    }
    private fun branch(card:LinearLayout,path:String,depth:Int) {
        val chosen=path in model.chosen
        val partial=model.partial(path) || (!chosen && path !in saved && saved.any { it.inside(path) })
        val covered=saved.any { path.inside(it) }
        val blocked=covered || denied.any { path.inside(it) }
        val children=model.branches(path)
        val expand=children.isNotEmpty() && !chosen && !blocked
        val open=expand && path in model.expanded
        val name=path.substringAfterLast('/')
        val row=LinearLayout(host).apply {
            tag=path
            gravity=Gravity.CENTER_VERTICAL
            clipChildren=false
            minimumHeight=dp(if(depth==0) 54 else Ui.touch)
            setPaddingRelative(dp(6+depth.coerceAtMost(9)*8),0,0,0)
        }
        fun expandBranch() {
            if(open) model.expanded.remove(path) else model.expanded.add(path)
            drawTree()
        }
        val arrow=ImageView(host).apply {
            setImageResource(if(children.isEmpty()) R.drawable.pref_folder else R.drawable.ms_chevron_right)
            setColorFilter(muted)
            importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
            setPadding(dp(2),0,dp(2),0)
            scaleType=ImageView.ScaleType.FIT_CENTER
            rotation=if(open) 90f else 0f
        }
        row.addView(arrow,LayoutParams(dp(24),dp(48)))
        val caption=label(if(blocked && !covered) host.getString(R.string.folder_excluded,name) else name,
            palette.color(R.color.text_secondary))
        caption.setPaddingRelative(dp(8),dp(10),dp(8),dp(10))
        row.addView(caption,LayoutParams(0,-2,1f))
        val box=CheckBox(host).apply {
            contentDescription=if(partial) host.getString(R.string.folder_partial,name) else path
            isChecked=chosen || covered
            isEnabled=!blocked || chosen
            buttonDrawable?.let { glyph ->
                val inset=((dp(Ui.touch)-glyph.intrinsicWidth)/2).coerceAtLeast(0)
                buttonDrawable=android.graphics.drawable.InsetDrawable(glyph,inset,0,inset,0)
            }
            buttonTintList=ColorStateList.valueOf(if (chosen || partial) accent else muted)
            gravity=Gravity.CENTER_VERTICAL
            background=null
            if (partial) {
                buttonDrawable=null
                background=android.graphics.drawable.InsetDrawable(host.sheetShape(accent,3),dp(15))
                setText(R.string.folder_partial_mark)
                gravity=Gravity.CENTER
                setPadding(0,0,0,0)
                setTextColor(palette.color(R.color.on_accent))
            }
            setOnClickListener { model.toggle(path); drawTree() }
        }
        row.addView(box,LayoutParams(dp(48),dp(48)))
        if (expand) {
            row.contentDescription=(if(open) "Collapse " else "Expand ")+name
            row.setOnClickListener { expandBranch() }
        }
        else if (box.isEnabled) row.setOnClickListener { box.performClick() }
        else row.alpha=.65f
        card.addView(row)
        if(open) {
            val group=object:LinearLayout(host) {
                val line=android.graphics.Paint().apply { color=blendColor(palette.settingsBackground(),palette.color(R.color.text_secondary),.16f); strokeWidth=resources.displayMetrics.density*.75f }
                override fun dispatchDraw(canvas:android.graphics.Canvas) {
                    val left=dp(4+depth.coerceAtMost(9)*8).toFloat()
                    val x=if(layoutDirection==LAYOUT_DIRECTION_RTL) width-left else left
                    canvas.drawLine(x,0f,x,height.toFloat(),line)
                    super.dispatchDraw(canvas)
                }
            }.apply { orientation=LinearLayout.VERTICAL }
            card.addView(group)
            for (child in children) branch(group,child,depth+1)
        }
    }
}

internal class SourceEditor(host:Activity,state:Bundle?,private val rescan:()->Unit,finish:(Boolean)->Unit):
    FolderManagement(host,"sources","Additional folders","Add folders outside the automatic scan, including folders shared by Termux.",finish) {
    private val manager=LibrarySources(host)
    private var regrant=state?.getString("regrant")
    init {
        actions.addView(host.iconButton(R.drawable.ic_refresh,"Refresh folders",ink) { scan() },LayoutParams(dp(48),dp(48)))
        action("Add library folder",R.drawable.folder_add,tonal=true) { regrant=null; manager.pick(host) }
        refresh()
    }
    override fun snapshot(state:Bundle) {
        super.snapshot(state)
        state.putString("regrant",regrant)
    }
    override fun picked(uri: Uri) {
        if (regrant!=null && uri.toString()!=regrant) {
            Toast.makeText(host,"Choose the same folder to restore access",Toast.LENGTH_LONG).show()
            return
        }
        runCatching { manager.add(uri) }.onSuccess { regrant=null; scan() }.onFailure {
            Toast.makeText(host,"Could not keep folder access",Toast.LENGTH_LONG).show()
        }
    }
    private fun scan() {
        rescan()
        refresh()
        Toast.makeText(host,"Refreshing folders",Toast.LENGTH_SHORT).show()
    }
    override fun refresh() {
        val roots=manager.roots
        resetList(roots.isEmpty(),R.drawable.folder_add,"No additional folders","Choose a folder in Android Files to scan it for videos.")
        for(root in roots) {
            val path=manager.label(root)
            val status=manager.status(root)
            card(path,{
                libraryDialog(host,"Remove folder?","$path will leave your additional folders. Files stay on your device.").apply {
                    confirm("Remove",true) { manager.remove(root); rescan(); refresh(); true }
                }.show()
            }) {
                libraryDialog(host,path.substringAfterLast('/'),"$path\n$status").apply {
                    row("Refresh",R.drawable.ic_refresh) { scan() }
                    if(status.contains("unavailable") || host.contentResolver.persistedUriPermissions.none { it.uri.toString()==root && it.isReadPermission })
                        row("Restore access",R.drawable.pref_folder) { regrant=root; manager.pick(host) }
                }.show()
            }
        }
    }
}
