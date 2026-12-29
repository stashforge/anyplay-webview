package dev.anyplay.webview

import android.app.Activity
import android.content.ContentUris
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.text.TextUtils
import android.util.LruCache
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import dev.anyplay.webview.player.PlayerLaunch
import dev.anyplay.webview.player.VideoOrientation
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/** Device video metadata and thumbnails stay in the UI process. */
internal class VideoLibrary(private val host: Activity, private val palette:Appearance=Appearance(host),
                            private val sample:List<LibraryEntry>?=null, private val temporary: Uri? = null, private val browse: () -> Unit) : LinearLayout(host) {
    private val prefs = host.getSharedPreferences("library", 0)
    private val defaults = LibraryView()
    private var mode = if (temporary != null) "Tree" else prefs.getString("mode", defaults.mode) ?: defaults.mode
    private var sort = prefs.getString("sort", defaults.sort) ?: defaults.sort
    private var descending = prefs.getBoolean("descending", defaults.descending)
    private var grid = prefs.getBoolean("grid", defaults.grid)
    private val temporaryRoot = temporary?.let { LibrarySources(host).path(it) }
    private var path: String? = temporaryRoot
    private val back = ImageButton(host)
    private val parentPositions = mutableMapOf<String?,Int>()
    private val parentStates = mutableMapOf<String?, android.os.Parcelable>()
    var searching = false
        private set
    private lateinit var searchBar: LibrarySearch
    private val sections = LinearLayout(host)
    private var collection: String? = null
    private val tiles get() = grid && !searching
    private data class Row(val item: LibraryEntry? = null, val heading: String = "")
    private var rows = emptyList<Row>()
    val selecting get() = selected.isNotEmpty()
    private val list = GridView(host)
    private val play = ImageButton(host)
    private var menu: QuickPlayMenu? = null
    fun dismissPlayMenu() = menu?.close() == true
    fun keyboardVisible(visible: Boolean) {
        keyboard = visible
        play.visibility = if (temporary != null || visible || selected.isNotEmpty() || searching) GONE else VISIBLE
    }
    private lateinit var modeButton: TextView
    private val worker = Executors.newFixedThreadPool(2)
    private val thumbs = object : LruCache<Uri, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: Uri, value: Bitmap) = value.byteCount
    }
    private val permission = if (Build.VERSION.SDK_INT >= 33) android.Manifest.permission.READ_MEDIA_VIDEO
        else android.Manifest.permission.READ_EXTERNAL_STORAGE
    private val sources = LibrarySources(host)
    private var all = emptyList<LibraryEntry>()
    private var visible = emptyList<LibraryEntry>()
    private var loading = sample == null && temporary == null
    private var hasShownContent = false
    @Volatile private var generation = 0
    private var query = ""
    private val accent = palette.color(R.color.accent)
    private val libraryText = LibraryText(palette)
    private val muted = palette.color(R.color.text_secondary)
    private val progress = host.getSharedPreferences("resume", 0)
    private val pullRefresh = PullRefresh(host,list,palette,::rescan)
    private val skeleton = LibrarySkeleton(host, palette)
    private val indexer = Executors.newSingleThreadExecutor()
    private val updates = android.os.Handler(android.os.Looper.getMainLooper())
    private val reload = Runnable { refresh() }
    private var observing = false
    private val changes = object : android.database.ContentObserver(updates) {
        override fun onChange(selfChange: Boolean) {
            if (!observing || !prefs.getBoolean("autoRefresh",true)) return
            updates.removeCallbacks(reload)
            updates.postDelayed(reload,250)
        }
    }
    private val videos = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
    private fun pill(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }
    private fun text(label: String, size: Float, color: Int) = TextView(host).apply {
        text = label
        textSize = size
        setTextColor(color)
    }
    private val summary = text("", 14f, muted)
    private val empty = LinearLayout(host).apply {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        setPadding(dp(28), dp(12), dp(28), dp(12))
    }
    private val searchIcon = ImageView(host).apply {
        setImageResource(R.drawable.lib_search)
        setColorFilter(muted)
        background = pill(palette.color(R.color.option_selected),44)
        setPadding(dp(22),dp(22),dp(22),dp(22))
        visibility = GONE
    }
    private val searchTitle = text("Search",Ui.compact,palette.color(R.color.text_primary)).apply {
        gravity = Gravity.CENTER
        visibility = GONE
    }
    private val message = text("", 16f, muted).apply {
        gravity = Gravity.CENTER
        setPadding(0, dp(8), 0, dp(20))
    }
    private val manageVideos = text("",Ui.secondary,accent).apply {
        setText(R.string.manage_access)
        gravity = Gravity.CENTER
        visibility = GONE
        pressFeedback(16)
        setOnClickListener { requestVideos() }
    }
    private val grant = Button(host).apply {
        setText(R.string.video_access)
        isAllCaps = false
        setTextColor(palette.color(R.color.on_accent))
        setPadding(dp(22), 0, dp(22), 0)
        background = pill(accent, 30)
        visibility = GONE
        setOnClickListener { requestVideos() }
    }

    private var animateCheck: String? = null
    private fun checkMark() = ImageView(host).apply {
        setImageResource(R.drawable.ic_check)
        background = pill(accent,18)
        setColorFilter(palette.color(R.color.on_accent))
        setPadding(dp(8),dp(8),dp(8),dp(8))
    }
    private fun folderCount() = text("",11f,palette.color(R.color.on_accent)).apply {
        gravity = Gravity.CENTER
        setPadding(dp(4),dp(2),dp(4),dp(2))
        background = pill(accent,12)
        minimumWidth = dp(20)
        minHeight = dp(20)
        typeface = compactTitleFace
        fontFeatureSettings = "tnum"
        includeFontPadding = false
    }

    private inner class FolderItem(val tiles: Boolean) : LinearLayout(host) {
        val check = checkMark()
        private val unseen = folderCount()
        private val length = text("",11f,libraryText.duration).apply {
            typeface = compactTitleFace
            fontFeatureSettings = "tnum"
            includeFontPadding = false
            isSingleLine = true
            gravity = Gravity.CENTER
            setAutoSizeTextTypeUniformWithConfiguration(9,11,1,android.util.TypedValue.COMPLEX_UNIT_SP)
            background = pill(palette.color(R.color.duration_surface),5)
            setPadding(dp(4),dp(2),dp(4),dp(2))
        }
        val title = text("",Ui.body,libraryText.title)
        private val location = text("",12f,libraryText.path)
        private val count = text("",10f,libraryText.metadata).apply { typeface = compactTitleFace }
        private val size = text("",11f,libraryText.metadata)

        init {
            pressFeedback(16, R.color.press_item)
            orientation = if (tiles) VERTICAL else HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(8),dp(12),dp(8),dp(12))
            val art = FrameLayout(host)
            art.addView(ImageView(host).apply {
                setImageResource(R.drawable.lib_folder)
                setColorFilter(palette.color(R.color.folder_icon))
                scaleType = ImageView.ScaleType.FIT_CENTER
            },FrameLayout.LayoutParams(-1,-1))
            art.addView(unseen,FrameLayout.LayoutParams(-2,-2,Gravity.TOP or Gravity.END).apply { marginEnd = dp(4); topMargin = dp(2) })
            art.addView(length,FrameLayout.LayoutParams(-2,dp(20),Gravity.BOTTOM or Gravity.END).apply { bottomMargin=dp(4); marginEnd=dp(4) })
            check.setPadding(dp(5),dp(5),dp(5),dp(5))
            art.addView(check,FrameLayout.LayoutParams(dp(24),dp(24),Gravity.TOP or Gravity.START).apply {
                topMargin = dp(4); marginStart = dp(4)
            })
            addView(art, LayoutParams(dp(80),dp(64)))
            val labels = LinearLayout(host).apply {
                orientation = VERTICAL
                gravity = if (tiles) Gravity.CENTER_HORIZONTAL else Gravity.START
            }
            title.useSettingsFont()
            for (line in listOf(title,location)) {
                line.isSingleLine = line !== location
                line.includeFontPadding = false
                line.ellipsize = if (line === location) TextUtils.TruncateAt.END else TextUtils.TruncateAt.MIDDLE
                line.gravity = if (tiles) Gravity.CENTER else Gravity.START
                labels.addView(line,LayoutParams(-1,-2).apply {
                    if (line === location) topMargin = dp(4)
                })
            }
            val badges = LinearLayout(host).apply { gravity = Gravity.CENTER_VERTICAL }
            for (badge in listOf(count,size)) {
                badge.setPadding(dp(8),dp(2),dp(8),dp(2))
                badge.background = pill(palette.settingsSearch(),6)
                badges.addView(badge, LayoutParams(-2,-2).apply {
                    if (badge === size) marginStart = dp(8)
                })
            }
            labels.addView(badges,LayoutParams(-2,-2).apply { topMargin = dp(8) })
            addView(labels,if (tiles) LayoutParams(-1,-2).apply { topMargin = dp(8) }
                else LayoutParams(0,-2,1f).apply { marginStart = dp(Ui.gutter) })
        }

        fun bind(entry: LibraryEntry) {
            unseen.text = host.getString(R.string.number,entry.unwatched)
            unseen.visibility = if (entry.unwatched > 0 && prefs.getBoolean("badges",true)) VISIBLE else GONE
            length.text = android.text.format.DateUtils.formatElapsedTime(entry.duration/1000)
            length.visibility = if (entry.duration > 0 && prefs.getBoolean("folderDuration",prefs.getBoolean("duration",true))) VISIBLE else GONE
            title.text = entry.name
            location.maxLines = if (searching) 2 else 1
            location.text = entry.path.substringBeforeLast('/',"")
            location.visibility = if (!tiles && (mode == "Folders" || searching) && location.text.isNotEmpty()
                && prefs.getBoolean("location",true)) VISIBLE else GONE
            count.text = if (entry.count == 1) "1 video" else "${entry.count} videos"
            size.text = android.text.format.Formatter.formatShortFileSize(host,entry.bytes)
            size.visibility = if (entry.bytes > 0 && prefs.getBoolean("size",true)) VISIBLE else GONE
        }
    }

    private inner class Item(val tiles: Boolean) : LinearLayout(host) {
        val check = checkMark()
        val unseen = text("NEW",10f,palette.color(R.color.on_accent)).apply {
            typeface = Typeface.create("sans-serif-medium",Typeface.NORMAL)
            includeFontPadding = false
            letterSpacing = .035f
            gravity = Gravity.CENTER
            setPadding(dp(4),dp(2),dp(4),dp(2))
            background = pill(accent,4)
        }
        val image = ImageView(host)
        val duration = text("", 11f, libraryText.duration)
        val name = text("", Ui.body, libraryText.title)
        val folder = text("", 12f, libraryText.path)
        val sizeLabel = text("", 11f, libraryText.metadata).apply {
            setPadding(dp(8),dp(2),dp(8),dp(2))
            background = pill(palette.settingsSearch(),6)
        }
        val played = ProgressBar(host, null, android.R.attr.progressBarStyleHorizontal)
        init {
            gravity = Gravity.CENTER_VERTICAL
            pressFeedback(16, R.color.press_item)
            orientation = if (tiles) VERTICAL else HORIZONTAL
            setPadding(dp(8),dp(12),dp(8),dp(12))
            val frame = FrameLayout(host)
            frame.background = pill(palette.color(R.color.card_surface), Ui.smallRadius)
            frame.clipToOutline = true
            image.scaleType = ImageView.ScaleType.CENTER_CROP
            frame.addView(image, FrameLayout.LayoutParams(-1,-1))
            frame.addView(unseen,FrameLayout.LayoutParams(-2,-2,Gravity.TOP or Gravity.START).apply {
                marginStart = dp(8)
                topMargin = dp(8)
            })
            duration.background = pill(palette.color(R.color.duration_surface),9)
            duration.setPadding(dp(8),dp(2),dp(8),dp(2))
            frame.addView(duration,FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM or Gravity.END).apply {
                bottomMargin = dp(8)
                marginEnd = dp(8)
            })
            played.progressTintList = android.content.res.ColorStateList.valueOf(accent)
            frame.addView(played,FrameLayout.LayoutParams(-1,dp(4),Gravity.BOTTOM))
            frame.addView(check,FrameLayout.LayoutParams(dp(32),dp(32),Gravity.CENTER))
            addView(frame, if (tiles) LayoutParams(-1,dp(100)) else LayoutParams(dp(128),dp(72)))
            val labels = LinearLayout(host).apply { orientation = VERTICAL }
            name.useSettingsFont()
            name.maxLines = if (tiles) 1 else 2
            name.ellipsize = TextUtils.TruncateAt.END
            folder.maxLines = 2
            folder.ellipsize = TextUtils.TruncateAt.END
            labels.addView(name)
            labels.addView(LinearLayout(host).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(sizeLabel,LayoutParams(-2,-2).apply { marginEnd = dp(8) })
                addView(folder,LayoutParams(0,-2,1f))
            },LayoutParams(-1,-2).apply { topMargin = dp(if (tiles) 4 else 8) })
            addView(labels,if (tiles) LayoutParams(-1,-2).apply { topMargin = dp(8) } else LayoutParams(0,-2,1f).apply { marginStart=dp(Ui.gutter) })
        }
        fun bind(video: LibraryEntry) {
            unseen.visibility = if (video.unwatched > 0 && prefs.getBoolean("badges",true)) VISIBLE else GONE
            name.text = if (prefs.getBoolean("extensions",false)) video.name else video.name.substringBeforeLast('.')
            sizeLabel.visibility = if (!searching && !tiles && video.bytes > 0 && prefs.getBoolean("size",true)) VISIBLE else GONE
            sizeLabel.text = android.text.format.Formatter.formatShortFileSize(host,video.bytes)
            image.clearColorFilter()
            folder.visibility = if (prefs.getBoolean("location",true)) VISIBLE else GONE
            image.scaleType = ImageView.ScaleType.CENTER_CROP
            val uri = video.mediaUri()
            val seconds = video.duration / 1000
            duration.text = if (seconds >= 3600) "%d:%02d:%02d".format(seconds/3600,seconds/60%60,seconds%60)
                else "%d:%02d".format(seconds/60,seconds%60)
            duration.visibility = if (seconds > 0 && prefs.getBoolean("duration",true)) View.VISIBLE else View.GONE
            val point = progress.getFloat(uri.toString(),0f)
            played.visibility = if (point > 0 && seconds > 0 && prefs.getBoolean("progress",true)) View.VISIBLE else View.GONE
            if (seconds > 0) played.progress = (100 * point / seconds).toInt()
            folder.text = if (query.isBlank()) video.path.substringAfterLast('/') else video.path
            bindThumbnail(image,uri)
        }
    }

    private fun bindThumbnail(image: ImageView, uri: Uri, fallback: (() -> Unit)? = null) {
        image.tag = uri
        val cached = thumbs.get(uri)
        image.setImageBitmap(cached)
        if (cached != null) return
        if (worker.isShutdown) { fallback?.invoke(); return }
        worker.execute {
            if (image.tag != uri) return@execute
            val bitmap = runCatching {
                if (Build.VERSION.SDK_INT >= 29) host.contentResolver.loadThumbnail(uri,Size(360,210),null)
                else if (uri.authority!=MediaStore.AUTHORITY) null else MediaStore.Video.Thumbnails.getThumbnail(host.contentResolver,
                    ContentUris.parseId(uri), MediaStore.Video.Thumbnails.MINI_KIND, null)
            }.getOrNull() ?: if (uri.authority==MediaStore.AUTHORITY) null else runCatching {
                val reader = android.media.MediaMetadataRetriever()
                try {
                    reader.setDataSource(host,uri)
                    reader.getScaledFrameAtTime(-1,android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC,360,210)
                } finally { reader.release() }
            }.getOrNull()
            if (bitmap == null) {
                if (fallback != null) post { if (image.tag == uri) fallback() }
                return@execute
            }
            thumbs.put(uri,bitmap)
            post { if (image.tag == uri) image.setImageBitmap(bitmap) }
        }
    }

    private fun isWatched(key: String) = progress.getBoolean("seen:$key",progress.contains(key))

    var onIndexed: () -> Unit = {}
    fun folderChoices() = all.map { it.path }.distinct().sorted()
    fun openShorts() {
        if (!allowed()) { grant.performClick(); return }
        val clips = all.filter { prefs.accepts(it,true) }
        if (clips.isEmpty()) {
            libraryDialog(host,"No matching Shorts","Adjust duration, orientation or folders in Settings → Shorts.").apply {
                row("Refresh videos",R.drawable.ic_refresh) { rescan() }
            }.show()
            return
        }
        val ordered = if (prefs.getString("feedOrder",null) == "Shuffle") clips.shuffled() else clips.sortedByDescending { it.added }
        ShortsActivity.feed = ordered
        host.startActivity(android.content.Intent(host,ShortsActivity::class.java))
    }

    private val selected = linkedSetOf<String>()
    private val selectionBar = LinearLayout(host)
    private val actions = LinearLayout(host)
    private val total = text("",Ui.compact,accent).apply { typeface = compactTitleFace; isSingleLine = true; ellipsize = TextUtils.TruncateAt.END }
    private var keyboard = false
    val files = FileActions(host) { clearSelection(); refresh() }
    private val planned get() = LibraryQueue.ids
    private fun selection() = visible.filter { it.documentId in selected }
    private fun toggle(entry: LibraryEntry) {
        selectionPulse()
        animateCheck = entry.documentId
        if (!selected.add(entry.documentId)) selected.remove(entry.documentId)
        syncSelection()
    }
    fun clearSelection() {
        selected.clear()
        syncSelection()
    }
    private fun syncSelection() {
        val active = selected.isNotEmpty()
        val changed = (selectionBar.visibility == VISIBLE) != active
        total.text = resources.getQuantityString(R.plurals.selection_count,selected.size,selected.size,visible.size)
        if (active) {
            val canEdit = selection().all { it.documentId.isNotEmpty() && !it.documentId.endsWith(':') }
            for (i in listOf(0,1,3)) actions.getChildAt(i).apply {
                isEnabled = canEdit
                alpha = if (canEdit) 1f else .38f
            }
        }
        getChildAt(0).visibility = if (active || searching) GONE else VISIBLE
        searchBar.visibility = if (!active && searching) VISIBLE else GONE
        selectionBar.visibility = if (active) VISIBLE else GONE
        actions.visibility = selectionBar.visibility
        if (changed) {
            if (active && searching) searchBar.hideKeyboard()
            onSelecting(active)
            (if (active) selectionBar else if (searching) searchBar else getChildAt(0)).revealControls()
            if (active) {
                actions.revealControls(fromBottom = true)
            }
        }
        sections.alpha = if (active) .5f else 1f
        for (i in 0 until sections.childCount) sections.getChildAt(i).isEnabled = !active
        sections.visibility = if (searching || path != null || sections.childCount == 0) GONE else VISIBLE
        play.visibility = if (temporary != null || active || keyboard || searching) GONE else VISIBLE
        adapter.notifyDataSetChanged()
    }
    var onSelecting: (Boolean) -> Unit = {}
    private fun control(icon: Int, label: String, block: () -> Unit) =
        host.iconButton(icon,label,palette.color(R.color.toolbar_icon),block)

    private fun setupActions() {
        selectionBar.apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8),0,dp(12),0)
            addView(control(R.drawable.ms_close,"Clear selection",::clearSelection),LayoutParams(dp(48),dp(48)))
            total.typeface = compactTitleFace
            total.setPadding(dp(8),0,0,0)
            addView(total,LayoutParams(0,-2,1f))
            total.setAutoSizeTextTypeUniformWithConfiguration(12,20,1,android.util.TypedValue.COMPLEX_UNIT_SP)
            addView(control(R.drawable.lib_all,"Select all") {
                selected.addAll(visible.map { it.documentId })
                syncSelection()
            },LayoutParams(dp(Ui.touch),dp(Ui.touch)))
            addView(control(R.drawable.lib_invert,"Invert selection") {
                val inverse = visible.map { it.documentId }.filterNot { it in selected }
                selected.clear()
                selected.addAll(inverse)
                syncSelection()
            },LayoutParams(dp(Ui.touch),dp(Ui.touch)))
        }
        addView(selectionBar,LayoutParams(-1,dp(Ui.header)))
        actions.setBackgroundColor(palette.color(R.color.navigation_surface))
        actions.setPadding(dp(8),dp(8),dp(8),dp(8))
        for (action in LibraryAction.toolbar) {
            val tint = if (action == LibraryAction.DELETE) {
                if (Color.luminance(palette.color(R.color.navigation_surface)) > .5f) 0xffad303a.toInt() else 0xffffa6a2.toInt()
            } else palette.color(R.color.navigation_muted)
            val item = host.libraryButton(action,ActionStyle.TOOLBAR,tint).apply {
                setOnClickListener { selectionPulse(); act(action.command) }
            }
            actions.addView(item,LayoutParams(0,-1,1f))
        }
        selectionBar.visibility = GONE
        actions.visibility = GONE
    }
    private val snack = LinearLayout(host)
    private val dismissSnack = Runnable { snack.visibility = GONE }
    private fun undo(title: String,old: Map<String,Set<String>>) {
        snack.removeCallbacks(dismissSnack)
        snack.removeAllViews()
        snack.background = pill(palette.color(R.color.card_surface),18)
        snack.gravity = Gravity.CENTER_VERTICAL
        snack.elevation = dp(12).toFloat()
        snack.setPadding(dp(20),0,dp(8),0)
        snack.addView(text(title,14f,palette.color(R.color.text_primary)),LayoutParams(0,-2,1f))
        snack.addView(text("Undo",15f,accent).apply {
            gravity = Gravity.CENTER
            pressFeedback(18)
            setOnClickListener {
                prefs.edit().apply { old.forEach { (key,value) -> putStringSet(key,value) } }.apply()
                snack.visibility = GONE
                filter()
            }
        },LayoutParams(dp(72),dp(52)))
        snack.visibility = VISIBLE
        snack.postDelayed(dismissSnack,5500)
    }
    private fun act(action: String) {
        val items = selection()
        if (items.isEmpty()) return clearSelection()
        val pins = prefs.getStringSet("pins",null).orEmpty()
        val ids = items.map { it.documentId }.toSet()
        val roots = items.filter { it.count > 0 }.map { it.path }
        val physical = action in listOf("Cut","Copy","Rename","Delete")
        val batch = all.filter { (physical || prefs.accepts(it)) &&
            (it.documentId in ids || roots.any { folder -> it.path.inside(folder) }) }
        val uris = ArrayList(batch.map { it.mediaUri() })
        fun say(s: String) = Toast.makeText(host,s,Toast.LENGTH_SHORT).show()
        if (physical && batch.any { it.sourceUri != null }) return say("Added folders are read-only. Use your file manager for this action.")
        when (action) {
            "More" -> {
                val single = items.singleOrNull()
                val header = selectionHeader(single,total.text.toString(),batch.size)
                val summary = listOf(header.kind,
                    android.text.format.DateUtils.formatElapsedTime(batch.sumOf { it.duration } / 1000),
                    android.text.format.Formatter.formatShortFileSize(host,batch.sumOf { it.bytes })
                ).joinToString(" · ")
                val watched = uris.count { uri -> isWatched(uri.toString()) }
                SelectionSheet(host).show(header.title,summary,items,pins.containsAll(ids),batch.size,watched,
                    thumbnail = { image,entry,fallback ->
                        if (entry.count == 0) bindThumbnail(image,entry.mediaUri(),fallback)
                    },
                    run = { if (selected == ids) act(it) },
                    changed = { updates ->
                        val old = updates.keys.associateWith { prefs.getStringSet(it,null).orEmpty() }
                        prefs.edit().apply { updates.forEach { (key,value) -> putStringSet(key,value) } }.apply()
                        undo("Folder visibility updated",old)
                        selected.clear()
                        filter()
                    })
                return
            }
            "Open with" -> {
                val intent = android.content.Intent(android.content.Intent.ACTION_VIEW)
                    .setDataAndType(uris.single(),"video/*")
                    .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                runCatching { host.startActivity(android.content.Intent.createChooser(intent,"Open with")) }
                    .onFailure { say("No compatible app available") }
            }
            "Cut","Copy","Rename","Delete" -> { files.start(action,items,batch); return }
            "Play","Shuffle" -> {
                val order = if (action == "Play") batch else batch.shuffled()
                openLocal(order.first().mediaUri(),order)
            }
            "Add to queue" -> {
                planned.addAll(batch.map { it.id })
                say("${planned.size} queued · Play button starts queue")
                play.contentDescription = "Play queued videos"
            }
            "Pin","Unpin" -> {
                prefs.edit().putStringSet("pins",if (action == "Pin") pins + ids else pins - ids).apply()
                if (action == "Unpin") undo("Removed from pinned",mapOf("pins" to pins))
            }
            "Mark watched","Mark unwatched" -> {
                val edit = progress.edit()
                for (uri in uris) {
                    edit.putBoolean("seen:$uri",action == "Mark watched")
                }
                edit.apply()
            }
            "Properties" -> {
                libraryDialog(host,items.singleOrNull()?.name ?: total.text.toString()).apply {
                    group("Indexed videos")
                    row("${batch.size} videos · " + android.text.format.Formatter.formatFileSize(host,batch.sumOf { it.bytes }),R.drawable.ms_video_library) {}
                    row(android.text.format.DateUtils.formatElapsedTime(batch.sumOf { it.duration } / 1000),R.drawable.ic_material_access_time) {}
                    group("Location")
                    items.take(20).forEach { row(it.path,R.drawable.ic_material_folder_open) {} }
                }.show()
                return
            }
            "Share" -> {
                host.shareVideos(uris)
            }
        }
        selected.clear()
        filter()
    }

    private val adapter = object : BaseAdapter() {
        override fun getCount() = rows.size
        override fun getItem(position: Int) = rows[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun areAllItemsEnabled() = false
        override fun isEnabled(position: Int) = getItem(position).item != null
        override fun getViewTypeCount() = 3
        override fun getItemViewType(position: Int) = when (getItem(position).item?.count) {
            null -> 2
            0 -> 0
            else -> 1
        }
        override fun getView(position: Int, convert: View?, parent: ViewGroup): View {
            val entry = getItem(position).item ?: return text(getItem(position).heading,14f,accent).apply {
                isAccessibilityHeading = true
                setPadding(dp(8),dp(Ui.gutter),dp(8),dp(8))
                typeface = compactTitleFace
            }
            val cell = if (entry.count > 0) {
                ((convert as? FolderItem)?.takeIf { it.tiles == tiles } ?: FolderItem(tiles)).apply { bind(entry) }
            } else {
                ((convert as? Item)?.takeIf { it.tiles == tiles } ?: Item(tiles)).apply { bind(entry) }
            }
            val chosen = entry.documentId in selected
            cell.contentDescription = (if (chosen) "Selected, " else "") + entry.name +
                if (entry.unwatched > 0 && prefs.getBoolean("badges",true)) ", ${entry.unwatched} new" else ""
            val label = if (cell is Item) cell.name else (cell as FolderItem).title
            val pinned = entry.documentId in prefs.getStringSet("pins",null).orEmpty()
            label.setCompoundDrawablesRelativeWithIntrinsicBounds(if (pinned) LibraryAction.PIN.icon else 0,0,0,0)
            label.compoundDrawablePadding = dp(4)
            label.compoundDrawableTintList = android.content.res.ColorStateList.valueOf(accent)
            val check = if (cell is Item) cell.check else (cell as FolderItem).check
            check.animate().cancel()
            check.visibility = if (chosen) VISIBLE else GONE
            if (chosen && animateCheck == entry.documentId && host.motionStyle() != "Off") {
                animateCheck = null
                check.scaleX = .3f
                check.scaleY = .3f
                check.animate().scaleX(1f).scaleY(1f).setInterpolator(android.view.animation.OvershootInterpolator()).setDuration(220).start()
            } else { check.scaleX = 1f; check.scaleY = 1f }
            cell.isSelected = chosen
            cell.background = if (chosen || entry.documentId == highlight) pill(palette.color(R.color.option_selected),16) else null
            cell.alpha = if (selected.isEmpty() || chosen) 1f else .65f
            return cell
        }
    }

    init {
        orientation = VERTICAL
        val header = LinearLayout(host).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8),dp(8),dp(8),dp(8))
        }
        header.addView(back.apply {
            setImageResource(R.drawable.ic_material_round_arrow_back)
            setColorFilter(accent)
            contentDescription = "Back to parent folder"
            background = null
            pressFeedback(18,inset=dp(6))
            visibility = GONE
            setOnClickListener { if (!up()) host.finish() }
        }, LayoutParams(dp(48),dp(48)))
        modeButton = text("",Ui.title,accent).apply {
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER_VERTICAL
            includeFontPadding = false
        }
        header.addView(modeButton,LayoutParams(0,dp(48),1f))
        fun action(icon: Int, label: String, run: () -> Unit) {
            header.addView(control(icon,label,run),LayoutParams(dp(Ui.touch),dp(Ui.touch)))
        }
        action(R.drawable.lib_search,"Search videos") {
            val outgoing = outgoingPage()
            dismissPlayMenu()
            beforeSearch = list.firstVisiblePosition.coerceAtLeast(0)
            browseState = list.onSaveInstanceState()
            searching = true
            filter()
            enterPage(true,outgoing)
            searchBar.focusInput()
        }
        if (temporary == null) action(R.drawable.lib_folder_shortcut,"Open temporary folder") {
            dismissPlayMenu()
            host.startActivity(android.content.Intent(host,TemporaryFolderActivity::class.java))
        }
        action(R.drawable.lib_dashboard,"Sort and view options",::options)
        play.apply {
            contentDescription = "Play options"
            setImageResource(R.drawable.ic_material_round_play_arrow)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(14),dp(14),dp(14),dp(14))
            setColorFilter(palette.color(R.color.on_accent))
            elevation = dp(8).toFloat()
            background = pill(palette.color(R.color.floating_surface),16)
            pressFeedback(16, R.color.press_primary)
            setOnClickListener {
                if (planned.isNotEmpty()) {
                    val byId = all.associateBy { it.id }
                    val queue = planned.mapNotNull { byId[it] }
                    planned.clear()
                    play.contentDescription = "Play options"
                    if (queue.isNotEmpty()) {
                        openLocal(queue.first().mediaUri(),queue)
                        return@setOnClickListener
                    }
                }
                menu?.toggle()
            }
        }
        if (temporary == null && sample == null) {
            menu = QuickPlayMenu(host,palette,play,browse) {
                val last = progress.getString("lastLocal",null)
                if (last == null) Toast.makeText(host,"Play a local video first",Toast.LENGTH_SHORT).show()
                else openLocal(Uri.parse(last))
            }
        }
        addView(header,LayoutParams(-1,dp(Ui.header)))
        setupActions()
        searchBar = LibrarySearch(host,palette,{ closeSearch() }) { value ->
            query = value
            if (searching) {
                filter()
                list.setSelection(0)
            }
        }
        if(sample==null) addView(searchBar,LayoutParams(-1,dp(Ui.header)).apply { setMargins(dp(8),0,dp(8),0) })
        addView(manageVideos,LayoutParams(-1,dp(Ui.touch)))
        sections.visibility = GONE
        addView(sections,LayoutParams(-1,-2).apply { setMargins(dp(12),0,dp(12),dp(8)) })
        summary.apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20),0,dp(20),dp(8))
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.START
            visibility = if (allowed() && path == null && prefs.getBoolean("librarySummary",false) && !searching) VISIBLE else GONE
        }
        addView(summary, LayoutParams(-1,dp(36)))
        list.apply {
            // The framework selector moves between cells. Each cell draws its own feedback.
            selector = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
            verticalSpacing = dp(8)
            horizontalSpacing = dp(8)
            setPadding(dp(8),dp(4),dp(8),dp(88))
            background = pill(palette.color(R.color.library_surface),24)
            clipToOutline = true
            isVerticalScrollBarEnabled = false
            clipToPadding = false
            this.adapter = this@VideoLibrary.adapter
            if (temporary == null) setOnItemLongClickListener { _,_,position,_ ->
                rows[position].item?.let { toggle(it) }
                true
            }
            setOnItemClickListener { _,_,position,_ ->
                val entry = rows[position].item ?: return@setOnItemClickListener
                if (selected.isNotEmpty()) toggle(entry) else if (entry.count > 0) {
                    val outgoing = list.outgoingPage()
                    collection = null
                    if (mode == "Library") { mode = "Folders"; returnToLibrary = true }
                    if (searching) {
                        closeSearch(restorePosition = false)
                        parentPositions[path] = beforeSearch
                        browseState?.let { parentStates[path] = it }
                    } else {
                        parentPositions[path] = firstVisiblePosition
                        onSaveInstanceState()?.let { parentStates[path] = it }
                    }
                    path = entry.path
                    filter()
                    setSelection(0)
                    list.enterPage(true,outgoing)
                } else openLocal(entry.mediaUri())
            }
        }
        empty.addView(searchIcon,LayoutParams(dp(88),dp(88)).apply { bottomMargin = dp(16) })
        empty.addView(searchTitle)
        empty.addView(message)
        empty.addView(grant, LayoutParams(-2,dp(48)))
        addView(pullRefresh.apply {
            addView(list,FrameLayout.LayoutParams(-1,-1).apply {
                setMargins(dp(8),0,dp(8),dp(8))
            })
            addView(empty,FrameLayout.LayoutParams(-1,-1).apply { setMargins(dp(8),0,dp(8),dp(8)) })
            addView(skeleton,FrameLayout.LayoutParams(-1,-1).apply { setMargins(dp(8),0,dp(8),dp(8)) })
            skeleton.visibility = GONE
            addView(snack,FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM).apply {
                setMargins(dp(16),0,dp(16),dp(16))
            })
            snack.visibility = GONE
            menu?.let { addView(it,FrameLayout.LayoutParams(-1,-1)) }
            addView(play,FrameLayout.LayoutParams(dp(56),dp(56),Gravity.BOTTOM or Gravity.END).apply {
                marginEnd = dp(20)
                bottomMargin = dp(20)
            })
        }, LayoutParams(-1,0,1f))
        addView(actions,LayoutParams(-1,dp(Ui.dock)))
        list.emptyView = empty
        isFocusableInTouchMode = true
        if (sample == null) requestFocus()
        if (temporary != null) {
            filter()
            message.text = host.getString(R.string.reading_folder)
        } else {
            // Keep the header label and rounded content surface (with matching skeleton rows) visible immediately.
            syncHeader()
            if (loading && allowed() && !searching) {
                empty.background = pill(palette.color(R.color.library_surface), 24)
                skeleton.configure(mode, tiles)
                skeleton.alpha = 1f
                skeleton.visibility = VISIBLE
            }
        }
    }

    private fun syncHeader() {
        val current = path
        modeButton.setPaddingRelative(if (current == null) dp(Ui.inset - 8) else 0, 0, 0, 0)
        modeButton.textSize = if (current == null) Ui.title else COMPACT_TITLE_SP
        modeButton.typeface = if (current == null) largeHeaderFace else compactTitleFace
        modeButton.text = current?.substringAfterLast('/') ?: mode
        back.visibility = if (current != null) VISIBLE else GONE
    }

    fun renderSample() {
        if(sample!=null) {
            mode="Folders"
            grid=false
            sort="Name"
            descending=false
            filter()
        }
    }

    private var optionsSheet: SortViewSheet? = null
    val optionsOpen get() = optionsSheet?.showingOptions == true
    fun options() {
        dismissPlayMenu()
        if (optionsSheet?.isShowing == true) return
        optionsSheet = SortViewSheet(host,LibraryView(mode,sort,descending,grid),temporary!=null) { view ->
            if (view == LibraryView(mode,sort,descending,grid)) {
                adapter.notifyDataSetChanged()
                return@SortViewSheet
            }
            if (mode != view.mode) {
                returnToLibrary = false
                collection = null
                path = null
            }
            mode = view.mode
            sort = view.sort
            descending = view.descending
            grid = view.grid
            filter()
            list.setSelection(0)
        }.also { sheet ->
            sheet.setOnDismissListener { if (optionsSheet === sheet) optionsSheet = null }
            sheet.show()
        }
    }

    private fun requestVideos() {
        val permissions = if (Build.VERSION.SDK_INT >= 34)
            arrayOf(permission,android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        else arrayOf(permission)
        host.requestPermissions(permissions,71)
    }

    private fun fullAccess() = host.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    private val scanner = LibraryScanner(host.applicationContext)
    private fun automatic() = temporary == null && prefs.getBoolean("automatic",true)
    private fun allowed() = temporary != null || sample!=null || sources.roots.isNotEmpty() || !automatic() || mediaAccess()
    private fun mediaAccess() = fullAccess() || (Build.VERSION.SDK_INT >= 34 &&
        host.checkSelfPermission(android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED)
    private var browseState: android.os.Parcelable? = null
    private var beforeSearch = 0
    private var returnToLibrary = false
    private fun closeSearch(restorePosition: Boolean = true) {
        if (!searching) return
        val outgoing = if (restorePosition) outgoingPage() else null
        requestFocus()
        searchBar.hideKeyboard()
        searching = false
        searchBar.restore("")
        filter()
        // GridView can have no selected row in touch mode. Restore its own scroll
        // snapshot instead of forcing layout from the invalid selected position.
        if (restorePosition) {
            if (rows.isNotEmpty()) browseState?.let { list.onRestoreInstanceState(it) }
            enterPage(false,outgoing)
        }
        browseState = null
    }

    private var shortFolder: String? = null
    private var highlight: String? = null
    private var revealShort = false
    fun showShortFolder(folder: String, clip: String?) {
        shortFolder = folder
        path = folder
        mode = "Folders"
        highlight = clip
        revealShort = true
    }

    fun up(): Boolean {
        if (dismissPlayMenu()) return true
        if (selected.isNotEmpty()) { clearSelection(); return true }
        if (searching) { closeSearch(); return true }
        if (collection != null) {
            val outgoing = list.outgoingPage()
            collection = null
            filter()
            list.enterPage(false,outgoing)
            return true
        }
        val current = path ?: return false
        if (current == temporaryRoot) return false
        if (current == shortFolder) { host.finish(); return true }
        val outgoing = list.outgoingPage()
        if (returnToLibrary) { mode = "Library"; returnToLibrary = false }
        path = if (mode == "Tree" && '/' in current) current.substringBeforeLast('/') else null
        val savedState = parentStates.remove(path)
        val savedPos = parentPositions.remove(path) ?: 0
        filter()
        if (savedState != null) {
            list.onRestoreInstanceState(savedState)
        } else {
            list.setSelection(savedPos)
        }
        // Fallback if GridView in touch mode ignores restore before its next layout pass.
        list.post {
            if (rows.isNotEmpty() && savedPos > 0 && list.firstVisiblePosition == 0) {
                list.setSelection(savedPos)
            }
        }
        list.enterPage(false,outgoing)
        return true
    }

    private fun filter() {
        val current = path
        val pins = prefs.getStringSet("pins",null).orEmpty()
        val source = sample ?: if (searching && query.isBlank()) emptyList() else all.filter { temporary != null || prefs.accepts(it) }.map {
            val key = it.mediaUri().toString()
            it.copy(unwatched=if (isWatched(key)) 0 else 1)
        }
        sections.removeAllViews()
        val shortcuts = mapOf("recent" to "Recently added","continue" to "Continue watching")
            .filterKeys { prefs.getBoolean(it,false) }
        if (collection !in shortcuts) collection = null
        if (sample==null && !searching) shortcuts.forEach { (key,title) ->
            sections.addView(text(title,13f,if (collection == key) accent else muted).apply {
                gravity = Gravity.CENTER
                background = pill(palette.color(if (collection == key) R.color.option_selected else R.color.card_surface),20)
                pressFeedback(20)
                setOnClickListener {
                    val outgoing = list.outgoingPage()
                    collection = if (collection == key) null else key
                    filter()
                    list.setSelection(0)
                    list.enterPage(true,outgoing)
                }
            },LayoutParams(0,dp(Ui.touch),1f).apply { setMargins(dp(4),0,dp(4),0) })
        }
        val results = when {
            searching && temporaryRoot != null -> libraryRows(source,"Tree",temporaryRoot,query,sort,descending)
            searching -> searchLibrary(source,mode,query,sort,descending)
            collection == "recent" -> source.sortedByDescending { it.added }.take(50)
            collection == "continue" -> source.filter { progress.getFloat(it.mediaUri().toString(),0f)>0f }
                .sortedByDescending { progress.getLong("played:" + it.mediaUri(),0L) }
            else -> libraryRows(source,mode,path,"",sort,descending)
        }
        visible = if (collection == null) results.sortedByDescending { it.documentId in pins } else results
        rows = if (query.isEmpty()) visible.map { Row(it) } else buildList {
            val (folders,videos) = visible.partition { it.count > 0 }
            for ((name,items) in listOf("Folders" to folders,"Videos" to videos)) {
                if (items.isEmpty()) continue
                add(Row(heading="$name (${items.size})"))
                items.forEach { add(Row(it)) }
            }
        }
        list.numColumns = if (tiles) (resources.configuration.screenWidthDp / 164).coerceAtLeast(2) else 1
        selected.retainAll(visible.map { it.documentId }.toSet())
        syncSelection()
        syncHeader()
        val unit = if (query.isNotEmpty()) R.plurals.result_count else when (mode) {
            "Library" -> R.plurals.video_count
            "Tree" -> R.plurals.storage_count
            else -> R.plurals.folder_count
        }
        val details = prefs.getBoolean("librarySummary",false)
        summary.visibility = if (allowed() && current == null && details && !searching) VISIBLE else GONE
        summary.text = host.getString(R.string.library_summary,
            resources.getQuantityString(unit,visible.size,visible.size),sort,if (descending) "↓" else "↑")
        val waiting = loading && allowed() && all.isEmpty() && !searching
        manageVideos.visibility = if (sample==null && !searching && automatic() && !fullAccess() && allowed() && !waiting) VISIBLE else GONE
        grant.visibility = if (allowed()) View.GONE else View.VISIBLE
        val prompt = searching && allowed()
        searchIcon.visibility = if (prompt && resources.configuration.screenHeightDp >= 480) VISIBLE else GONE
        searchTitle.visibility = if (prompt) VISIBLE else GONE
        searchTitle.text = if (query.isBlank()) "Search" else "No matches"
        empty.background = if (searching || waiting) pill(palette.color(R.color.library_surface),24) else null
        message.textSize = if (searching) Ui.secondary else Ui.body
        message.text = when {
            waiting -> ""
            searching && !allowed() -> "Allow access to search your videos"
            searching && query.isBlank() -> "Type to search files and folders"
            !allowed() -> "Allow access to see your videos here, or open one with the folder button."
            searching -> "Try another video or folder name"
            collection == "continue" -> "Partially watched videos appear here"
            temporary != null -> "No accessible videos in this folder"
            !automatic() && sources.roots.isEmpty() -> "Add a folder in Media & Library or turn on automatic discovery"
            else -> "No videos found"
        }
        val justLoaded = !waiting && !hasShownContent && rows.isNotEmpty()
        if (rows.isNotEmpty()) hasShownContent = true
        adapter.notifyDataSetChanged()
        if (waiting) {
            skeleton.animate().cancel()
            skeleton.configure(mode, tiles)
            skeleton.alpha = 1f
            skeleton.visibility = VISIBLE
        } else if (justLoaded && skeleton.visibility == VISIBLE && isLaidOut && host.motionStyle() != "Off") {
            skeleton.animate().cancel()
            skeleton.animate().alpha(0f).setDuration(Ui.change).setInterpolator(Ui.ease)
                .withEndAction {
                    skeleton.visibility = GONE
                    skeleton.alpha = 1f
                }.start()
            list.animate().cancel()
            list.alpha = 0f
            list.animate().alpha(1f).setDuration(Ui.change).setInterpolator(Ui.ease).start()
        } else {
            skeleton.animate().cancel()
            skeleton.visibility = GONE
            skeleton.alpha = 1f
            if (justLoaded && isLaidOut && host.motionStyle() != "Off") {
                list.animate().cancel()
                list.alpha = 0f
                list.animate().alpha(1f).setDuration(Ui.change).setInterpolator(Ui.ease).start()
            }
        }
    }

    private val finishScan = Runnable {
        pullRefresh.setScanning(false)
        refresh()
    }

    private fun rescan() {
        if (!allowed()) { grant.performClick(); return }
        if (pullRefresh.refreshing) return
        if (!automatic() || !mediaAccess()) { thumbs.evictAll(); refresh(); return }
        pullRefresh.setScanning(true)
        thumbs.evictAll()
        refresh()
        // Android may not invoke a callback if the scanner service disconnects.
        updates.postDelayed(finishScan,15000)
        val app = host.applicationContext
        indexer.execute {
            fun done() {
                updates.post {
                    if (!indexer.isShutdown && pullRefresh.refreshing) {
                        updates.removeCallbacks(finishScan)
                        updates.postDelayed(finishScan,300)
                    }
                }
            }
            try {
                val roots = app.getExternalFilesDirs(null).filterNotNull()
                    .map { it.absolutePath.substringBefore("/Android/data/") }.distinct()
                val paths = if (Build.VERSION.SDK_INT >= 29) roots else roots.flatMap { root ->
                    java.io.File(root).walkTopDown().onEnter {
                        !indexer.isShutdown && !it.isHidden && it.name != "Android" &&
                            !java.io.File(it,".nomedia").exists()
                    }.filter { it.isFile && !it.isHidden &&
                        android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(it.extension.lowercase())
                            ?.startsWith("video/") == true }.map { it.absolutePath }.toList()
                }
                if (paths.isEmpty() || indexer.isShutdown) return@execute done()
                val remaining = java.util.concurrent.atomic.AtomicInteger(paths.size)
                android.media.MediaScannerConnection.scanFile(app,paths.toTypedArray(),null) { _,_ ->
                    if (remaining.decrementAndGet() == 0) done()
                }
            } catch (_: RuntimeException) { done() }
        }
    }

    fun refresh() {
        if (sample!=null) return
        if (temporary == null && isAttachedToWindow) TransferService.complete = completed
        play.contentDescription = if (planned.isEmpty()) "Play options" else "Play queued videos"
        if (indexer.isShutdown) return
        updates.removeCallbacks(reload)
        val request = ++generation
        val indexed = automatic() && mediaAccess()
        observing = temporary == null && prefs.getBoolean("autoRefresh",true) && (indexed || sources.roots.isNotEmpty())
        sources.observe(changes,indexed,observing)
        if (!allowed()) {
            loading = false
            all = emptyList()
            thumbs.evictAll()
            filter()
            onIndexed()
            return
        }
        indexer.execute {
            if (request != generation) return@execute
            val rows = mutableListOf<LibraryEntry>()
            val modern = Build.VERSION.SDK_INT >= 29
            val volumes = sources.volumes()
            val columns = arrayOf("_id","_display_name","bucket_display_name","duration","date_added","_size") +
                if (modern) arrayOf("relative_path","volume_name","width","height","orientation") else arrayOf("_data","width","height")
            if (indexed) try {
                fun media(projection: Array<String>) =
                    host.contentResolver.query(videos,projection,null,null,"date_added DESC, _id DESC")
                // Some older Android providers reject rotation in video projections.
                val cursor = try { media(columns) } catch (e: IllegalArgumentException) {
                    if (!modern) throw e
                    media(columns.dropLast(1).toTypedArray())
                }
                cursor?.use { c ->
                    val rotation = c.getColumnIndex("orientation")
                    while (c.moveToNext()) {
                        val raw = c.getString(6).orEmpty()
                        val folder = if (modern) {
                            val volume = LibrarySources.volumeName(c.getString(7) ?: "primary",volumes)
                            "$volume/${raw.trim('/')}".trimEnd('/')
                        } else raw.substringBeforeLast('/',"").replaceFirst("/storage/emulated/0/","Internal storage/").removePrefix("/storage/").trim('/')
                        rows.add(LibraryEntry(c.getLong(0), c.getString(1) ?: "Video",
                            folder.ifBlank { c.getString(2) ?: "Storage" }, c.getLong(3), c.getLong(4), c.getLong(5),
                            documentId = if (modern) {
                                val volume = c.getString(7).orEmpty()
                                (if (volume == "external_primary") "primary" else volume.uppercase(java.util.Locale.ROOT)) +
                                    ":" + raw.trim('/').let { if (it.isEmpty()) "" else "$it/" } + c.getString(1)
                            } else if (raw.startsWith("/storage/emulated/0/")) "primary:" + raw.removePrefix("/storage/emulated/0/")
                                else raw.removePrefix("/storage/").replaceFirst("/",":"),
                            aspect = displayAspect(c.getInt(if (modern) 8 else 7),c.getInt(if (modern) 9 else 8),
                                if (rotation >= 0) c.getInt(rotation) else 0),
                            shape = videoShape(c.getInt(if (modern) 8 else 7),c.getInt(if (modern) 9 else 8),
                                if (rotation >= 0) c.getInt(rotation) else 0)))
                    }
                }
            } catch (_: SecurityException) { rows.clear() }
            catch (_: IllegalArgumentException) { rows.clear() }
            scanner.supplement(rows,volumes,indexed && fullAccess(),temporary) { request!=generation || indexer.isShutdown }
            updates.post {
                if (request != generation || indexer.isShutdown) return@post
                all = if (indexed && !mediaAccess()) emptyList() else rows
                if (temporary != null) {
                    filter()
                    return@post
                }
                val edit = progress.edit()
                for (row in all) {
                    val key = "moved:" + row.documentId
                    val old = progress.getString(key,null) ?: continue
                    val new = row.mediaUri().toString()
                    if (old != new) {
                        for (prefix in listOf("seen:","played:")) {
                            if (progress.contains(prefix+old)) {
                                if (prefix == "seen:") edit.putBoolean(prefix+new,progress.getBoolean(prefix+old,false))
                                else edit.putLong(prefix+new,progress.getLong(prefix+old,0L))
                                edit.remove(prefix+old)
                            }
                        }
                        if (progress.contains(old)) edit.putFloat(new,progress.getFloat(old,0f)).remove(old)
                        if (progress.getString("lastLocal",null) == old) edit.putString("lastLocal",new)
                    }
                    edit.remove(key)
                }
                edit.apply()
                loading = false
                filter()
                onIndexed()
                if (revealShort) {
                    revealShort = false
                    val at = this@VideoLibrary.rows.indexOfFirst { it.item?.documentId == highlight }
                    if (at >= 0) {
                        list.setSelection(at)
                        list.postDelayed({ highlight = null; adapter.notifyDataSetChanged() },1600)
                    } else {
                        highlight = null
                        Toast.makeText(host,"Video unavailable or hidden by library filters",Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }
    // A thumbnail backlog must never delay a tap. A slow document provider
    // can still fall back to the normal mpv orientation check after launch.
    private val opener = Executors.newSingleThreadExecutor()
    private var pendingOpen: Runnable? = null

    fun openLocal(uri: Uri, queue: List<LibraryEntry> = visible) {
        if (pendingOpen != null || opener.isShutdown) return
        PlayerLaunch.pendingQueue = queue.filter { it.count == 0 }.map {
            dev.anyplay.webview.player.QueueVideo(it.mediaUri(),it.name,it.duration,it.documentId)
        }
        val fallback = Runnable {
            pendingOpen = null
            if (isShown && !host.isFinishing && !host.isDestroyed) PlayerLaunch.open(host, uri, temporary=temporary!=null)
        }
        pendingOpen = fallback
        postDelayed(fallback, 400)
        opener.execute {
            val mode = PlayerLaunch.inspect(host.applicationContext, uri)
            host.runOnUiThread {
                if (pendingOpen !== fallback) return@runOnUiThread
                cancelOpen()
                if (!isShown || host.isFinishing || host.isDestroyed) return@runOnUiThread
                if (mode == null) {
                    Toast.makeText(host, "Video unavailable. Open it again from Files.", Toast.LENGTH_LONG).show()
                } else PlayerLaunch.open(host, uri, mode, temporary!=null)
            }
        }
    }

    fun cancelOpen() {
        pendingOpen?.let { removeCallbacks(it) }
        pendingOpen = null
    }

    internal class Snapshot(
        val all: List<LibraryEntry>,
        val loading: Boolean,
        val path: String?,
        val mode: String,
        val collection: String?,
        val returnToLibrary: Boolean,
        val parentPositions: Map<String?, Int>,
        val searching: Boolean,
        val query: String,
        val beforeSearch: Int,
        val firstVisible: Int,
        val selected: Set<String>,
        val hasShownContent: Boolean,
    )

    internal fun snapshot(): Snapshot = Snapshot(
        all = all,
        loading = loading,
        path = path,
        mode = mode,
        collection = collection,
        returnToLibrary = returnToLibrary,
        parentPositions = HashMap(parentPositions),
        searching = searching,
        query = query,
        beforeSearch = beforeSearch,
        firstVisible = list.firstVisiblePosition.coerceAtLeast(0),
        selected = HashSet(selected),
        hasShownContent = hasShownContent,
    )

    internal fun restoreSnapshot(s: Snapshot) {
        if (temporary != null) return
        all = s.all
        loading = s.loading
        path = s.path
        mode = s.mode
        collection = s.collection
        returnToLibrary = s.returnToLibrary
        parentPositions.clear()
        parentPositions.putAll(s.parentPositions)
        searching = s.searching
        beforeSearch = s.beforeSearch
        selected.clear()
        selected.addAll(s.selected)
        hasShownContent = s.hasShownContent || s.all.isNotEmpty()
        searchBar.restore(s.query)
        filter()
        list.setSelection(s.firstVisible)
    }

    fun inheritLibrary(previous: VideoLibrary) {
        all = previous.all
        loading = previous.loading
        path = previous.path
        mode = previous.mode
        returnToLibrary = previous.returnToLibrary
        parentPositions.putAll(previous.parentPositions)
        parentStates.putAll(previous.parentStates)
        searching = previous.searching
        beforeSearch = previous.beforeSearch
        collection = previous.collection
        browseState = previous.browseState
        hasShownContent = previous.hasShownContent || previous.all.isNotEmpty()
        searchBar.restore(previous.query)
        filter()
        list.setSelection(previous.list.firstVisiblePosition.coerceAtLeast(0))
    }

    private val completed: () -> Unit = { thumbs.evictAll(); refresh() }
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if(sample==null && temporary==null) TransferService.complete = completed
    }
    override fun onDetachedFromWindow() {
        if (TransferService.complete === completed) TransferService.complete = null
        super.onDetachedFromWindow()
    }
    fun dispose() {
        optionsSheet?.dismiss()
        if (observing) host.contentResolver.unregisterContentObserver(changes)
        observing = false
        updates.removeCallbacksAndMessages(null)
        indexer.shutdownNow()
        cancelOpen()
        opener.shutdownNow()
        worker.shutdownNow()
    }
}
