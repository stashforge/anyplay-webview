package dev.anyplay.webview

import org.junit.Assert.*
import org.junit.Test

class SettingsIndexTest {
    private val index = settingsIndex()
    private fun row(key: String) = index.single { it.key==key }

    @Test fun entriesHaveUniqueDestinations() {
        assertEquals(index.size,index.distinctBy { it.page to it.key }.size)
        assertTrue(index.all { it.section.isNotBlank() && it.title.isNotBlank() })
    }

    @Test fun nestedSearchIncludesAliasesValuesAndSections() {
        assertTrue(row("Edge").score("subs outline color","")>=0)
        assertTrue(row("alang").score("audio telugu","Telugu")>=0)
        assertTrue(row("external").score("SRT","")>=0)
        assertTrue(row("boostLimit").score("volume 175","")>=0)
        assertTrue(row("Size").score("text size","")<row("Size").score("subtitle",""))
        assertEquals(-1,row("swipe").score("volume outline",""))
    }

    @Test fun navigationCanRevealPrerequisites() {
        assertEquals("Volume boost",row("rememberBoost").dependency)
        assertEquals("Subtitle background",row("Opacity").dependency)
        assertEquals("Outline",row("Edge").dependency)
    }

    @Test fun tracksShareOneBreakpointAcrossLabels() {
        assertFalse(sliderInline(288,1f))
        assertTrue(sliderInline(328,1f))
        assertTrue(sliderInline(361,1.3f))
        assertFalse(sliderInline(361,1.5f))
    }

    @Test fun quickPaletteRetainsTheActivePresetAndSpaceForCustom() {
        val names = listOf("White","Black","Yellow","Cyan","Green","Blue","Red")
        assertEquals(names.take(6),quickColours(names,null))
        assertEquals(names.take(6),quickColours(names,"Custom"))
        assertEquals(names.take(5)+"Red",quickColours(names,"Red"))
    }

    @Test fun revealOnlyClippedRowsAndKeepSwitchVisible() {
        assertEquals(0,revealDistance(90,295,300,16))
        assertEquals(0,revealDistance(90,300,300,16))
        assertEquals(36,revealDistance(90,320,300,16))
        assertEquals(20,revealDistance(20,470,300,16))
        assertEquals(0,revealDistance(-10,410,300,16))
    }

    @Test fun eachPageHasOneDescribedCategory() {
        val names = settingsCategories.map { it.title }
        assertEquals(names.distinct(),names)
        assertEquals(index.map { it.page }.toSet(), names.toSet())
        assertTrue(settingsCategories.all { it.detail.isNotBlank() && it.group.isNotBlank() })
    }

    @Test fun appearanceAndDescriptionsAreSearchable() {
        assertTrue(row("amoled").score("pure black","")>=0)
        assertTrue(row("pauseMenus").score("panel pauses","")>=0)
    }
}
