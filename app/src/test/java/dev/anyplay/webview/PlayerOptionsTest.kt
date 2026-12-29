package dev.anyplay.webview

import dev.anyplay.webview.player.*
import org.junit.Assert.*
import org.junit.Test

class PlayerOptionsTest {
    @Test fun pausePolicy() {
        for (subtitles in listOf(false,true)) {
            assertEquals(subtitles,pauseForMenu(null,subtitles))
            assertEquals(subtitles,pauseForMenu("Subtitles only",subtitles))
            assertFalse(pauseForMenu("Never",subtitles))
            assertTrue(pauseForMenu("Always",subtitles))
        }
    }

    @Test fun boostStartsAboveHardwareMaximum() {
        for (i in 0..100) assertEquals(volumeStep(i,0,15) { it.toDouble() },playbackStep(i,0,15) { it.toDouble() })
        var last = 0.0
        for (i in 101..200) {
            val step = playbackStep(i,0,15) { error("Software only") }
            assertEquals(15,step.index)
            assertTrue(step.gainDb>last)
            last = step.gainDb
        }
        assertEquals(6.0206,last,.0001)
        assertEquals(last,boostGain(250),0.0)
    }

    @Test fun folderTypesAndDefaults() {
        assertEquals("mpv.conf",folderEntry(MpvFolder.Config,"","mpv.conf"))
        assertEquals("input.conf",folderEntry(MpvFolder.Config,"","input.conf"))
        assertNull(folderEntry(MpvFolder.Lua,"","mpv.conf"))
        for (kind in MpvFolder.values()) {
            assertEquals("my_tool.lua",folderEntry(kind,"scripts","my_tool.lua"))
            assertEquals("my_tool.lua",folderEntry(kind,"","my_tool.lua"))
            assertEquals("script-opts/tool.conf",folderEntry(kind,"script-opts","tool.conf"))
        }
    }

    @Test fun ignoreUnknownOrUnsafeEntries() {
        for (bad in listOf("../evil.lua","a/b.lua","anyplay_skip.lua","video.mp4","test.lua.txt","a".repeat(81)+".lua"))
            assertNull(folderEntry(MpvFolder.Config,"",bad))
        assertNull(folderEntry(MpvFolder.Config,"scripts","mpv.conf"))
        assertNull(folderEntry(MpvFolder.Config,"script-opts","../x.conf"))
        assertNull(folderEntry(MpvFolder.Config,"script-opts","test.lua"))
    }
}
