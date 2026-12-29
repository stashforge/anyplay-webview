package dev.anyplay.webview

import android.animation.ValueAnimator
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], qualifiers = "w393dp-h851dp-440dpi")
class AppearanceStabilityTest {

    class TestHost : LaunchActivity() {
        override fun bindService(service: Intent, connection: ServiceConnection, flags: Int) = false
    }

    private fun View.walk(): Sequence<View> = sequence {
        yield(this@walk)
        if (this@walk is ViewGroup) for (i in 0 until childCount) yieldAll(getChildAt(i).walk())
    }

    private fun field(owner: Any, name: String): Any? =
        generateSequence<Class<*>>(owner.javaClass) { it.superclass }
            .mapNotNull { runCatching { it.getDeclaredField(name) }.getOrNull() }
            .first()
            .apply { isAccessible = true }
            .get(owner)

    private fun layoutHost(host: LaunchActivity) {
        val d = host.resources.displayMetrics.density
        val w = (393 * d).toInt()
        val h = (851 * d).toInt()
        val decor = host.window.decorView
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY),
        )
        decor.layout(0, 0, w, h)
    }

    @Before
    fun setUp() {
        AppearanceOptions.carouselScrollX = 0
    }

    @After
    fun tearDown() {
        ThemeTrial.end()
        AppearanceOptions.carouselScrollX = 0
    }

    @Test
    fun accentChangeKeepsScrollPositionAndCarouselScroll() {
        val controller = Robolectric.buildActivity(TestHost::class.java)
        val host = controller.get()
        host.getSharedPreferences("appearance", 0).edit()
            .putString("mode", "Dark").putString("theme", "Default").remove("accent").commit()
        host.getSharedPreferences("library", 0).edit().putString("motion", "Expressive Parallax").commit()
        val initialState = Bundle().apply {
            putInt("page", 2)
            putString("preference", "Appearance")
        }
        controller.create(initialState).start().resume().visible()
        try {
            layoutHost(host)
            ShadowLooper.idleMainLooper()

            val settings = field(host, "settings") as PreferencesPage
            val scroll = field(settings, "scroll") as ScrollView
            val content = field(settings, "content") as View
            assertTrue("Appearance content should be scrollable", content.height > scroll.height)
            val savedY = minOf(620, content.height - scroll.height)
            assertTrue("Saved scrollY should be > 0", savedY > 100)
            scroll.scrollTo(0, savedY)

            val carousel = settings.walk().filterIsInstance<HorizontalScrollView>().first()
            carousel.scrollTo(180, 0)
            AppearanceOptions.carouselScrollX = 180

            // Simulate tapping an Accent swatch (non-theme rebuild path).
            Appearance(host).chooseAccent("Coral")
            val applyAppearance = LaunchActivity::class.java.getDeclaredMethod("applyAppearance", Boolean::class.javaPrimitiveType)
                .apply { isAccessible = true }
            applyAppearance.invoke(host, false)

            // Layout the newly added incoming screen and drain every queued runnable.
            layoutHost(host)
            ShadowLooper.idleMainLooper()

            val screen = field(host, "screen") as FrameLayout
            val incoming = screen.getChildAt(screen.childCount - 1)
            val newSettings = field(host, "settings") as PreferencesPage
            val newScroll = field(newSettings, "scroll") as ScrollView
            assertEquals("Accent rebuild must NOT jump back to top", savedY, newScroll.scrollY)

            val newCarousel = newSettings.walk().filterIsInstance<HorizontalScrollView>().first()
            assertEquals("Carousel scroll offset must stay intact", 180, newCarousel.scrollX)
            assertEquals("Carousel companion offset must not be clobbered", 180, AppearanceOptions.carouselScrollX)

            // Wait for alpha fade to complete and verify cleanup.
            val anim = field(host, "transition") as? android.animation.Animator
            anim?.end()
            ShadowLooper.idleMainLooper()
            assertEquals(1, screen.childCount)
            assertEquals(savedY, newScroll.scrollY)
            assertTrue(incoming.alpha == 1f)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun themeModeRevealShrinksToLightAndExpandsToDarkEdgeToEdgeApi29() {
        val controller = Robolectric.buildActivity(TestHost::class.java)
        val host = controller.get()
        host.getSharedPreferences("appearance", 0).edit()
            .putString("mode", "Dark").putString("theme", "Default").remove("accent").commit()
        host.getSharedPreferences("library", 0).edit().putString("motion", "Expressive Parallax").commit()
        controller.create(Bundle().apply {
            putInt("page", 2)
            putString("preference", "Appearance")
        }).start().resume().visible()
        try {
            layoutHost(host)
            ShadowLooper.idleMainLooper()
            assertEquals(android.graphics.Color.TRANSPARENT, host.window.statusBarColor)
            assertEquals(android.graphics.Color.TRANSPARENT, host.window.navigationBarColor)
            val uiFlags = host.window.decorView.systemUiVisibility
            assertTrue((uiFlags and View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN) != 0)
            assertTrue((uiFlags and View.SYSTEM_UI_FLAG_LAYOUT_STABLE) != 0)

            val screen = field(host, "screen") as FrameLayout
            val darkHost = screen.getChildAt(0)
            val applyAppearance = LaunchActivity::class.java.getDeclaredMethod("applyAppearance", Boolean::class.javaPrimitiveType)
                .apply { isAccessible = true }

            // 1. Dark -> Light: old Dark layer stays ON TOP and shrinks back into top-right corner!
            Appearance(host).chooseTheme("Light")
            val lightBg = Appearance(host).color(R.color.app_background)
            applyAppearance.invoke(host, true)

            assertEquals(2, screen.childCount)
            assertTrue("Old Dark layer must stay on top for shrinking Light reveal", screen.getChildAt(1) === darkHost)
            val lightHost = screen.getChildAt(0)
            layoutHost(host)

            val shrinkAnim = field(host, "transition") as ValueAnimator
            assertNotNull(shrinkAnim)
            val fullRadius = field(darkHost, "revealRadius") as Float
            assertTrue(fullRadius > 0f)
            shrinkAnim.currentPlayTime = shrinkAnim.duration / 2
            val midRadius = field(darkHost, "revealRadius") as Float
            assertTrue("Shrinking radius must decrease mid-animation (mid=$midRadius full=$fullRadius)", midRadius in 1f..fullRadius - 1f)
            assertEquals(android.graphics.Color.TRANSPARENT, host.window.statusBarColor)

            shrinkAnim.end()
            ShadowLooper.idleMainLooper()
            assertEquals(1, screen.childCount)
            assertTrue(screen.getChildAt(0) === lightHost)
            assertFalse(field(lightHost, "revealActive") as Boolean)
            assertEquals(lightBg, (host.window.decorView.background as ColorDrawable).color)
            assertTrue((host.window.decorView.systemUiVisibility and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR) != 0)

            // 2. Light -> Dark: new Dark layer sits ON TOP and expands outward from top-right corner!
            Appearance(host).chooseTheme("Dark")
            val darkBg = Appearance(host).color(R.color.app_background)
            applyAppearance.invoke(host, true)

            val incomingDark = screen.getChildAt(1)
            assertTrue("Incoming Dark layer must clip at radius 0 before first layout", field(incomingDark, "revealActive") as Boolean)
            assertEquals(0f, field(incomingDark, "revealRadius") as Float, 0.001f)
            layoutHost(host)

            val expandAnim = field(host, "transition") as ValueAnimator
            expandAnim.currentPlayTime = expandAnim.duration / 2
            assertTrue((field(incomingDark, "revealRadius") as Float) > 0f)

            expandAnim.end()
            ShadowLooper.idleMainLooper()
            assertEquals(1, screen.childCount)
            assertFalse(field(incomingDark, "revealActive") as Boolean)
            assertEquals(darkBg, (host.window.decorView.background as ColorDrawable).color)
            assertEquals(0, host.window.decorView.systemUiVisibility and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    @Config(sdk = [35], qualifiers = "w393dp-h851dp-440dpi")
    fun themeModeRevealCoversFullScreenWithoutFlashApi35() {
        val controller = Robolectric.buildActivity(TestHost::class.java)
        val host = controller.get()
        host.getSharedPreferences("appearance", 0).edit()
            .putString("mode", "Dark").putString("theme", "Default").remove("accent").commit()
        host.getSharedPreferences("library", 0).edit().putString("motion", "Expressive Parallax").commit()
        controller.create(Bundle().apply {
            putInt("page", 2)
            putString("preference", "Appearance")
        }).start().resume().visible()
        try {
            layoutHost(host)
            ShadowLooper.idleMainLooper()

            val screen = field(host, "screen") as FrameLayout
            val darkHost = screen.getChildAt(0)
            Appearance(host).chooseTheme("Light")
            val lightBg = Appearance(host).color(R.color.app_background)
            val applyAppearance = LaunchActivity::class.java.getDeclaredMethod("applyAppearance", Boolean::class.javaPrimitiveType)
                .apply { isAccessible = true }
            applyAppearance.invoke(host, true)

            assertTrue("Old Dark layer stays on top when shrinking to Light", screen.getChildAt(1) === darkHost)
            val lightHost = screen.getChildAt(0)
            layoutHost(host)
            val anim = field(host, "transition") as ValueAnimator
            assertTrue((field(darkHost, "revealRadius") as Float) > 0f)
            anim.end()
            ShadowLooper.idleMainLooper()
            assertEquals(1, screen.childCount)
            assertTrue(screen.getChildAt(0) === lightHost)
            assertFalse(field(lightHost, "revealActive") as Boolean)
            assertEquals(lightBg, (host.window.decorView.background as ColorDrawable).color)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun coldLoadingLibraryKeepsHeaderTextAndSurfaceVisible() {
        val activity = Robolectric.buildActivity(TestHost::class.java).get()
        activity.getSharedPreferences("appearance", 0).edit().putString("mode", "Dark").commit()
        activity.getSharedPreferences("library", 0).edit().putBoolean("automatic", false).putBoolean("librarySummary", false).commit()
        val library = VideoLibrary(activity) {}
        try {
            val modeButton = field(library, "modeButton") as TextView
            val empty = field(library, "empty") as View
            val summary = field(library, "summary") as View
            val sections = field(library, "sections") as View
            val skeleton = field(library, "skeleton") as View
            assertEquals("Folders", modeButton.text.toString())
            assertEquals("Summary strip must start GONE when disabled so loading card matches loaded height", View.GONE, summary.visibility)
            assertEquals("Empty sections strip must start GONE so loading card avoids 8dp shift", View.GONE, sections.visibility)
            assertEquals("Skeleton must start VISIBLE while loading", View.VISIBLE, skeleton.visibility)
            assertNotNull("Content surface background must be visible while loading", empty.background)
        } finally {
            library.dispose()
        }
    }

    @Test
    fun rotationRetainsLibraryHeaderAndContentSynchronously() {
        val controller = Robolectric.buildActivity(TestHost::class.java)
        val host = controller.get()
        host.getSharedPreferences("appearance", 0).edit().putString("mode", "Dark").commit()
        host.getSharedPreferences("library", 0).edit()
            .putString("motion", "Off")
            .putBoolean("automatic", false)
            .commit()
        controller.create().start().resume().visible()
        try {
            val oldLibrary = field(host, "library") as VideoLibrary
            val samples = listOf(
                LibraryEntry(1L, "Alpha.mp4", "Movies/Action", 120000L, 1000L, 50_000_000L, documentId = "primary:Movies/Action/Alpha.mp4"),
                LibraryEntry(2L, "Beta.mp4", "Movies/Drama", 90000L, 2000L, 40_000_000L, documentId = "primary:Movies/Drama/Beta.mp4"),
            )
            oldLibrary.javaClass.getDeclaredField("all").apply { isAccessible = true }.set(oldLibrary, samples)
            oldLibrary.javaClass.getDeclaredField("loading").apply { isAccessible = true }.set(oldLibrary, false)
            oldLibrary.javaClass.getDeclaredMethod("filter").apply { isAccessible = true }.invoke(oldLibrary)
            val oldList = field(oldLibrary, "list") as android.widget.GridView
            assertEquals("Precondition: old list should have 2 folders", 2, oldList.adapter.count)
            val retained = host.onRetainNonConfigurationInstance()
            assertNotNull("onRetainNonConfigurationInstance must capture snapshot", retained)

            controller.recreate()
            val rotated = controller.get()
            val received = rotated.lastNonConfigurationInstance
            val newLibrary = field(rotated, "library") as VideoLibrary
            if (received == null) {
                // Robolectric 4.x ActivityController.recreate() does not forward NonConfigurationInstances;
                // verify restoreSnapshot directly with the retained object that Android forwards on rotation.
                val snapshot = field(retained!!, "library") as VideoLibrary.Snapshot
                newLibrary.restoreSnapshot(snapshot)
            }
            val modeButton = field(newLibrary, "modeButton") as TextView
            val list = field(newLibrary, "list") as android.widget.GridView
            assertEquals("Folders", modeButton.text.toString())
            assertEquals(2, list.adapter.count)
            assertEquals(View.VISIBLE, list.visibility)
            assertNotNull("List card background must be present immediately after rotation", list.background)
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
