package dev.anyplay.webview

import android.app.Activity
import android.net.Uri
import android.provider.DocumentsContract as Docs
import android.database.MatrixCursor
import org.robolectric.shadows.ShadowContentResolver
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class Library70Test {
    private val host = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val prefs = host.getSharedPreferences("library",0)
    @Test fun pendingSelectionsAreIndependentOfSavedRules() {
        val saved=setOf("SD card/Camera")
        val parent="Internal storage/Movies"
        prefs.edit().putStringSet("shortExcluded",saved).apply()
        val page=FolderEditor(host,"shortExcluded",{ listOf("$parent/Anime", "$parent/Clips") },null) {}
        fun find(text:String):android.widget.TextView {
            val matches=ArrayList<android.view.View>()
            page.view.findViewsWithText(matches,text,android.view.View.FIND_VIEWS_WITH_TEXT)
            return matches.filterIsInstance<android.widget.TextView>().first { it.text.toString()==text }
        }
        (find("Choose folders").parent as android.view.View).performClick()
        fun toggle() {
            val row=page.view.findViewWithTag<android.widget.LinearLayout>(parent)
            row.getChildAt(row.childCount-1).performClick()
        }
        toggle()
        assertTrue(page.dirty)
        assertNull(page.view.findViewWithTag<android.view.View>("$parent/Anime"))
        find("Clear").performClick()
        assertFalse(page.dirty)
        assertEquals(saved,prefs.getStringSet("shortExcluded",null))
        toggle()
        (find("Exclude 1 folder").parent as android.view.View).performClick()
        assertEquals(saved+parent,prefs.getStringSet("shortExcluded",null))
        assertFalse(prefs.contains("excluded"))
        assertFalse(page.dirty)
    }
    @Test fun hierarchyAndBoundaries() {
        val tree=FolderTree(listOf("A/B/C","A/B/D","A/BC"),listOf("A/B/C","A/BC"))
        assertTrue(tree.partial("A/B"))
        tree.toggle("A/B")
        assertEquals(setOf("A/B","A/BC"),tree.chosen)
        tree.toggle("A/B")
        assertEquals(setOf("A/BC"),tree.chosen)
        assertTrue("A/B" in tree.expanded)
        assertFalse(tree.partial("A/B"))
    }
    @Test fun exclusionWinsAndShortsStayIndependent() {
        val entry=LibraryEntry(-2,"clip.mp4","Termux/Videos",12000,0,1,shape="Portrait",sourceUri="content://docs/video")
        prefs.edit().putStringSet("included",setOf(entry.path)).putStringSet("excluded",setOf("Termux")).apply()
        assertFalse(prefs.accepts(entry))
        assertTrue(prefs.accepts(entry,true))
        assertEquals(Uri.parse(entry.sourceUri),entry.mediaUri())
        assertFalse(prefs.accepts(entry.copy(name=".clip.mp4"),true))
        prefs.edit().putBoolean("hidden",true).apply()
        assertTrue(prefs.accepts(entry.copy(name=".clip.mp4"),true))
    }
    @Test fun customThemePersistsAndDeletesSafely() {
        val store=CustomThemes(host)
        val theme=Appearance(host).activeTheme.copy(id="custom:sample",label="Sample",darkBg=0xff001122.toInt())
        store.save(theme)
        assertEquals(theme,Appearance(host).activeTheme)
        store.save(theme.copy(label="Renamed"))
        assertEquals("Renamed",store.list().single().label)
        store.delete(theme.id)
        assertEquals("Default",Appearance(host).themePreset)
    }

    @Test fun documentTreesRespectMarkersAndDeduplicateOverlappingGrants() {
        val provider = object:android.content.ContentProvider() {
            override fun onCreate()=true
            override fun getType(uri:Uri):String?=null
            override fun delete(uri:Uri,s:String?,a:Array<out String>?)=0
            override fun insert(uri:Uri,v:android.content.ContentValues?):Uri?=null
            override fun update(uri:Uri,v:android.content.ContentValues?,s:String?,a:Array<out String>?)=0
            override fun query(uri:Uri,projection:Array<out String>?,s:String?,a:Array<out String>?,sort:String?):MatrixCursor {
                val dir=Docs.getDocumentId(uri)
                val result=MatrixCursor(projection!!)
                fun child(name:String,type:String="video/mp4") {
                    result.addRow(arrayOf<Any>("$dir/$name",name,type,100,5000))
                }
                when(dir) {
                    "/home" -> {
                        child("Movies",Docs.Document.MIME_TYPE_DIR)
                        child("Private",Docs.Document.MIME_TYPE_DIR)
                    }
                    "/home/Movies" -> child("demo.mp4")
                    "/home/Private" -> {
                        child(".nomedia","application/octet-stream")
                        child("a.mp4")
                        child(".b.mp4")
                    }
                }
                return result
            }
        }
        provider.attachInfo(host,android.content.pm.ProviderInfo().apply { authority="test.termux.documents" })
        ShadowContentResolver.registerProviderInternal("test.termux.documents",provider)
        val roots = listOf("/home","/home/Movies").map { Docs.buildTreeDocumentUri("test.termux.documents",it).toString() }
        host.getSharedPreferences("video-sources",0).edit().putStringSet("roots",roots.toSet()).apply()
        val scanner=LibraryScanner(host)
        fun scan(hidden:Boolean,markers:Boolean):List<String> {
            prefs.edit().putBoolean("hidden",hidden).putBoolean("nomedia",markers).apply()
            val entries=mutableListOf<LibraryEntry>()
            scanner.supplement(entries,emptyMap(),false) { false }
            assertTrue(entries.all { it.mediaUri().authority=="test.termux.documents" })
            return entries.map { it.name }.sorted()
        }
        assertEquals(listOf("demo.mp4"),scan(false,false))
        val temporary = Docs.buildTreeDocumentUri("test.termux.documents","/home/Private")
        val entries = mutableListOf<LibraryEntry>()
        scanner.supplement(entries,emptyMap(),false,temporary) { false }
        assertEquals(listOf("a.mp4"),entries.map { it.name })
        assertEquals(roots.toSet(),LibrarySources(host).roots.toSet())
        assertEquals("Waiting for scan",LibrarySources(host).status(temporary.toString()))
        assertEquals(listOf("demo.mp4"),scan(true,false))
        assertEquals(listOf("a.mp4","demo.mp4"),scan(false,true))
        assertEquals(listOf(".b.mp4","a.mp4","demo.mp4"),scan(true,true))
        LibrarySources(host).remove(roots.first())
        assertEquals(listOf("demo.mp4"),scan(true,true))
    }
    @Test fun browsedExclusionSurvivesRecreationWithoutAddingSource() {
        val paths=listOf("Internal storage/Movies/Anime","SD card/Camera")
        prefs.edit().putStringSet("excluded",setOf("SD card/Camera")).apply()
        val page=FolderEditor(host,"excluded",{paths},null) {}
        page.picked(Docs.buildTreeDocumentUri("com.android.externalstorage.documents","primary:Movies"))
        val state=android.os.Bundle()
        page.snapshot(state)
        val restored=FolderEditor(host,"excluded",{paths},state) {}
        assertTrue(restored.dirty)
        val after=android.os.Bundle()
        restored.snapshot(after)
        assertEquals(setOf("Internal storage/Movies"),after.getBundle("selection")!!.getStringArrayList("chosen")!!.toSet())
        assertTrue(LibrarySources(host).roots.isEmpty())
        assertEquals(setOf("SD card/Camera"),prefs.getStringSet("excluded",null))
    }

    @Test fun providerChangesAndUnregistration() {
        val tree=Docs.buildTreeDocumentUri("com.termux.documents","/home/Videos")
        val manager=LibrarySources(host)
        host.getSharedPreferences("video-sources",0).edit().putStringSet("roots",setOf(tree.toString())).apply()
        assertEquals("Termux/home/Videos",manager.path(tree))
        var count=0
        val observer=object:android.database.ContentObserver(null) {
            override fun onChange(selfChange:Boolean) { count++ }
        }
        val child=Docs.buildChildDocumentsUriUsingTree(tree,"/home/Videos")
        manager.observe(observer,false,true)
        host.contentResolver.notifyChange(child,null)
        assertTrue(count>0)
        val before=count
        manager.observe(observer,false,false)
        host.contentResolver.notifyChange(child,null)
        assertEquals(before,count)
    }
}
