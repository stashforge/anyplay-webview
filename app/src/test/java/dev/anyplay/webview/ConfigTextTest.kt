package dev.anyplay.webview

import org.junit.Assert.*
import org.junit.Test

class ConfigTextTest {
    @Test fun searchCyclesAndIgnoresCase() {
        val source = "RIGHT seek 10\nLEFT SEEK -10"
        assertEquals(6,nextMatch(source,"seek",0))
        assertEquals(19,nextMatch(source,"seek",10))
        assertEquals(6,nextMatch(source,"seek",23))
        assertEquals(-1,nextMatch(source,"",0))
        assertEquals(-1,nextMatch(source,"pause",0))
    }
    @Test fun restrictNewScriptsToSafeNames() {
        assertEquals("intro-1.lua",scriptName("intro-1"))
        assertEquals("intro.lua",scriptName("intro.lua"))
        for (name in listOf("../a","anyplay_skip","anyplay_skip.lua","", "a".repeat(81))) {
            assertNull(scriptName(name))
        }
    }
    @Test fun shortcutsMatchFormat() {
        assertTrue("=" in editorKeys("mpv.conf"))
        assertTrue("seek " in editorKeys("input.conf"))
        assertTrue("--" in editorKeys(null))
    }
}
