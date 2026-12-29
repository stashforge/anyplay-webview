package dev.anyplay.webview

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ViewFlipper
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h851dp-440dpi")
class SplashPreviewTest {

    private fun hostActivity(mode: String = "Dark", amoled: Boolean = false): Activity {
        val controller = Robolectric.buildActivity(Activity::class.java)
        val activity = controller.get()
        activity.setTheme(if (mode == "Light") android.R.style.Theme_Material_Light_NoActionBar else R.style.Companion)
        activity.getSharedPreferences("appearance", Activity.MODE_PRIVATE).edit()
            .putString("mode", mode)
            .putBoolean("amoled", amoled)
            .putString("theme", "Default")
            .remove("accent")
            .commit()
        activity.getSharedPreferences("library", Activity.MODE_PRIVATE).edit()
            .putString("motion", "Full")
            .commit()
        controller.create().start().resume().visible()
        return activity
    }

    @Test
    fun videoLibraryHidesGrantButtonUntilScanDeterminesAccess() {
        val activity = hostActivity("Dark")
        val library = VideoLibrary(activity) {}
        val grantField = library.javaClass.getDeclaredField("grant").apply { isAccessible = true }
        val grant = grantField.get(library) as View
        assertEquals("Grant button must start GONE to avoid cold-start flash", View.GONE, grant.visibility)
        val messageField = library.javaClass.getDeclaredField("message").apply { isAccessible = true }
        val message = messageField.get(library) as android.widget.TextView
        assertEquals("", message.text.toString())
        library.dispose()
    }

    @Test
    fun renderSplashFramesAndKeyframes() {
        assumeTrue(System.getProperty("anyplay.previews") == "true")
        val rootDir = File("build/outputs/ui-previews/splash")
        rootDir.mkdirs()

        fun renderVariant(tag: String, mode: String, amoled: Boolean = false) {
            val activity = hostActivity(mode, amoled)
            val palette = Appearance(activity)
            val d = activity.resources.displayMetrics.density
            val w = (393 * d).toInt()
            val h = (851 * d).toInt()

            val library = VideoLibrary(activity, palette) {}
            val samples = listOf("Camera", "Documentaries", "Movies", "Music videos", "Travel", "Tutorials")
                .flatMapIndexed { i, folder ->
                    (1..i + 2).map { n ->
                        LibraryEntry(100L * i + n, "Clip $n.mp4", "Movies/$folder", 182000L * n, 1000L, 64000000L * n)
                    }
                }
            library.javaClass.getDeclaredField("all").apply { isAccessible = true }.set(library, samples)
            library.javaClass.getDeclaredField("loading").apply { isAccessible = true }.set(library, false)
            library.javaClass.getDeclaredMethod("filter").apply { isAccessible = true }.invoke(library)

            val content = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(palette.color(R.color.app_background))
            }
            val pages = ViewFlipper(activity).apply { addView(library) }
            val dock = HomeDock(activity, palette, rail = false)
            dock.mount(content, pages, null)
            dock.select(0)

            val container = FrameLayout(activity).apply {
                setBackgroundColor(palette.color(R.color.app_background))
                addView(content, FrameLayout.LayoutParams(-1, -1))
            }
            val splash = LaunchSplash(activity, palette, content)
            container.addView(splash, FrameLayout.LayoutParams(-1, -1))

            activity.setContentView(container)
            val decor = activity.window.decorView
            decor.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY),
            )
            decor.layout(0, 0, w, h)
            ShadowLooper.idleMainLooper()

            fun capture(progress: Float): Bitmap {
                splash.applyFrame(progress)
                val bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val c = Canvas(bm)
                container.draw(c)
                return bm
            }

            fun save(bm: Bitmap, file: File) {
                file.outputStream().use { bm.compress(Bitmap.CompressFormat.PNG, 95, it) }
            }

            // Save crisp full-res keyframes + horizontal contact strip
            val keys = listOf(0f, 0.25f, 0.50f, 0.75f, 1f)
            val keyBitmaps = keys.map { p ->
                capture(p).also { bm ->
                    if (p == 0f || p == 0.50f || p == 1f) {
                        val label = (p * 100).toInt()
                        save(bm, File(rootDir, "splash_${tag}_${label}.png"))
                    }
                }
            }
            val cellW = 270
            val cellH = (cellW * h.toFloat() / w).toInt()
            val gap = 16
            val strip = Bitmap.createBitmap(keys.size * cellW + (keys.size + 1) * gap, cellH + gap * 2, Bitmap.Config.ARGB_8888)
            val sc = Canvas(strip)
            sc.drawColor(if (mode == "Light") Color.parseColor("#E6E6EA") else Color.parseColor("#0B0B0D"))
            keyBitmaps.forEachIndexed { idx, bm ->
                val scaled = Bitmap.createScaledBitmap(bm, cellW, cellH, true)
                sc.drawBitmap(scaled, (gap + idx * (cellW + gap)).toFloat(), gap.toFloat(), null)
                scaled.recycle()
            }
            save(strip, File(rootDir, "splash_${tag}_strip.png"))
            strip.recycle()
            keyBitmaps.forEach { it.recycle() }

            // Save 60fps sequence at 540x1170 for crisp, compact MP4 encoding:
            // 18 hold frames (300ms) + 20 exit frames (~333ms) + 24 settled frames (400ms) = 62 frames (~1.03s)
            val frameDir = File(rootDir, "frames_$tag").apply {
                deleteRecursively()
                mkdirs()
            }
            val vw = 540
            val vh = 1170
            var frameIndex = 0
            fun writeScaled(progress: Float) {
                val bm = capture(progress)
                val scaled = Bitmap.createScaledBitmap(bm, vw, vh, true)
                bm.recycle()
                save(scaled, File(frameDir, "frame_%03d.png".format(frameIndex++)))
                scaled.recycle()
            }
            repeat(18) { writeScaled(0f) }
            for (i in 1..20) writeScaled(i / 20f)
            repeat(24) { writeScaled(1f) }
            println("SPLASH_FRAMES: ${frameDir.absolutePath} ($frameIndex frames)")

            splash.dispose()
            library.dispose()
        }

        renderVariant("dark", "Dark")
        renderVariant("light", "Light")
    }

    @Test
    fun renderQuickPlayMenuTransition() {
        assumeTrue(System.getProperty("anyplay.previews") == "true")
        val rootDir = File("build/outputs/ui-previews/fab")
        rootDir.mkdirs()

        fun renderVariant(tag: String, mode: String) {
            val activity = hostActivity(mode)
            val palette = Appearance(activity)
            val d = activity.resources.displayMetrics.density
            val w = (393 * d).toInt()
            val h = (851 * d).toInt()

            val library = VideoLibrary(activity, palette) {}
            val samples = listOf("Camera", "Documentaries", "Movies", "Music videos", "Travel", "Tutorials")
                .flatMapIndexed { i, folder ->
                    (1..i + 2).map { n ->
                        LibraryEntry(100L * i + n, "Clip $n.mp4", "Movies/$folder", 182000L * n, 1000L, 64000000L * n)
                    }
                }
            library.javaClass.getDeclaredField("all").apply { isAccessible = true }.set(library, samples)
            library.javaClass.getDeclaredField("loading").apply { isAccessible = true }.set(library, false)
            library.javaClass.getDeclaredMethod("filter").apply { isAccessible = true }.invoke(library)

            val menuField = library.javaClass.getDeclaredField("menu").apply { isAccessible = true }
            val menu = menuField.get(library) as QuickPlayMenu

            val content = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(palette.color(R.color.app_background))
            }
            val pages = ViewFlipper(activity).apply { addView(library) }
            val dock = HomeDock(activity, palette, rail = false)
            dock.mount(content, pages, null)
            dock.select(0)

            activity.setContentView(content)
            val decor = activity.window.decorView
            decor.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY),
            )
            decor.layout(0, 0, w, h)
            ShadowLooper.idleMainLooper()

            menu.previewProgress(1f, true)
            decor.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY),
            )
            decor.layout(0, 0, w, h)
            ShadowLooper.idleMainLooper()

            fun capture(progress: Float, open: Boolean): Bitmap {
                menu.previewProgress(progress, open)
                val bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val c = Canvas(bm)
                content.draw(c)
                return bm
            }

            fun save(bm: Bitmap, file: File) {
                file.outputStream().use { bm.compress(Bitmap.CompressFormat.PNG, 95, it) }
            }

            // Full-res open/closed keyframes + zoomed FAB comparison strip
            val keys = listOf(0f, 0.28f, 0.55f, 0.80f, 1f)
            val keyBitmaps = keys.map { p ->
                capture(p, open = p > 0f).also { bm ->
                    if (p == 0f || p == 1f) {
                        save(bm, File(rootDir, "fab_${tag}_${(p * 100).toInt()}.png"))
                    }
                }
            }
            // Keyframe contact strip (bottom 55% cropped to focus clearly on FAB + sliding options!)
            val cellW = 280
            val srcTop = (h * 0.45f).toInt()
            val srcH = h - srcTop
            val cellH = (cellW * srcH.toFloat() / w).toInt()
            val gap = 14
            val strip = Bitmap.createBitmap(keys.size * cellW + (keys.size + 1) * gap, cellH + gap * 2, Bitmap.Config.ARGB_8888)
            val sc = Canvas(strip)
            sc.drawColor(if (mode == "Light") Color.parseColor("#E6E6EA") else Color.parseColor("#0B0B0D"))
            keyBitmaps.forEachIndexed { idx, bm ->
                val crop = Bitmap.createBitmap(bm, 0, srcTop, w, srcH)
                val scaled = Bitmap.createScaledBitmap(crop, cellW, cellH, true)
                crop.recycle()
                sc.drawBitmap(scaled, (gap + idx * (cellW + gap)).toFloat(), gap.toFloat(), null)
                scaled.recycle()
            }
            save(strip, File(rootDir, "fab_${tag}_strip.png"))
            strip.recycle()
            keyBitmaps.forEach { it.recycle() }

            // 60fps open -> hold -> close MP4 frames (540x1170)
            val frameDir = File(rootDir, "frames_$tag").apply {
                deleteRecursively()
                mkdirs()
            }
            val vw = 540
            val vh = 1170
            var idx = 0
            fun write(p: Float, open: Boolean) {
                val bm = capture(p, open)
                val scaled = Bitmap.createScaledBitmap(bm, vw, vh, true)
                bm.recycle()
                save(scaled, File(frameDir, "frame_%03d.png".format(idx++)))
                scaled.recycle()
            }
            repeat(15) { write(0f, false) }
            for (i in 1..20) write(i / 20f, true) // 340ms open
            repeat(30) { write(1f, true) }        // 500ms hold open
            for (i in 1..14) write(1f - i / 14f, false) // 220ms close
            repeat(15) { write(0f, false) }
            println("FAB_FRAMES: ${frameDir.absolutePath} ($idx frames)")
            library.dispose()
        }

        renderVariant("dark", "Dark")
        renderVariant("light", "Light")
    }

    @Test
    fun renderPolishBundlePreviews() {
        assumeTrue(System.getProperty("anyplay.previews") == "true")
        val out = File("build/outputs/ui-previews/polish").apply { mkdirs() }

        fun save(bm: Bitmap, name: String) {
            File(out, "$name.png").outputStream().use { bm.compress(Bitmap.CompressFormat.PNG, 95, it) }
        }

        fun renderDialog(tag: String, mode: String, open: (Activity) -> Unit) {
            val activity = hostActivity(mode)
            activity.getSharedPreferences("library", 0).edit().putString("motion", "Off").commit()
            val d = activity.resources.displayMetrics.density
            val w = (393 * d).toInt()
            val h = (851 * d).toInt()
            val bg = View(activity).apply { setBackgroundColor(Appearance(activity).color(R.color.app_background)) }
            activity.setContentView(bg)
            bg.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            bg.layout(0, 0, w, h)
            val base = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(base)
            bg.draw(canvas)
            open(activity)
            ShadowLooper.idleMainLooper()
            val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog()
            if (dialog?.window != null) {
                val decor = dialog.window!!.decorView
                val isBottomSheet = dialog is AnyplayBottomSheet
                val dw = if (isBottomSheet) w else minOf(activity.px(420), w - activity.px(48))
                decor.measure(
                    View.MeasureSpec.makeMeasureSpec(dw, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(h, if (isBottomSheet) View.MeasureSpec.EXACTLY else View.MeasureSpec.AT_MOST),
                )
                decor.layout(0, 0, decor.measuredWidth, decor.measuredHeight)
                ShadowLooper.idleMainLooper()
                if (!isBottomSheet) canvas.drawColor(Color.argb(153, 0, 0, 0))
                val left = (w - decor.width) / 2f
                val top = if (isBottomSheet) (h - decor.height).toFloat() else (h - decor.height) / 2f
                canvas.save()
                canvas.translate(left, top)
                decor.draw(canvas)
                canvas.restore()
                dialog.dismiss()
            }
            save(base, tag)
            base.recycle()
        }

        for (mode in listOf("Dark", "Light")) {
            val suffix = mode.lowercase()
            renderDialog("theme_actions_$suffix",mode) { host ->
                val palette=Appearance(host)
                val sample=palette.activeTheme.copy(id="custom:brownie",label="brownie",accent=0xffbf8761.toInt())
                themeActions(host,palette,ThemeGenerator.changeBase(sample,sample.accent,palette.light),{}, {})
            }
            renderDialog("picker_$suffix",mode) { host ->
                val history=ColorHistory(host)
                listOf(0xff4a2422,0xff362145,0xff224467,0xff70a0d5,0xffcba6f7,0xffb4d6ad,0xff88c0d0,0xffe9a87c).forEach { history.remember(it.toInt()) }
                val appearance=Appearance(host)
                ColorPicker(host,appearance,appearance.activeTheme.accent,"Accent colour",appearance.accentChoices).show {}
            }
            // 1. Control order dialog
            renderDialog("control_order_$suffix", mode) { activity ->
                editToolOrder(activity) {}
            }
            // 2. Temporary folder Sort & view sheet
            renderDialog("temp_sort_view_$suffix", mode) { activity ->
                SortViewSheet(activity, LibraryView(mode = "Tree"), temporary = true) {}.show()
            }
            // 3. Create theme editor
            val activity = hostActivity(mode)
            activity.getSharedPreferences("library", 0).edit().putString("motion", "Off").commit()
            val p=Appearance(activity).activeTheme.copy(label="Rose",linked=true,accent=0xffdc92a9.toInt())
            val linked=ThemeGenerator.changeBase(p,0xffdc92a9.toInt(),mode=="Light")
            val state=android.os.Bundle().apply {
                putString("name","Rose")
                putString("draftPalette",ThemeCodec.encode(linked))
            }
            for(viewMode in PreviewMode.entries) {
                state.putString("previewMode",viewMode.name)
                val editor = ThemeEditor(activity, null, state) {}
                val d = activity.resources.displayMetrics.density
                val w = (393 * d).toInt()
                val h = (851 * d).toInt()
                editor.view.setPadding(activity.px(Ui.gutter),0,activity.px(Ui.gutter),0)
                activity.setContentView(editor.view)
                val decor = activity.window.decorView
                decor.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
                decor.layout(0, 0, w, h)
                ShadowLooper.idleMainLooper()
                val bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                editor.view.draw(Canvas(bm))
                save(bm, if (viewMode==PreviewMode.PORTRAIT) "create_theme_$suffix" else "theme_${viewMode.name.lowercase()}_$suffix")
                bm.recycle()
            }
        }
    }

    @Test
    fun renderSkeletonPreviews() {
        assumeTrue(System.getProperty("anyplay.previews") == "true")
        val out = File("build/outputs/ui-previews/skeleton").apply { mkdirs() }

        fun capture(tag: String, modeName: String, viewMode: String, grid: Boolean, amoled: Boolean = false) {
            val activity = hostActivity(modeName, amoled)
            activity.getSharedPreferences("library", 0).edit()
                .putBoolean("automatic", false)
                .putBoolean("librarySummary", false)
                .putString("mode", viewMode)
                .putBoolean("grid", grid)
                .commit()
            val palette = Appearance(activity)
            val d = activity.resources.displayMetrics.density
            val w = (393 * d).toInt()
            val h = (851 * d).toInt()

            val library = VideoLibrary(activity, palette) {}
            val skel = library.javaClass.getDeclaredField("skeleton").apply { isAccessible = true }.get(library) as LibrarySkeleton
            skel.configure(viewMode, grid)
            skel.previewFrame(0.38f)

            val content = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(palette.color(R.color.app_background))
            }
            val pages = ViewFlipper(activity).apply { addView(library) }
            val dock = HomeDock(activity, palette, rail = false)
            dock.mount(content, pages, null)
            dock.select(0)

            activity.setContentView(content)
            val decor = activity.window.decorView
            decor.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY),
            )
            decor.layout(0, 0, w, h)
            ShadowLooper.idleMainLooper()

            val bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            content.draw(Canvas(bm))
            File(out, "skeleton_$tag.png").outputStream().use { bm.compress(Bitmap.CompressFormat.PNG, 95, it) }
            bm.recycle()
            library.dispose()
        }

        capture("folders_dark", "Dark", "Folders", false)
        capture("folders_light", "Light", "Folders", false)
        capture("folders_grid_dark", "Dark", "Folders", true)
        capture("library_dark", "Dark", "Library", false)
    }
}
