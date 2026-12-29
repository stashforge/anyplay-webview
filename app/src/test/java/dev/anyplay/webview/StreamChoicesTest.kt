package dev.anyplay.webview.player

import org.junit.Assert.*
import org.junit.Test

class StreamChoicesTest {
    private val menu = MenuItems(listOf("[Softsub] Vidstream-2 (1080P) HLS ✓",
        "[Softsub] HD-2 (1080P) HLS ✓", "[Softsub] HD-2 (Auto) HLS ✓",
        "[Softsub] Vidstream-2 (Auto) HLS ✓"),0)

    @Test fun groupPreservesMetadataAndWireOrder() {
        val groups = menu.copy(current=1,details=listOf("1920×1080")).groups(listOf(1 to "1080p",2 to "720p"),1,1080)
        assertTrue(groups.first().active)
        assertTrue(groups.first().choices.items.any { it.label == "Sub - 720p" })
        assertEquals(listOf(0,3),groups.last().choices.items.map { it.index })
        assertEquals("1920×1080",groups.last().choices.items.first().detail)
    }

    @Test fun sameMirrorDifferentTracksKeepTheirIndexes() {
        val grouped = MenuItems(listOf("[Softsub] HD (720p)", "[Dub] HD (720p)", "[Softsub] HD (1080p)"),1)
            .groups(emptyList(),null,720).single()
        assertEquals("HD",grouped.name)
        assertEquals("Dub - 720p",grouped.choices.current)
        assertEquals(listOf(1,0,2),grouped.choices.items.map { it.index })
    }

    @Test fun sameSourceQualityKeepsWireIndex() {
        val sources = menu.sources()
        assertEquals(listOf("[Softsub] Vidstream-2 HLS","[Softsub] HD-2 HLS"), sources.items.map { it.label })
        val quality = menu.qualities(listOf(1 to "1080p"),1,1080)
        assertEquals("1080p",quality.current)
        assertEquals(listOf(0,3),quality.items.map { it.index })
        assertEquals(2,menu.copy(current=3).sources().items[1].index)
    }

    @Test fun nativeAndSingleHeight() {
        val native = menu.qualities(listOf(1 to "1080p",2 to "850p"),2,850)
        assertEquals("850p",native.current)
        assertEquals("1",native.items.first { it.label == "1080p" }.videoId)
        val adaptive = menu.copy(current=3).qualities(listOf(1 to "1080p",2 to "850p"),2,850)
        assertEquals("auto",adaptive.items.first { it.label == "Auto" }.videoId)
        assertEquals("1080p",MenuItems().qualities(emptyList(),null,1080).current)
        assertEquals("Auto",menu.copy(current=3).qualities(listOf(1 to "1080p"),1,1080).current)
    }

    @Test fun skipOnlyExplicitUnknown() {
        assertTrue(unknownStreamTrack("und"," Unknown "))
        assertFalse(unknownStreamTrack("eng","Unknown"))
        assertFalse(unknownStreamTrack(null,"English"))
        assertFalse(unknownStreamTrack(null,null))
        assertEquals("Subtitle Track #1",trackLabel("und","Unknown","Subtitle",1))
    }

    @Test fun progressNeedsRealDuration() {
        assertNull(playbackFraction(30.0,0.0))
        assertEquals(.25f,playbackFraction(30.0,120.0))
    }
}
