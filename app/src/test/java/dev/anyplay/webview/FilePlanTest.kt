package dev.anyplay.webview

import org.junit.Assert.*
import org.junit.Test

class FilePlanTest {
    @Test fun renameKeepsOnlyTheFinalVideoExtensionFixed() {
        assertEquals("episode.01" to ".MP4",renameParts("episode.01.MP4",false))
        assertEquals("series.01" to "",renameParts("series.01",true))
        assertEquals(".hidden" to "",renameParts(".hidden",false))
        assertEquals("clip" to "",renameParts("clip",false))
    }
    @Test fun parentSelectionDoesNotIncludeSimilarlyNamedSiblings() {
        assertEquals(listOf("primary:Movies","primary:Movies2","CARD:Movies"),
            rootsOnly(listOf("primary:Movies/A","primary:Movies","primary:Movies2","CARD:Movies")))
        assertTrue("primary:Movies/A".inside("primary:"))
        assertFalse("primary:Movies/A".inside("primary:Movie"))
    }
    @Test fun namesAndConflicts() {
        for (name in listOf(".", "..", "a/b", "a\\b", "", " / ", "x:y")) assertFalse(validLeaf(name))
        assertTrue(validLeaf("Episode 1.mp4"))
        assertEquals("Movie (2).mp4",alternative("Movie.mp4",setOf("movie (1).MP4")))
        assertEquals("Movies (1)",alternative("Movies",emptySet()))
    }
    @Test fun subtitlesMatchLanguageTagsAndExactStem() {
        assertTrue(subtitleFor("Episode.1.mp4","Episode.1.en.forced.SRT"))
        assertTrue(subtitleFor("Episode.1.mp4","episode.1.ass"))
        assertFalse(subtitleFor("Episode.1.mp4","Episode.10.srt"))
        assertFalse(subtitleFor("Episode.1.mp4","Episode.1.txt"))
    }
    @Test fun treeAggregatesBadgesAndUsesRealVolumeId() {
        val files = listOf(
            LibraryEntry(1,"one","Card/A/B",15,1,1,documentId="AA-BB:A/B/one",unwatched=1),
            LibraryEntry(2,"two","Card/A",15,1,1,documentId="AA-BB:A/two"))
        val row = libraryRows(files,"Tree","Card","","Name",false).single()
        assertEquals("AA-BB:A",row.documentId)
        assertEquals(1,row.unwatched)
        assertEquals(30L,row.duration)
    }
}
