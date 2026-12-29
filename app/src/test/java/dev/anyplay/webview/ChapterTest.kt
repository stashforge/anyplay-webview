package dev.anyplay.webview

import dev.anyplay.webview.player.*
import org.junit.Assert.*
import org.junit.Test

class ChapterTest {
    private val chapters = listOf(Chapter(0.0,"Intro"),Chapter(12.5,"Main"),Chapter(90.0,"Credits"))
    @Test fun markersUseMediaDurationAndExcludeEndpoints() {
        assertEquals(listOf(0.125f,0.9f),chapterMarks(chapters,100.0))
        assertEquals(listOf(0.25f),chapterMarks(chapters,50.0))
        assertTrue(chapterMarks(chapters,12.5).isEmpty())
        assertTrue(chapterMarks(chapters,0.0).isEmpty())
        assertTrue(chapterMarks(emptyList(),100.0).isEmpty())
    }
    @Test fun currentChangesAtExactBoundary() {
        assertEquals(0,currentChapter(chapters,12.49))
        assertEquals(1,currentChapter(chapters,12.5))
        assertEquals(-1,currentChapter(chapters.drop(1),1.0))
        assertEquals(-1,currentChapter(emptyList(),0.0))
    }
    @Test fun mergeRespectsEmbeddedTitlesAndMediaBounds() {
        val extra = listOf(Chapter(12.5001,"Opening"),Chapter(6.0,"Preview"),Chapter(100.0,"Outro"))
        assertEquals(listOf(chapters[0],extra[1],chapters[1],chapters[2]),mergeChapters(chapters,extra,100.0))
        assertEquals(chapters,mergeChapters(chapters,emptyList(),0.0))
    }
    @Test fun skipsOnlyExplicitBoundedOpeningsAndEndings() {
        val points = listOf(Chapter(0.0,"Intro"), Chapter(10.0,"OP"), Chapter(100.0,"Episode"),
            Chapter(500.0,"Ending"), Chapter(540.0,"After credits"))
        val ranges = org.json.JSONArray(skipRanges(points,600.0))
        assertEquals(2,ranges.length())
        assertEquals(100,ranges.getJSONArray(0).getInt(1))
        assertEquals(540,ranges.getJSONArray(1).getInt(1))
        assertEquals("[]",skipRanges(listOf(Chapter(0.0,"Opening"),Chapter(500.0,"ED")),600.0))
        assertEquals("[]",skipRanges(points,0.0))
    }
}
