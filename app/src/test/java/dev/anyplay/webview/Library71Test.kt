package dev.anyplay.webview

import android.app.Activity
import android.view.View
import android.widget.ImageButton
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[29])
class Library71Test {
    private val host = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val prefs = host.getSharedPreferences("library",0)

    @Test fun privateMediaUnderAndroidMediaRespectsBothSwitches() {
        val root = host.cacheDir.resolve("test-volume")
        val media = root.resolve("Android/media/example")
        media.resolve("videos").mkdirs()
        media.resolve(".nomedia").createNewFile()
        media.resolve("videos/play.mp4").createNewFile()
        media.resolve("videos/.hidden.mp4").createNewFile()
        root.resolve("Android/data").mkdirs()
        root.resolve("Android/data/.nomedia").createNewFile()
        root.resolve("Android/data/ignored.mp4").createNewFile()
        val scanner = LibraryScanner(host) { listOf(root) }
        fun scan(markers:Boolean, hidden:Boolean):List<String> {
            prefs.edit().putBoolean("nomedia",markers).putBoolean("hidden",hidden).apply()
            val rows = mutableListOf<LibraryEntry>()
            scanner.supplement(rows,emptyMap(),true) { false }
            return rows.map { it.name }.sorted()
        }
        assertTrue(scan(false,true).isEmpty())
        assertEquals(listOf("play.mp4"),scan(true,false))
        assertEquals(listOf(".hidden.mp4","play.mp4"),scan(true,true))
        assertTrue(scan(false,false).isEmpty())
    }

    @Test fun temporaryBackStopsAtSelectedRoot() {
        val tree = android.provider.DocumentsContract.buildTreeDocumentUri("com.termux.documents","/home/Movies")
        val page = VideoLibrary(host,temporary=tree) {}
        try {
            assertFalse(page.up())
            assertTrue(LibrarySources(host).roots.isEmpty())
        } finally { page.dispose() }
    }

    @Test fun dragCommitsOnReleaseOnly() {
        val list = android.widget.LinearLayout(host).apply { orientation = android.widget.LinearLayout.VERTICAL }
        val rows = List(3) { android.widget.LinearLayout(host).also { list.addView(it,200,60) } }
        var moved: Pair<Int,Int>? = null
        val handle = ReorderHandle(list,rows.first()) { from,to -> moved = from to to }
        rows.first().addView(handle,60,60)
        val exact = View.MeasureSpec.EXACTLY
        list.measure(View.MeasureSpec.makeMeasureSpec(200,exact),View.MeasureSpec.makeMeasureSpec(180,exact))
        list.layout(0,0,200,180)
        fun send(action:Int,y:Float) {
            val event = android.view.MotionEvent.obtain(0,0,action,10f,y,0)
            handle.onTouchEvent(event)
            event.recycle()
        }
        send(android.view.MotionEvent.ACTION_DOWN,20f)
        send(android.view.MotionEvent.ACTION_MOVE,140f)
        assertNull(moved)
        send(android.view.MotionEvent.ACTION_UP,140f)
        assertEquals(0 to 2,moved)
    }

    @Test fun quickPlayClosesSynchronouslyWithMotionOff() {
        prefs.edit().putString("motion",OFF).apply()
        val button = ImageButton(host)
        val menu = QuickPlayMenu(host,Appearance(host),button,{}) {}
        menu.toggle()
        assertEquals(View.VISIBLE,menu.visibility)
        assertEquals("Close play menu",button.contentDescription)
        assertTrue(menu.close())
        assertEquals(View.GONE,menu.visibility)
        assertFalse(menu.close())
    }
}
