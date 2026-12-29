package dev.anyplay.webview

import dev.anyplay.webview.player.*
import android.app.Activity
import dev.anyplay.webview.player.TrackAdjustment
import dev.anyplay.webview.player.CaptionLayout
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper
import java.io.File

/**
 * JVM screenshot preview harness (no APK / emulator required).
 * Run with:
 *   ANYPLAY_ANDROID_TOOLS=/path/to/android-tools \
 *     ./build-local.sh testDebugUnitTest --tests dev.anyplay.webview.UiPreviewTest -PanyplayPreviews=true
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h851dp-440dpi")
class UiPreviewTest {

    private fun outputDir(): File {
        val dir = File("build/outputs/ui-previews")
        dir.mkdirs()
        return dir
    }

    private fun hostActivity(
        mode: String = "Dark",
        amoled: Boolean = false,
        themePreset: String = "Default",
        badgeShape: String = "Circle",
    ): Activity {
        val controller = Robolectric.buildActivity(Activity::class.java)
        val activity = controller.get()
        activity.setTheme(R.style.Companion)
        activity.getSharedPreferences("appearance", Activity.MODE_PRIVATE).edit()
            .putString("mode", mode)
            .putBoolean("amoled", amoled)
            .putString("theme", themePreset)
            .putString("badgeShape", badgeShape)
            .remove("accent")
            .commit()
        controller.create().start().resume().visible()
        return activity
    }

    private fun measureAndLayout(view: View, widthPx: Int, heightPx: Int) {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, widthPx, heightPx)
        ShadowLooper.idleMainLooper()
    }

    private fun drawToBitmap(view: View, widthPx: Int, heightPx: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        view.draw(canvas)
        return bitmap
    }

    private fun savePng(bitmap: Bitmap, name: String): File {
        val file = File(outputDir(), "$name.png")
        file.outputStream().use { out ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) { "Failed to write $file" }
        }
        println("UI_PREVIEW: ${file.absolutePath} (${bitmap.width}x${bitmap.height})")
        return file
    }

    private fun withDock(activity: Activity, palette: Appearance, page: View): LinearLayout {
        val dp = { n: Int -> activity.px(n) }
        val accent = palette.color(R.color.accent)
        return LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.color(R.color.app_background))
            addView(page, LinearLayout.LayoutParams(-1, 0, 1f))
            val nav = LinearLayout(activity).apply {
                gravity = Gravity.CENTER
                setBackgroundColor(palette.color(R.color.navigation_surface))
                setPadding(dp(12), dp(8), dp(12), dp(8))
            }
            val items = listOf(
                Triple("Videos", R.drawable.ic_tab_video_library, page is VideoLibrary),
                Triple("Shorts", R.drawable.ic_shorts, false),
                Triple("Connections", if (page is ConnectionsPage) R.drawable.ic_tab_link_active else R.drawable.ic_tab_link, page is ConnectionsPage),
                Triple("Settings", if (page !is VideoLibrary && page !is ConnectionsPage) R.drawable.ic_tab_settings_active else R.drawable.ic_tab_settings, page !is VideoLibrary && page !is ConnectionsPage),
            )
            items.forEach { (label, icon, active) ->
                val item = activity.dockItem(label, icon, rail = false).apply {
                    isSelected = active
                    val glyph = getChildAt(0) as ImageView
                    glyph.background = if (active) GradientDrawable().apply {
                        cornerRadius = dp(22).toFloat()
                        setColor(palette.color(R.color.navigation_selected))
                    } else null
                    val color = if (active) accent else palette.color(R.color.navigation_muted)
                    (getChildAt(1) as TextView).setTextColor(color)
                    glyph.setColorFilter(color)
                }
                nav.addView(item, LinearLayout.LayoutParams(0, dp(Ui.dock - 16), 1f))
            }
            addView(nav, LinearLayout.LayoutParams(-1, -2))
        }
    }

    private fun renderPage(
        name: String,
        initial: String?,
        mode: String = "Dark",
        amoled: Boolean = false,
        themePreset: String = "Default",
        badgeShape: String = "Circle",
        includeDock: Boolean = false,
        widthDp: Int = 393,
        heightDp: Int = 852,
    ): Bitmap {
        val activity = hostActivity(mode = mode, amoled = amoled, themePreset = themePreset, badgeShape = badgeShape)
        val palette = Appearance(activity)
        val page = PreferencesPage(activity, palette, initial, {}, {})
        val root = if (includeDock) withDock(activity, palette, page) else page
        activity.setContentView(root)
        val density = activity.resources.displayMetrics.density
        val widthPx = (widthDp * density).toInt()
        val heightPx = (heightDp * density).toInt()
        measureAndLayout(root, widthPx, heightPx)
        val bitmap = drawToBitmap(root, widthPx, heightPx)
        savePng(bitmap, name)
        return bitmap
    }

    private fun findFirstScrollView(view: View): android.widget.ScrollView? {
        if (view.visibility != View.VISIBLE) return null
        if (view is android.widget.ScrollView) return view
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) {
                findFirstScrollView(view.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    private fun renderSettingsScrollStates() {
        val activity = hostActivity()
        val palette = Appearance(activity)
        val page = PreferencesPage(activity, palette, null, {}, {})
        val root = withDock(activity, palette, page)
        activity.setContentView(root)
        val density = activity.resources.displayMetrics.density
        val widthPx = (393 * density).toInt()
        val heightPx = (852 * density).toInt()
        measureAndLayout(root, widthPx, heightPx)
        // Second layout pass ensures spacer/collapseRange metrics are applied identically to a real frame.
        measureAndLayout(root, widthPx, heightPx)

        val scroll = findFirstScrollView(page) ?: return
        val maxMid = (34 * density).toInt()
        val collapsed = (74 * density).toInt()
        for ((name, y) in listOf("01b_settings_mid_scroll" to maxMid, "01c_settings_collapsed" to collapsed)) {
            scroll.scrollTo(0, y)
            ShadowLooper.idleMainLooper()
            savePng(drawToBitmap(root, widthPx, heightPx), name)
        }

        // Bottom viewport showing the lower half of Settings above the dock.
        val content = scroll.getChildAt(0)
        val maxScroll = (content.height - scroll.height).coerceAtLeast(0)
        scroll.scrollTo(0, maxScroll)
        ShadowLooper.idleMainLooper()
        savePng(drawToBitmap(root, widthPx, heightPx), "01d_settings_bottom")

        // Full-page tall image showing every Settings category from top to bottom.
        scroll.scrollTo(0, 0)
        val gutter = activity.px(16)
        val contentWidth = widthPx - gutter * 2
        content.measure(
            View.MeasureSpec.makeMeasureSpec(contentWidth, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        content.layout(0, 0, contentWidth, content.measuredHeight)
        val barPx = activity.px(SettingsUi.header)
        val fullHeight = barPx + content.measuredHeight
        val fullBitmap = Bitmap.createBitmap(widthPx, fullHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(fullBitmap)
        canvas.drawColor(palette.settingsBackground())
        // Draw expanded title + header bar from the normal viewport on top of the full content strip.
        val topSlice = drawToBitmap(root, widthPx, barPx + activity.px(92))
        canvas.save()
        canvas.translate(gutter.toFloat(), barPx.toFloat())
        content.draw(canvas)
        canvas.restore()
        canvas.drawBitmap(topSlice, 0f, 0f, null)
        savePng(fullBitmap, "01_settings_full")
    }

    private fun renderAppearanceFullAndCollapsed() {
        val activity = hostActivity(themePreset = "Dynamic")
        val palette = Appearance(activity)
        val page = PreferencesPage(activity, palette, "Appearance", {}, {})
        activity.setContentView(page)
        val density = activity.resources.displayMetrics.density
        val widthPx = (393 * density).toInt()
        val heightPx = (852 * density).toInt()
        measureAndLayout(page, widthPx, heightPx)
        measureAndLayout(page, widthPx, heightPx)

        val scroll = findFirstScrollView(page) ?: return
        // Full Appearance page showing Theme + Accent + Navigation without clipping.
        val content = scroll.getChildAt(0)
        val gutter = activity.px(16)
        val contentWidth = widthPx - gutter * 2
        content.measure(
            View.MeasureSpec.makeMeasureSpec(contentWidth, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        content.layout(0, 0, contentWidth, content.measuredHeight)
        val barPx = activity.px(SettingsUi.header)
        val fullHeight = barPx + content.measuredHeight
        val fullBitmap = Bitmap.createBitmap(widthPx, fullHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(fullBitmap)
        canvas.drawColor(palette.settingsBackground())
        val topSlice = drawToBitmap(page, widthPx, barPx + activity.px(92))
        canvas.save()
        canvas.translate(gutter.toFloat(), barPx.toFloat())
        content.draw(canvas)
        canvas.restore()
        canvas.drawBitmap(topSlice, 0f, 0f, null)
        savePng(fullBitmap, "02_appearance_full")

        // Collapsed Appearance state confirming single morphing title works identically to Settings.
        scroll.scrollTo(0, (74 * density).toInt())
        ShadowLooper.idleMainLooper()
        savePng(drawToBitmap(page, widthPx, heightPx), "02d_appearance_collapsed")
    }

    private fun renderSubtitlesFull() {
        val activity = hostActivity(themePreset = "Dynamic")
        val palette = Appearance(activity)
        val page = PreferencesPage(activity, palette, "Subtitles", {}, {})
        activity.setContentView(page)
        val density = activity.resources.displayMetrics.density
        val widthPx = (393 * density).toInt()
        val heightPx = (852 * density).toInt()
        measureAndLayout(page, widthPx, heightPx)
        measureAndLayout(page, widthPx, heightPx)

        val scroll = findFirstScrollView(page) ?: return
        val content = scroll.getChildAt(0)
        val gutter = activity.px(16)
        val contentWidth = widthPx - gutter * 2
        content.measure(
            View.MeasureSpec.makeMeasureSpec(contentWidth, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        content.layout(0, 0, contentWidth, content.measuredHeight)
        val barPx = activity.px(SettingsUi.header)
        val fullHeight = barPx + content.measuredHeight
        val fullBitmap = Bitmap.createBitmap(widthPx, fullHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(fullBitmap)
        canvas.drawColor(palette.settingsBackground())
        val topSlice = drawToBitmap(page, widthPx, barPx + activity.px(92))
        canvas.save()
        canvas.translate(gutter.toFloat(), barPx.toFloat())
        content.draw(canvas)
        canvas.restore()
        canvas.drawBitmap(topSlice, 0f, 0f, null)
        savePng(fullBitmap, "03_subtitles_full")
    }

    @Test
    fun settingsRowMinimumAcrossPages() {
        val activity = hostActivity()
        val palette = Appearance(activity)
        activity.getSharedPreferences("library",0).edit().putBoolean("boost",true).commit()
        val minimum = activity.px(72)
        fun inspect(view: View): Int {
            if (view.visibility == View.GONE || view !is android.view.ViewGroup) return 0
            var count = 0
            for (i in 0 until view.childCount) {
                val child = view.getChildAt(i)
                if (child.visibility == View.GONE) continue
                if (view is SettingsGroup && child !is SettingsGroup || view is android.widget.RadioGroup) {
                    check(child.height >= minimum) { "Short row: ${child.tag} ${child.height} < $minimum" }
                    count++
                }
                count += inspect(child)
            }
            return count
        }
        for (name in listOf(null) + settingsCategories.map { it.title }) {
            val page = PreferencesPage(activity,palette,name,{}, {})
            activity.setContentView(page)
            measureAndLayout(page,activity.px(393),activity.px(852))
            check(inspect(page) > 0) { "No rows checked for $name" }
            if (name != null && System.getProperty("anyplay.previews") == "true") {
                savePng(drawToBitmap(page,page.width,page.height),"rows_" + name.replace(" ", "_"))
            }
        }
    }

    @Test
    fun pageTransitionTransforms() {
        val host = hostActivity()
        val prefs = host.getSharedPreferences("library",0)
        val page = View(host)
        host.setContentView(page)
        measureAndLayout(page,host.px(393),host.px(852))
        for (style in pageMotionStyles) {
            prefs.edit().putString("motion",style).commit()
            check(host.preferredMotionStyle() == style)
            for (forward in listOf(true,false)) {
                page.enterPage(forward)
                val direction = if (forward) 1 else -1
                when (style) {
                    "Classic Slide" -> check(page.translationX * direction > 0 && page.scaleX == 1f)
                    "Depth Zoom" -> check(page.translationX == 0f && (1f-page.scaleX)*direction > 0)
                    "Expressive Parallax" -> check(page.translationX * direction > 0 && (1f-page.scaleX)*direction > 0)
                    "Off" -> check(page.alpha == 1f && page.translationX == 0f && page.scaleX == 1f)
                }
                ShadowLooper.idleMainLooper(500,java.util.concurrent.TimeUnit.MILLISECONDS)
                check(page.alpha == 1f && page.translationX == 0f && page.scaleX == 1f && page.scaleY == 1f) {
                    "$style did not settle"
                }
            }
        }
    }

    @Test
    fun renderCoreSettingsPreviews() {
        assumeTrue(
            "Skipping UI previews; run with -PanyplayPreviews=true",
            System.getProperty("anyplay.previews") == "true",
        )

        renderPage("01_settings_dark", initial = null, includeDock = true)
        renderSettingsScrollStates()
        renderPage("01e_settings_squircle", initial = null, includeDock = true, badgeShape = "Squircle")
        renderPage("02_appearance_dark", initial = "Appearance")
        renderAppearanceFullAndCollapsed()
        renderPage("02b_appearance_dynamic", initial = "Appearance", themePreset = "Dynamic")
        renderPage("02c_appearance_catppuccin", initial = "Appearance", themePreset = "Catppuccin")
        renderPage("03_subtitles_dark", initial = "Subtitles")
        renderSubtitlesFull()
        renderPage("04_appearance_light", initial = "Appearance", mode = "Light")
        renderPage("05_appearance_amoled", initial = "Appearance", mode = "Dark", amoled = true)

        // Screen transitions dialog composited over Appearance
        renderDialogOverPage("06_screen_transitions_dialog_dark", themePreset = "Dynamic") { activity ->
            val styles = pageMotionStyles
            radioChoices(activity, "Screen transitions", styles.associateWith { it }, "Expressive Parallax") {}
        }
        renderDialogOverPage("06b_reset_confirm_dialog_dark", themePreset = "Dynamic") { activity ->
            libraryDialog(activity, "Reset Appearance?", "Restore this page’s defaults. Files, folder choices and playback history are kept.")
                .apply { confirm("Reset") { true } }.show()
        }
        renderDialogOverPage("06c_language_picker_dialog_dark", themePreset = "Dynamic") { activity ->
            languagePicker(activity, "Preferred subtitle languages", "eng") {}
        }
        renderDialogOverPage("06d_prompt_dialog_dark", themePreset = "Dynamic") { activity ->
            libraryDialog(activity, "Minimum duration")
                .prompt("30", "Save", true, "seconds", "0–86,400 seconds · 0 disables the minimum", { null }) {}
        }
        renderDialogOverPage("06e_screen_transitions_dialog_catppuccin", themePreset = "Catppuccin") { activity ->
            val styles = listOf("Slide", "Fade", "Off")
            radioChoices(activity, "Screen transitions", styles.associateWith { it }, "Slide") {}
        }
    }

    private fun libraryPreview(activity: Activity, palette: Appearance): View {
        val library = VideoLibrary(activity) {}
        val samples = listOf("Camera","Documentaries","Movies","Music videos","Travel","Tutorials")
            .flatMapIndexed { i, folder -> (1..i+2).map { n ->
                LibraryEntry(100L*i+n,"Clip $n.mp4","Movies/$folder",182000L*n,1000L,64000000L*n)
            } }
        library.javaClass.getDeclaredField("all").apply { isAccessible = true }.set(library,samples)
        library.javaClass.getDeclaredMethod("filter").apply { isAccessible = true }.invoke(library)
        return withDock(activity,palette,library)
    }

    private fun picker(activity: Activity) {
        activity.getSharedPreferences("colour-picker",0).edit().putString("recent",
            listOf(0xC098DE,0x86C6CA,0xE49891,0xF1CD94,0x7087BC).joinToString(",") { (it or Color.BLACK).toString() }
        ).commit()
        val palette = Appearance(activity)
        ColorPicker(activity,palette,palette.activeTheme.accent,"Accent color",palette.accentChoices).show {}
    }

    @Test
    fun emptySettingsSearchAndRoundedPress() {
        val activity = hostActivity()
        activity.getSharedPreferences("library",0).edit().putString("motion","Off").commit()
        activity.getSharedPreferences("settings-search",0).edit().putString("queries","audio").commit()
        val page = PreferencesPage(activity,Appearance(activity),null,{}, {})
        val viewport = android.widget.FrameLayout(activity)
        viewport.addView(page)
        activity.setContentView(viewport)
        fun layout(width: Int = 393, height: Int = 852) {
            page.layoutParams = android.widget.FrameLayout.LayoutParams(activity.px(width),activity.px(height))
            measureAndLayout(viewport,activity.px(393),activity.px(852))
            check(page.width == activity.px(width) && page.height == activity.px(height))
        }
        fun capture(name: String) {
            if (System.getProperty("anyplay.previews") == "true") {
                savePng(drawToBitmap(page,page.width,page.height),name)
            }
        }
        layout()
        val labels = arrayListOf<View>()
        page.findViewsWithText(labels,"Search settings",View.FIND_VIEWS_WITH_TEXT)
        val prompt = labels.first { it.isShown && it.isClickable }
        val overview = prompt.parent as LinearLayout
        val results = overview.getChildAt(overview.childCount - 1) as android.widget.FrameLayout
        val index = results.getChildAt(0) as LinearLayout
        val empty = results.getChildAt(1) as EmptyState
        val groups = (0 until index.childCount).map { index.getChildAt(it) }.filterIsInstance<SettingsGroup>()
        val group = groups.first { it.childCount >= 3 }
        for (i in 0 until group.childCount) {
            val row = group.getChildAt(i)
            row.isPressed = true
            val overlay = row.foreground.current as GradientDrawable
            check(overlay.cornerRadii!!.contentEquals((row.background as GradientDrawable).cornerRadii!!))
            if (i == 0) capture("15_settings_press")
            row.isPressed = false
        }
        prompt.performClick()
        layout()
        check(index.childCount == 0)
        capture("16_search_empty")
        layout(320,420)
        check(empty.bottom <= results.height)
        check(page.findFocus() is android.widget.EditText)
        capture("16b_search_compact")
        layout()
        val input = page.findFocus() as android.widget.EditText
        check(empty.isShown)
        input.setText("qqqqzzzz")
        layout()
        check(empty.isShown && index.childCount == 0)
        capture("17_search_missing")
        input.setText("audio")
        layout()
        check(index.childCount > 0 && !empty.isShown)
        capture("18_search_results")
        input.setText("a")
        layout()
        val scroll = overview.parent as android.widget.ScrollView
        scroll.scrollTo(0,activity.px(250))
        check(scroll.scrollY > activity.px(100))
        val pinned = input.parent.parent as View
        val position = IntArray(2)
        pinned.getLocationInWindow(position)
        val pinnedTop = position[1]
        scroll.scrollBy(0,activity.px(20))
        pinned.getLocationInWindow(position)
        check(position[1] == pinnedTop && pinnedTop >= 0)
        capture("19_search_pinned")
        input.setText("   ")
        check(index.childCount == 0)
        input.text.clear()
        check(index.childCount == 0)
        check(empty.isShown && scroll.scrollY == 0)
        page.up()
        check(!empty.isShown && index.childCount > 0)
    }

    @Test
    fun renderMotionFrames() {
        assumeTrue(System.getProperty("anyplay.previews") == "true")
        val host = hostActivity(themePreset = "Catppuccin")
        val palette = Appearance(host)
        val width = host.px(393)
        val height = host.px(852)
        val bitmap = Bitmap.createBitmap(394,854,Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap).apply { scale(394f/width,854f/height) }
        fun frames(name: String, clock: android.animation.ValueAnimator?, first: View, second: View? = null) {
            for (i in 0..16) {
                if (clock != null) clock.currentPlayTime = minOf(clock.duration,i*20L)
                canvas.drawColor(palette.settingsBackground())
                first.draw(canvas)
                second?.draw(canvas)
                savePng(bitmap,"motion_${name}_${i.toString().padStart(2,'0')}")
            }
            clock?.end()
        }
        for ((n,style) in pageMotionStyles.withIndex()) {
            host.getSharedPreferences("library",0).edit().putString("motion",style).commit()
            val page = PreferencesPage(host,palette,null,{}, {})
            host.setContentView(page)
            repeat(2) { measureAndLayout(page,width,height) }
            val labels = arrayListOf<View>()
            page.findViewsWithText(labels,"Subtitles",View.FIND_VIEWS_WITH_TEXT)
            val row = labels.first { it is TextView && it.text.startsWith("Subtitles") }.parent as View
            check(row.performClick() && page.page == "Subtitles")
            fun capturePage(tag: String) {
                val clock = page.getTag(R.id.page_motion) as? android.animation.ValueAnimator
                check((clock == null) == (style == OFF)) { "$tag $style on ${page.width} page ${page.page} ${host.motionStyle()}" }
                clock?.pause()
                repeat(2) { measureAndLayout(page,width,height) }
                frames(tag,clock,page)
                check(page.getTag(R.id.page_motion) == null)
            }
            capturePage("in$n")
            page.up()
            capturePage("out$n")
            val home = libraryPreview(host,palette)
            host.setContentView(home)
            measureAndLayout(home,width,height)
            val dialog = SortViewSheet(host,LibraryView()) {}
            dialog.show()
            val decor = dialog.window!!.decorView
            decor.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
            decor.layout(0,0,width,height)
            val motion = AnyplayBottomSheet::class.java.getDeclaredField("motion").apply { isAccessible = true }.get(dialog)
            val clock = BottomSheetMotion::class.java.getDeclaredField("animator").apply { isAccessible = true }
                .get(motion) as? android.animation.ValueAnimator
            check((clock == null) == (style == OFF))
            frames("sheet$n",clock,home,decor)
            dialog.dismiss()
        }
    }

    @Test
    fun renderThemePreviews() {
        assumeTrue(System.getProperty("anyplay.previews") == "true")
        renderDialogOverPage("13_text_size","Monochrome") { activity ->
            libraryDialog(activity,"Text size").prompt("92","Apply",true,"%","25–300",{ null }) {}
        }
        renderDialogOverPage("07_picker","Catppuccin",openDialog = ::picker)
        renderDialogOverPage("08_sort","Catppuccin",home = true,full = true) {
            SortViewSheet(it,LibraryView()) {}.show()
        }
        renderDialogOverPage("14_sort_amoled","Monochrome",amoled = true,home = true,full = true) {
            SortViewSheet(it,LibraryView()) {}.show()
        }
        renderDialogOverPage("09_light","Nord",mode = "Light",home = true,full = true) {
            SortViewSheet(it,LibraryView()) {}.show()
        }
    }

    @Test
    @Config(sdk = [35], qualifiers = "w852dp-h393dp-land-xxhdpi")
    fun renderLandscapePreviews() {
        assumeTrue(System.getProperty("anyplay.previews") == "true")
        renderDialogOverPage("10_picker_wide","Nord",mode = "Light",openDialog = ::picker)
        renderDialogOverPage("12_subtitles","Catppuccin",full = true) { activity ->
            dev.anyplay.webview.player.PlayerChoices(activity,"Subtitles").apply {
                connectedTabs(listOf("Tracks","Appearance")) { page ->
                    if (page == 1) SubtitleControls(activity,palette,rows,SubtitleSettings(activity),{},{}).appearance(true)
                }
                (pinned.getChildAt(0) as android.view.ViewGroup).getChildAt(2).performClick()
                show()
            }
        }
        for (mode in listOf("Light","Dark")) {
            renderDialogOverPage("11_player_$mode","Nord",mode = mode,full = true) { activity ->
                dev.anyplay.webview.player.PlayerChoices(activity,"Select decoders").apply {
                    connectedTabs(listOf("Video","Audio")) {
                        options(listOf("HW+","HW","Auto","SW"),0,listOf("Direct hardware decoding",
                            "Hardware decoding with frame copying","Automatic hardware or software decoding",
                            "FFmpeg software decoding")) {}
                    }
                    show()
                }
            }
        }
    }

    @Test fun languageTextAndCheckboxesStayInSync() {
        val activity = hostActivity()
        languagePicker(activity, "Preferred audio languages", "") {}
        val dialog = ShadowDialog.getLatestDialog()
        val root = dialog.window!!.decorView
        val input = checkNotNull(findFirstEditText(root))
        fun findList(view: View): android.widget.ListView? {
            if (view is android.widget.ListView) return view
            if (view is android.view.ViewGroup)
                for (i in 0 until view.childCount) findList(view.getChildAt(i))?.let { return it }
            return null
        }
        val list = checkNotNull(findList(root))
        fun row(code: String): LinearLayout {
            val adapter = list.adapter
            val index = (0 until adapter.count).first { (adapter.getItem(it) as LanguageOption).code == code }
            return adapter.getView(index, null, list) as LinearLayout
        }
        input.setText("eng,tel")
        check((row("tel").getChildAt(0) as android.widget.CheckBox).isChecked)
        row("jpn").performClick()
        check(input.text.toString() == "eng,tel,jpn")
        row("tel").performClick()
        check(input.text.toString() == "eng,jpn")
        input.text.clear()
        check(!(row("eng").getChildAt(0) as android.widget.CheckBox).isChecked)
        dialog.dismiss()
    }

    @Test
    fun renderNightly69PopoverPreviews() {
        assumeTrue(System.getProperty("anyplay.previews") == "true")

        renderDialogOverPage("69_lang_picker_empty", "Default", mode = "Dark") { activity ->
            languagePicker(activity, "Preferred subtitle languages", "") {}
        }

        renderDialogOverPage("69_lang_picker_selected", "Default", mode = "Dark") { activity ->
            languagePicker(activity, "Preferred subtitle languages", "") {}
            val input = checkNotNull(findFirstEditText(ShadowDialog.getLatestDialog().window!!.decorView))
            input.setText("eng,tel,jpn")
            input.setSelection(input.text.length)
        }

        renderDialogOverPage("69_lang_picker_filtering", "Default", mode = "Dark") { activity ->
            languagePicker(activity, "Preferred audio languages", "eng") {}
            val dialog = ShadowDialog.getLatestDialog()
            val edit = dialog?.window?.decorView?.let { findFirstEditText(it) }
            edit?.setText("eng,jap")
            edit?.setSelection(edit.text.length)
            ShadowLooper.idleMainLooper()
        }

        renderDialogOverPage("69_lang_picker_invalid", "Default", mode = "Dark") { activity ->
            languagePicker(activity, "Preferred subtitle languages", "eng") {}
            val dialog = ShadowDialog.getLatestDialog()
            val edit = dialog?.window?.decorView?.let { findFirstEditText(it) }
            edit?.setText("eng,yue,japp,")
            edit?.setSelection(edit.text.length)
            ShadowLooper.idleMainLooper()
        }

        renderDialogOverPage("69_font_picker", "Default", mode = "Dark") { activity ->
            val settings = SubtitleSettings(activity)
            settings.prefs.edit().putString("family", "Inter SemiBold").putBoolean("customFont", true).commit()
            libraryDialog(activity, "Subtitle font").apply {
                choiceRow("Built-in", selected = false) {}
                choiceRow("Inter SemiBold", selected = true) {}
                divider()
                row("Import TTF or OTF", R.drawable.ic_material_folder_open) {}
                cancelAction()
            }.show()
        }

        renderDialogOverPage("69_presets_picker", "Default", mode = "Dark") { activity ->
            libraryDialog(activity, "Apply preset", "Replaces your current appearance settings").apply {
                choiceRow("Default", selected = false) {}
                choiceRow("Cinema", selected = true) {}
                choiceRow("High contrast", selected = false) {}
                divider()
                row("Save current as Custom", R.drawable.lib_edit) {}
                cancelAction()
            }.show()
        }

        renderDialogOverPage("69_delay_prompt", "Default", mode = "Dark") { activity ->
            libraryDialog(activity, "Text size").prompt(
                "110", "Apply", numeric = true, suffix = "%",
                helper = "Allowed range: 25–300 %", label = "Value (%)",
                validate = { n -> if (n.toIntOrNull() in 25..300) null else "Choose an allowed value" },
            ) {}
        }

        // Light mode check for language picker
        renderDialogOverPage("69_lang_picker_light", "Nord", mode = "Light") { activity ->
            languagePicker(activity, "Preferred subtitle languages", "tel,eng") {}
        }

        // Full Advanced page preview (spacing, folder links, aligned New script | Import file)
        renderPage("69_advanced_page", "Advanced", mode = "Dark", heightDp = 960)

        // Redesigned Connections tab + Pair mode picker + Paired clients screen
        val sampleClients = listOf(
            dev.anyplay.webview.auth.PairedClient("anyplay", "Anyplay CLI", dev.anyplay.webview.auth.PlayerClients.SCOPE_FULL),
            dev.anyplay.webview.auth.PairedClient("a1b2c3d4e5f6", "Manga CLI", dev.anyplay.webview.auth.PlayerClients.SCOPE_WEBVIEW),
            dev.anyplay.webview.auth.PairedClient("9f8e7d6c5b4a", "Desk Remote", dev.anyplay.webview.auth.PlayerClients.SCOPE_PLAYER),
        )
        val sampleState = ConnectionsState(
            running = true,
            statusText = "Listening on 127.0.0.1:18765",
            ownerSummary = "Anyplay CLI · Controlling player",
            activePlayerOwnerId = "anyplay",
            pairingCode = "482910347721",
            pairingScope = dev.anyplay.webview.auth.PlayerClients.SCOPE_FULL,
            pairingSecondsLeft = 114,
            clients = sampleClients,
            autoStartServer = false,
        )
        run {
            val activity = hostActivity(mode = "Dark")
            val palette = Appearance(activity)
            val page = ConnectionsPage(activity, palette, {}, {}, {}, {}, {}, {}, {}, {}, {})
            page.render(sampleState)
            val root = withDock(activity, palette, page)
            activity.setContentView(root)
            val d = activity.resources.displayMetrics.density
            measureAndLayout(root, (393 * d).toInt(), (852 * d).toInt())
            savePng(drawToBitmap(root, (393 * d).toInt(), (852 * d).toInt()), "69_connections_main")

            page.showClients(true)
            measureAndLayout(root, (393 * d).toInt(), (852 * d).toInt())
            savePng(drawToBitmap(root, (393 * d).toInt(), (852 * d).toInt()), "69_connections_clients")
        }
        renderDialogOverPage("69_connections_mode_picker", "Default", mode = "Dark") { activity ->
            val palette = Appearance(activity)
            val page = ConnectionsPage(activity, palette, {}, {}, {}, {}, {}, {}, {}, {}, {})
            page.showPairingModePicker()
        }
        renderDialogOverPage("69_pairing_code_dialog", "Default", mode = "Dark") { activity ->
            val palette = Appearance(activity)
            val page = ConnectionsPage(activity, palette, {}, {}, {}, {}, {}, {}, {}, {}, {})
            page.showPairingCodeDialog(sampleState)
        }
        renderDialogOverPage("69_network_stream_dialog", "Default", mode = "Dark") { activity ->
            val prefs = activity.getSharedPreferences("network_streams", Activity.MODE_PRIVATE)
            saveRecentStreamUrl(prefs, "https://cdn.example.com/anime/ep-12.m3u8")
            saveRecentStreamUrl(prefs, "https://archive.example.org/movies/sample.mp4")
            openNetworkStreamDialog(activity) { _, _, _ -> }
        }
        renderDialogOverPage("69_player_portrait_sheet_min", "Default", mode = "Dark", full = true) { activity ->
            val panel = dev.anyplay.webview.player.PlayerChoices(activity, "Select decoders")
            panel.connectedTabs(listOf("Video", "Audio")) { tab ->
                if (tab == 1) panel.options(listOf("SW · FFmpeg"), 0, listOf("aac")) {}
                else panel.options(
                    listOf("HW+", "HW", "Auto", "SW"), 0,
                    listOf("Direct hardware decoding", "Hardware decoding with frame copying",
                        "Automatic hardware or software decoding", "FFmpeg software decoding"),
                ) {}
            }
            panel.show()
        }
        renderDialogOverPage("69_player_subs_icons", "Default", mode = "Dark", full = true) { activity ->
            val panel = dev.anyplay.webview.player.PlayerChoices(activity, "Subtitles")
            fun cmd(res: Int, label: String) = android.widget.ImageButton(activity).apply {
                setImageResource(res)
                setColorFilter(panel.ink)
                scaleType = ImageView.ScaleType.FIT_CENTER
                val pad = activity.px(12)
                setPadding(pad, pad, pad, pad)
                contentDescription = label
                background = null
                panel.header.addView(this, LinearLayout.LayoutParams(activity.px(48), activity.px(48)))
            }
            val undo = cmd(R.drawable.ic_material_round_undo, "Undo")
            val redo = cmd(R.drawable.ic_material_round_redo, "Redo").apply { alpha = 0.35f }
            panel.connectedTabs(listOf("Tracks", "Appearance")) { tab ->
                undo.visibility = if (tab == 1) View.VISIBLE else View.GONE
                redo.visibility = undo.visibility
                if (tab == 1) {
                    panel.options(listOf("Default", "Cinema", "High contrast"), 0, closeOnPick = false) {}
                }
            }
            // Preview the Appearance tab directly so Undo/Redo match real app visibility.
            val tabRow = panel.pinned.getChildAt(0) as? LinearLayout
            tabRow?.getChildAt(2)?.performClick()
            panel.show()
        }
        renderDialogOverPage("69_sort_view_sheet", "Default", mode = "Dark", home = true, fullWidth = true) { activity ->
            SortViewSheet(activity, LibraryView()) {}.show()
        }
        renderDialogOverPage("69_sort_view_light", "Default", mode = "Light", home = true, fullWidth = true) { activity ->
            SortViewSheet(activity, LibraryView()) {}.show()
        }
        renderDialogOverPage("69_sort_view_nord_light", "Nord", mode = "Light", home = true, fullWidth = true) { activity ->
            SortViewSheet(activity, LibraryView()) {}.show()
        }
        renderDialogOverPage("69_sort_view_catppuccin_dark", "Catppuccin", mode = "Dark", home = true, fullWidth = true) { activity ->
            SortViewSheet(activity, LibraryView()) {}.show()
        }
        renderDialogOverPage("69_sort_view_amoled", "Default", mode = "Dark", amoled = true, home = true, fullWidth = true) { activity ->
            SortViewSheet(activity, LibraryView()) {}.show()
        }
        renderDialogOverPage("69_player_subs_tracks_reordered", "Default", mode = "Dark", full = true) { activity ->
            val panel = dev.anyplay.webview.player.PlayerChoices(activity, "Subtitles")
            panel.connectedTabs(listOf("Tracks", "Appearance")) { tab ->
                if (tab == 0) {
                    panel.options(listOf("Subtitle Track #1", "Disable"), 0, closeOnPick = false) {}
                    panel.action("Open local subtitle") {}
                    panel.rows.addView(View(activity), LinearLayout.LayoutParams(-1, activity.px(10)))
                    panel.adjustment(TrackAdjustment.SIZE,116.0) {}
                    panel.adjustment(TrackAdjustment.DELAY,0.1) {}
                    panel.adjustment(TrackAdjustment.SPEED,1.0) {}
                }
            }
            panel.show()
        }
        run {
            val activity = hostActivity(mode = "Dark")
            val frame = android.widget.FrameLayout(activity).apply {
                addView(ImageView(activity).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    setImageResource(R.drawable.scene_1464822759023)
                }, android.widget.FrameLayout.LayoutParams(-1, -1))
                val chrome = dev.anyplay.webview.player.PlayerChrome(activity).apply {
                    heading.text = "Doreamon_movie_steel_troops_ending_song.mp4"
                    showTime("01:24","03:44")
                    showSpeed(1.0)
                    timelineClock.sample(84.0, 224.0, 0.0, 0L)
                    timeline.progress = 375_000
                    update(true)
                }
                addView(chrome, android.widget.FrameLayout.LayoutParams(-1, -1))
            }
            val d = activity.resources.displayMetrics.density
            val lw = (851 * d).toInt()
            val lh = (393 * d).toInt()
            measureAndLayout(frame, lw, lh)
            savePng(drawToBitmap(frame, lw, lh), "69_player_chrome_landscape")
        }
        run {
            val activity = hostActivity(mode = "Dark")
            activity.getSharedPreferences("library", 0).edit().putString("motion", "Off").commit()
            val palette = Appearance(activity)
            val d = activity.resources.displayMetrics.density
            val pw = (393 * d).toInt()
            val ph = (390 * d).toInt()
            val holder = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(palette.settingsBackground())
                setPadding(activity.px(16), activity.px(24), activity.px(16), activity.px(24))
                clipChildren = false
                clipToPadding = false
            }
            fun caption(text: String, top: Int = 28) = TextView(activity).apply {
                this.text = text
                textSize = 12f
                setTextColor(palette.color(R.color.text_secondary))
                setPadding(activity.px(16), activity.px(top), activity.px(16), activity.px(6))
            }
            val idle = settingsSlider(activity, palette, "Text size", 25..300, 160, "%") {}
            val pressed = settingsSlider(activity, palette, "Opacity", 25..300, 160, "%") {}
            val edge = settingsSlider(activity, palette, "Max edge", 25..300, 300, "%") {}
            holder.addView(caption("Enabled", 6))
            holder.addView(idle, LinearLayout.LayoutParams(-1, -2))
            holder.addView(caption("Pressed (teardrop from thumb)", 28))
            holder.addView(pressed, LinearLayout.LayoutParams(-1, -2))
            holder.addView(caption("Pressed at max edge", 34))
            holder.addView(edge, LinearLayout.LayoutParams(-1, -2))
            activity.setContentView(holder, android.widget.FrameLayout.LayoutParams(pw, ph))
            val decor = activity.window.decorView
            val fh = (851 * d).toInt()
            measureAndLayout(decor, pw, fh)
            fun findSeek(v: View): android.widget.SeekBar? =
                if (v is android.widget.SeekBar) v
                else if (v is android.view.ViewGroup) (0 until v.childCount).firstNotNullOfOrNull { findSeek(v.getChildAt(it)) }
                else null
            listOf(pressed, edge).forEach { row ->
                findSeek(row)?.let { s ->
                    s.isPressed = true
                    s.invalidate()
                    s.javaClass.getDeclaredMethod("showTip").apply { isAccessible = true }.invoke(s)
                }
            }
            ShadowLooper.idleMainLooper()
            val full = drawToBitmap(decor, pw, fh)
            val cropped = Bitmap.createBitmap(full, 0, 0, pw, minOf(ph, full.height))
            savePng(cropped, "69_slider_bubble_preview")
        }
        run {
            val controller = Robolectric.buildActivity(ConfigEditorActivity::class.java)
            val editor = controller.get()
            editor.resources.configuration.uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES
            editor.getSharedPreferences("library", 0).edit().putString("theme", "Dark").putString("motion", "Off").commit()
            controller.setup()
            ShadowLooper.idleMainLooper()
            Thread.sleep(200)
            ShadowLooper.idleMainLooper()
            val decor = editor.window.decorView
            val d = editor.resources.displayMetrics.density
            measureAndLayout(decor, (393 * d).toInt(), (852 * d).toInt())
            savePng(drawToBitmap(decor, (393 * d).toInt(), (852 * d).toInt()), "69_lua_editor_preview")
        }
    }

    private fun findFirstEditText(view: View): android.widget.EditText? {
        if (view is android.widget.EditText) return view
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) {
                findFirstEditText(view.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    private fun renderDialogOverPage(name: String, themePreset: String = "Default",
                                     mode: String = "Dark", amoled: Boolean = false, home: Boolean = false, full: Boolean = false,
                                     fullWidth: Boolean = full,
                                     openDialog: (Activity) -> Unit) {
        val activity = hostActivity(mode = mode,amoled = amoled,themePreset = themePreset)
        activity.getSharedPreferences("library",0).edit().putString("motion","Off").commit()
        val palette = Appearance(activity)
        val bgView = when {
            home -> libraryPreview(activity,palette)
            full -> ImageView(activity).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setImageResource(R.drawable.scene_1464822759023)
            }
            else -> PreferencesPage(activity, palette, if(name=="71_order") "Player Layout" else "Appearance", {}, {})
        }
        activity.setContentView(bgView)
        val density = activity.resources.displayMetrics.density
        val widthPx = (activity.resources.configuration.screenWidthDp * density).toInt()
        val heightPx = (activity.resources.configuration.screenHeightDp * density).toInt()
        measureAndLayout(bgView, widthPx, heightPx)
        val base = drawToBitmap(bgView, widthPx, heightPx)

        if (home) savePng(base,name+"_home")
        openDialog(activity)
        ShadowLooper.idleMainLooper()
        val dialog = ShadowDialog.getLatestDialog()
        if (dialog?.window != null) {
            val window = dialog.window!!
            val decor = window.decorView
            val dialogWidth = if (fullWidth) widthPx else window.attributes.width.takeIf { it > 0 }
                ?: minOf(activity.px(420), widthPx - activity.px(48))
            decor.measure(
                View.MeasureSpec.makeMeasureSpec(dialogWidth, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(heightPx, if (fullWidth) View.MeasureSpec.EXACTLY else View.MeasureSpec.AT_MOST),
            )
            decor.layout(0, 0, decor.measuredWidth, decor.measuredHeight)
            ShadowLooper.idleMainLooper()
            val canvas = Canvas(base)
            if (!fullWidth) canvas.drawColor(Color.argb(153, 0, 0, 0)) // 60% dim
            val left = (widthPx - decor.width) / 2f
            val top = if (fullWidth) (heightPx - decor.height).toFloat() else (heightPx - decor.height) / 2f
            canvas.save()
            canvas.translate(left, top)
            decor.draw(canvas)
            canvas.restore()
            dialog.dismiss()
        }
        savePng(base, name)
    }

    @Test fun nightly70Previews() {
        assumeTrue(System.getProperty("anyplay.previews") == "true")
        renderPage("70_library","Media & Library")
        val libraryHost = hostActivity()
        val libraryPage = PreferencesPage(libraryHost,Appearance(libraryHost),"Media & Library",{}, {})
        libraryHost.setContentView(libraryPage)
        val w = libraryHost.px(393)
        val h = libraryHost.px(852)
        repeat(2) { measureAndLayout(libraryPage,w,h) }
        findFirstScrollView(libraryPage)!!.scrollTo(0,libraryHost.px(334))
        ShadowLooper.idleMainLooper()
        savePng(drawToBitmap(libraryPage,w,h),"70_filters")
        val folders=listOf("Internal storage/Movies/Anime","Internal storage/Camera","Internal storage/Documents",
            "Internal storage/Downloads/Anime","Internal storage/Downloads/Tutorials",
            "Internal storage/Downloads/Movies","Internal storage/Pictures/Travel","Internal storage/Videos",
            "SD card/Media","Termux/home/Videos")
        val prefs=libraryHost.getSharedPreferences("library",0)
        prefs.edit().putString("motion","Off").putStringSet("excluded",setOf(
            "Internal storage/Movies","Internal storage/Downloads/Tutorials","Internal storage/Downloads/Anime"))
            .putStringSet("included",setOf("Internal storage/Camera","Internal storage/Videos")).apply()
        val termux = "content://com.termux.documents/tree/%2Fhome%2FVideos"
        val sd = "content://com.android.externalstorage.documents/tree/ABCD-1234%3AMovies%2FAnime"
        libraryHost.getSharedPreferences("video-sources",0).edit().putStringSet("roots",setOf(termux,sd))
            .putString(termux,"24 videos").putString(sd,"136 videos").apply()
        fun editor(route:String,file:String,width:Int=393,height:Int=852,light:Boolean=false) {
            val activity=hostActivity(themePreset="Nord",mode=if(light) "Light" else "Dark")
            val page=PreferencesPage(activity,Appearance(activity),if(route=="create") "Appearance" else "Media & Library",{}, {})
            val nested=file=="pick_expanded"
            page.folderChoices={ if(nested) listOf("Internal storage/Download/Clips","Internal storage/Movies/Gemini",
                "Internal storage/Telegram/Video","Internal storage/Videos","Internal storage/WhatsApp/Media/WhatsApp Video/Sent",
                "Internal storage/WhatsApp/Media/WhatsApp Video Notes","SD card/Movies/Trailers") else folders }
            activity.setContentView(page)
            page.openEditor(route,android.os.Bundle().apply {
                if(file.startsWith("pick")) {
                    putBoolean("selecting",true)
                    putBundle("selection",android.os.Bundle().apply {
                        putStringArrayList("expanded",if(nested) arrayListOf("Internal storage/Movies",
                            "Internal storage/WhatsApp","Internal storage/WhatsApp/Media") else arrayListOf("Internal storage/Downloads"))
                        if(!nested && file!="pick_empty") putStringArrayList("chosen",arrayListOf("Internal storage/Camera","Internal storage/Downloads/Movies"))
                    })
                }
                putString("name","Midnight")
                putBoolean("previewLight",light)
            })
            repeat(2) { measureAndLayout(page,activity.px(width),activity.px(height)) }
            savePng(drawToBitmap(page,page.width,page.height),"70_"+file)
        }
        editor("excluded","folders")
        editor("included","included",light=true)
        editor("sources","sources")
        editor("create","editor")
        editor("create","editor_light",light=true)
        editor("excluded","narrow",320,630)
        editor("create","editor_compact",320,630)
        prefs.edit().remove("included").remove("excluded").apply()
        editor("excluded","empty")
        editor("excluded","pick")
        editor("excluded","pick_expanded")
        editor("included","pick_empty",light=true)
        editor("excluded","pick_landscape",720,320)
        editor("included","compact_empty",320,600)
        val host = hostActivity()
        val saved = Appearance(host).activeTheme.copy(id="custom:lagoon",label="Lagoon",
            darkBg=0xff122126.toInt(),darkCard=0xff0a171b.toInt(),darkControl=0xff23393e.toInt(),
            darkSearch=0xff1a3035.toInt(),accent=0xff82dacc.toInt())
        CustomThemes(host).save(saved)
        renderPage("70_saved","Appearance",themePreset=saved.id)
        host.getSharedPreferences("video-sources",0).edit().clear().apply()
        host.getSharedPreferences("library",0).edit().remove("excluded").apply()
        renderDialogOverPage("70_sort",saved.id,home=true,full=true) {
            SortViewSheet(it,LibraryView()) {}.show()
        }
    }

    private fun trackPreview(name:String,audio:Boolean) {
        renderDialogOverPage("70_"+name,themePreset="Nord",full=true) { host ->
            dev.anyplay.webview.player.PlayerChoices(host,if(audio) "Select audio track" else "Subtitles").apply {
                fun tracks() {
                    options(listOf(if(audio) "English · Stereo" else "English","Disable"),0,closeOnPick=audio) {}
                    action(if(audio) "Open local audio" else "Open local subtitle") {}
                    if(!audio) adjustment(TrackAdjustment.SIZE,116.0) {}
                    adjustment(TrackAdjustment.DELAY,if(audio) -1.2 else 0.3) {}
                    if(!audio) adjustment(TrackAdjustment.SPEED,1.0) {}
                }
                if(audio) tracks() else connectedTabs(listOf("Tracks","Appearance")) { tracks() }
                show()
            }
        }
    }

    @Test @Config(qualifiers="w851dp-h393dp-land-440dpi")
    fun nightly70PlayerLandscape() {
        assumeTrue(System.getProperty("anyplay.previews")=="true")
        trackPreview("subs_side",false)
        trackPreview("audio_side",true)
        val host=hostActivity()
        val zoom=dev.anyplay.webview.player.VideoZoom(1.45)
        val frame=android.widget.FrameLayout(host).apply {
            addView(ImageView(host).apply {
                scaleType=ImageView.ScaleType.CENTER_CROP
                setImageResource(R.drawable.scene_1464822759023)
                scaleX=zoom.factor.toFloat()
                scaleY=scaleX
            },android.widget.FrameLayout.LayoutParams(-1,-1))
            addView(dev.anyplay.webview.player.PlayerFeedback(dev.anyplay.webview.player.PlayerChrome(host)).apply {
                message(zoom.message,0)
            },android.widget.FrameLayout.LayoutParams(-1,-1))
        }
        measureAndLayout(frame,host.px(851),host.px(393))
        savePng(drawToBitmap(frame,frame.width,frame.height),"70_zoom")
    }

    @Test fun nightly70PlayerPortrait() {
        assumeTrue(System.getProperty("anyplay.previews")=="true")
        trackPreview("subs_bottom",false)
        trackPreview("audio_bottom",true)
    }

    @Test @Config(qualifiers = "w360dp-h780dp-port-xxhdpi")
    fun captionSizePreviews() = checkCaptionPreview(false)

    @Test @Config(qualifiers = "w780dp-h360dp-land-xxhdpi")
    fun captionSizeLandscape() = checkCaptionPreview(true)

    private fun checkCaptionPreview(landscape: Boolean) {
        assumeTrue(System.getProperty("anyplay.previews") == "true")
        val host = hostActivity()
        val settings = SubtitleSettings(host)
        val preview = subtitlePreview(host, settings)
        val w = if (landscape) 2340 else 1080
        val h = if (landscape) 1080 else 2340
        val cardWidth = w - host.px(32)
        val cardHeight = host.px((host.resources.configuration.screenHeightDp / 5).coerceIn(64, 152))
        measureAndLayout(host.window.decorView, w, h)
        // Distinguish the glyphs from highlights in the wider scene.
        if (landscape) settings.prefs.edit().putInt(CaptionColor.Text.name, Color.MAGENTA).commit()
        for (percent in listOf(100, 150, 200, 300)) {
            settings.prefs.edit().putString("sample", "HAMBURG")
                .putInt(CaptionNumber.Size.name, percent).commit()
            measureAndLayout(preview, cardWidth, cardHeight)
            val frame = drawToBitmap(preview, cardWidth, cardHeight)
            savePng(frame, if (landscape) "caption_land_$percent" else "caption_$percent")
            // mpv with the bundled font renders HAMBURG 211px wide at 100% on a 1080px short edge.
            val ink = (cardWidth / 2 - 400 until cardWidth / 2 + 400).filter { x ->
                (if (landscape) 0 until cardHeight else 225 until 430).any { y ->
                    val pixel = frame.getPixel(x, y)
                    if (landscape) Color.red(pixel) > 212 && Color.blue(pixel) > 212 && Color.green(pixel) < 40
                    else minOf(Color.red(pixel), Color.green(pixel), Color.blue(pixel)) > 212
                }
            }
            val actual = ink.last() - ink.first() + 1
            val expected = 211 * percent / 100
            check(kotlin.math.abs(actual - expected) <= expected * .04) { "Caption at $percent% is $actual px" }
        }
    }

    @Test fun nightly79Player() {
        assumeTrue(System.getProperty("anyplay.previews")=="true")
        val host = hostActivity(themePreset="Nord")
        val frame = android.widget.FrameLayout(host)
        frame.addView(ImageView(host).apply {
            scaleType=ImageView.ScaleType.CENTER_CROP
            setImageResource(R.drawable.scene_1464822759023)
        })
        val chrome = PlayerChrome(host).apply {
            configure(true,true,true,false)
            showTitle("Bleach · EP 1",MenuItems(listOf("EP 1"),0,titles=listOf("The Day I Became a Shinigami")))
            rotationMode(RotationMode.MATCH)
            showSpeed(1.0)
            showQuality("1080p")
            decoder.text = "HW+"
            showTime("02:44","24:17")
            setChapterMarks(listOf(.06f,.13f,.94f),true)
            timelineClock.sample(164.0,1457.0,0.0,0L)
            timeline.progress=112560
            update(true)
            showSkip("Skip opening",true)
        }
        frame.addView(chrome)
        frame.addView(chrome.skip)
        for ((w,h) in listOf(851 to 393,393 to 851,320 to 640)) {
            val width=host.px(w)
            val height=host.px(h)
            repeat(2) { measureAndLayout(frame,width,height) }
            check(chrome.skip.right < width)
            check(chrome.options.right <= (chrome.options.parent as View).width)
            savePng(drawToBitmap(frame,width,height),"79_${w}")
            if (w==851) {
                chrome.visibility=View.INVISIBLE
                savePng(drawToBitmap(frame,width,height),"79_hint")
                chrome.visibility=View.VISIBLE
            }
        }
    }

    @Test @org.robolectric.annotation.Config(qualifiers="w851dp-h393dp-land-xxhdpi")
    fun nightly80Menus() {
        assumeTrue(System.getProperty("anyplay.previews")=="true")
        renderDialogOverPage("80_quality","Nord",full=true) { host ->
            val menu = MenuItems(listOf("Vidstream-2","HD-2","Vidstream-1").flatMap { source ->
                listOf("1080p","720p","360p","Auto").map { "[Softsub] $source ($it) HLS" }
            } + "[Dub] Vidstream-2 (1080p) HLS",0,details=listOf("1920×1080 · 5.50 Mbps","1280×720 · 2.80 Mbps","640×360 · 800 kbps"))
            PlayerChoices(host,"Qualities").apply {
                qualities(menu.groups(emptyList(),null,1080)) {}
                show()
            }
        }
        renderDialogOverPage("80_multiple","Nord",full=true) { host ->
            val menu = MenuItems(listOf("Vidstream-2","HD-2","Vidstream-1").flatMap { source ->
                listOf("1080p","720p","Auto").map { "[Softsub] $source ($it) HLS" }
            },0)
            PlayerChoices(host,"Qualities").apply {
                qualities(menu.groups(emptyList(),null,1080)) {}
                if (rows.getChildAt(3).visibility == View.GONE) rows.getChildAt(2).performClick()
                show()
            }
        }
        renderDialogOverPage("80_tracks","Nord",full=true) { host ->
            PlayerChoices(host,"Subtitles").apply {
                connectedTabs(listOf("Tracks","Appearance")) {
                    options(listOf("English","Disable"),0,closeOnPick=false) {}
                    action("Open local subtitle") {}
                    adjustment(TrackAdjustment.SIZE,116.0) {}
                    adjustment(TrackAdjustment.DELAY,0.1) {}
                    adjustment(TrackAdjustment.SPEED,1.0) {}
                }
                show()
            }
        }
        renderDialogOverPage("80_overflow","Nord",full=true) { host ->
            PlayerChoices(host,"Player options").apply {
                playerOptions(true,false,listOf(PlayerTool.SHUFFLE,PlayerTool.REPEAT,PlayerTool.CHAPTERS),{},{},{}) { emptyList() }
                show()
            }
        }
        renderDialogOverPage("80_info","Nord",full=true) { host ->
            PlayerChoices(host,"Playback information").apply {
                val sample = StreamStats(org.json.JSONObject().put("width",1920).put("height",1080)
                    .put("format","hls").put("decoder","HW+").put("cache_bytes",19700000)
                    .put("avsync",0.01).put("audio_delay",0).put("sub_delay",0).put("sub_speed",1))
                playerOptions(true,false,emptyList(),{},{},{}) { sample.rows("[Softsub] Vidstream-2 HLS","Direct",28.0) }
                (rows.getChildAt(rows.childCount - 1) as LinearLayout).getChildAt(2).performClick()
                show()
            }
        }
        renderDialogOverPage("80_rotation","Nord",full=true) { host ->
            PlayerChoices(host,"Rotation for this session").apply {
                options(RotationMode.values().map { it.label },0) {}
                show()
            }
        }
        renderDialogOverPage("80_options","Nord",full=true) { host ->
            PlayerChoices(host,"Player options").apply {
                playerOptions(true,false,emptyList(),{},{},{}) { emptyList() }
                val original = rows.getChildAt(rows.childCount - 1) as LinearLayout
                original.getChildAt(2).performClick()
                check(header.childCount == 2)
                header.getChildAt(0).performClick()
                check(header.childCount == 1 && rows.getChildAt(rows.childCount - 1) === original)
                show()
            }
        }
    }

    @Test fun nightly71PlayerPreviews() {
        assumeTrue(System.getProperty("anyplay.previews")=="true")
        fun render(name:String,w:Int,h:Int,style:String="Above timeline") {
            val host=hostActivity(themePreset="Nord")
            host.getSharedPreferences("library",0).edit().putString("timestampPosition",style).apply()
            val width=host.px(w)
            val height=host.px(h)
            val chrome=dev.anyplay.webview.player.PlayerChrome(host).apply {
                heading.text="Mountain walk.mp4"
                showSpeed(1.0)
                showTime("01:24","03:44")
                timelineClock.sample(84.0,224.0,0.0,0L)
                timeline.progress=375_000
                update(true)
            }
            val frame=android.widget.FrameLayout(host)
            frame.addView(ImageView(host).apply {
                scaleType=ImageView.ScaleType.CENTER_CROP
                setImageResource(R.drawable.scene_1464822759023)
            })
            // Illustrate the computed baseline without requiring a running native mpv surface.
            frame.addView(object:View(host) {
                override fun onDraw(canvas:Canvas) {
                    val p=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        textAlign=android.graphics.Paint.Align.CENTER
                        textSize=(CaptionLayout.font(width,height)*height/720).toFloat()
                        color=Color.WHITE
                        setShadowLayer(5f,0f,1f,Color.BLACK)
                    }
                    val lines=listOf("By the time we got there,","the clouds had lifted.")
                    val inset=CaptionLayout.clearance(lines.joinToString("\n"),chrome.subtitleSpace(),
                        chrome.timelineCoverage(),chrome.footerHeight(),p::measureText)
                    val bottom=CaptionLayout.position(100,inset,height)*height/100f-host.px(6)
                    lines.reversed().forEachIndexed { i,line -> canvas.drawText(line,width/2f,bottom-i*p.fontSpacing-p.descent(),p) }
                }
            })
            frame.addView(chrome)
            measureAndLayout(frame,width,height)
            check(chrome.fit.visibility!=View.VISIBLE || chrome.fit.right<=width-host.px(32))
            if(w==851) check(chrome.fit.right>=width-host.px(34))
            if(w==393) check(kotlin.math.abs(chrome.lock.left-(width-host.px(32)-chrome.fit.right))<=2)
            if(w==320) check(chrome.overflow.isNotEmpty())
            savePng(drawToBitmap(frame,width,height),"71_"+name)
            if(name=="landscape") {
                chrome.visibility=View.GONE
                frame.getChildAt(1).visibility=View.GONE
                val feedback=dev.anyplay.webview.player.PlayerFeedback(chrome)
                frame.addView(feedback)
                val zoom=dev.anyplay.webview.player.VideoZoom(1.45)
                frame.getChildAt(0).scaleX=zoom.factor.toFloat()
                frame.getChildAt(0).scaleY=zoom.factor.toFloat()
                feedback.zoom(zoom) {}
                measureAndLayout(frame,width,height)
                savePng(drawToBitmap(frame,width,height),"71_zoom")
                feedback.transport(true)
                check(chrome.visibility==View.GONE)
                feedback.clear()
            }
        }
        render("landscape",851,393)
        render("portrait",393,851)
        render("inline",851,393,"Inline")
        render("compact",320,640,"Combined")
        hostActivity().getSharedPreferences("library",0).edit().remove("timestampPosition").apply()
        renderPage("71_layout","Player Layout")
        renderDialogOverPage("71_order") { editToolOrder(it) {} }
    }

    @Test fun nightly70TrialPreviews() {
        assumeTrue(System.getProperty("anyplay.previews")=="true")
        val host=hostActivity(themePreset="Nord")
        val draft=Appearance(host).activeTheme.copy(id="custom:iris",label="Iris",
            darkBg=0xff1c1829.toInt(),darkCard=0xff12101d.toInt(),darkSearch=0xff30263e.toInt(),
            darkControl=0xff352c48.toInt(),lightBg=0xfff3eefc.toInt(),lightCard=0xffffffff.toInt(),
            lightControl=0xffe8ddf8.toInt(),lightSearch=0xffe4dcf3.toInt(),accent=0xffc8a9ff.toInt())
        for(light in listOf(false,true)) {
            val suffix=if(light) "light" else "dark"
            val state=android.os.Bundle().apply {
                putString("name",draft.label)
                putBoolean("previewLight",light)
                with(draft) { putIntArray("colours",intArrayOf(darkBg,darkCard,darkSearch,darkControl,
                    lightBg,lightCard,lightSearch,lightControl,accent)) }
            }
            fun render(view:View,name:String,w:Int=393,h:Int=852) {
                val viewport=android.widget.FrameLayout(host)
                viewport.addView(view,android.widget.FrameLayout.LayoutParams(host.px(w),host.px(h)))
                host.setContentView(viewport)
                repeat(2) { measureAndLayout(view,host.px(w),host.px(h)) }
                check(view.width==host.px(w) && view.height==host.px(h))
                savePng(drawToBitmap(view,view.width,view.height),"70_"+name+"_"+suffix)
            }
            fun editor()=PreferencesPage(host,Appearance(host),"Appearance",{},{}).apply { openEditor("create",state) }
            render(editor(),"live")
            render(editor(),"small",320,600)
            ThemeTrial.begin(ThemeTrial.Session(draft,light,state,"test"))
            try {
                val palette=Appearance(host)
                fun trial(content:View,index:Int)=LinearLayout(host).apply {
                    orientation=LinearLayout.VERTICAL
                    setBackgroundColor(palette.settingsBackground())
                    HomeDock(host,palette,false).apply { select(index) }.mount(this,content,ThemeTrial.bar(host))
                }
                render(trial(VideoLibrary(host,palette,previewClips) {}.apply { renderSample() },0),"trial")
                render(trial(PreferencesPage(host,palette,null,{},{}),2),"trial_settings")
                if(!light) {
                    val frame=android.widget.FrameLayout(host)
                    frame.addView(ImageView(host).apply {
                        scaleType=ImageView.ScaleType.CENTER_CROP
                        setImageResource(R.drawable.scene_1464822759023)
                    },android.widget.FrameLayout.LayoutParams(-1,-1))
                    frame.addView(dev.anyplay.webview.player.PlayerChrome(host).apply {
                        heading.text="Mountain walk.mp4"
                        showTime("01:24","03:44")
                        showSpeed(1.0)
                        timelineClock.sample(84.0,224.0,0.0,0L)
                        timeline.progress=375_000
                        update(true)
                    },android.widget.FrameLayout.LayoutParams(-1,-1))
                    render(frame,"trial_player",820,375)
                }
            } finally { ThemeTrial.end() }
        }
    }

    @Test fun customEditorKeepsDraftAndReturnsToAppearance() {
        val host=hostActivity()
        val page=PreferencesPage(host,Appearance(host),"Appearance",{}, {})
        host.setContentView(page)
        page.openEditor("create")
        val editor=page.getChildAt(2)
        findFirstEditText(editor)!!.setText("Evening")
        val state=android.os.Bundle()
        page.savePosition(state)
        check(state.getString("name")=="Evening")
        check(CustomThemes(host).list().isEmpty())
        val restored=PreferencesPage(host,Appearance(host),"Appearance",{}, {})
        host.setContentView(restored)
        restored.restorePosition(state)
        check(findFirstEditText(restored.getChildAt(2))!!.text.toString()=="Evening")
        check(restored.up())
        check(ShadowDialog.getLatestDialog().isShowing)
        ShadowDialog.getLatestDialog().dismiss()
        findFirstEditText(restored.getChildAt(2))!!.setText("")
        restored.up()
        check(restored.childCount==2 && restored.page=="Appearance")
    }
}
