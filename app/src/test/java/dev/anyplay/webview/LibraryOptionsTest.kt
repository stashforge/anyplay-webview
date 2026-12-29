package dev.anyplay.webview

import org.junit.Assert.*
import org.junit.Test

class LibraryOptionsTest {
    @Test fun stretchIsSymmetricBoundedAndSettles() {
        for (travel in listOf(-300f,100f,300f)) {
            assertEquals(0f,segmentStretch(0f,travel,100f),.001f)
            assertEquals(12.5f,segmentStretch(.5f,travel,100f),.001f)
            assertEquals(0f,segmentStretch(1f,travel,100f),.001f)
        }
        assertEquals(1f,segmentStretch(.5f,2f,100f),.001f)
    }
    @Test fun chipsWrapOnlyWhenTheNextChipDoesNotFit() {
        val widths = listOf(80,90,110,100,95,85)
        assertArrayEquals(booleanArrayOf(false,false,false,false,false,false),chipLineStarts(widths,600,8))
        assertArrayEquals(booleanArrayOf(false,false,false,false,false,true),chipLineStarts(widths,599,8))
        assertArrayEquals(booleanArrayOf(false,false,false,true,false,false),chipLineStarts(widths,300,8))
        assertArrayEquals(booleanArrayOf(false,true,true),chipLineStarts(listOf(85,105,100),180,8))
    }

    @Test fun rollFollowsSortPositionThenDirection() {
        val name = LibraryView()
        val size = name.copy(sort="Size")
        assertTrue(size.rollForwardFrom(name))
        assertFalse(name.rollForwardFrom(size))
        assertTrue(name.copy(descending=true).rollForwardFrom(name))
        assertFalse(name.rollForwardFrom(name.copy(descending=true)))
    }

    @Test fun resetUsesFoldersListAndAscendingName() {
        assertEquals(LibraryView("Folders","Name",false,false),LibraryView())
        assertEquals(6,detailLabels.size)
    }

    @Test fun sortChangesPreserveDirection() {
        val descending = LibraryView(descending=true)
        val order = listOf("Name","Duration","Date added","Size")
        assertEquals(listOf("Z–A","Longest","Newest","Largest"),order.map { descending.copy(sort=it).directionLabel() })
        assertEquals(listOf("A–Z","Shortest","Oldest","Smallest"),order.map { LibraryView(sort=it).directionLabel() })
    }

    @Test fun shorterActiveChipCanFillAnEarlierGap() {
        val widths = listOf(276,323,343,287,323,214)
        val enabled = listOf(true,true,true,true,true,false)
        val order = packChips(widths,enabled,970,22)
        assertEquals(5,order.last())
        assertEquals(1,chipLineStarts(order.map(widths::get),970,22).count { it })
        assertEquals(order,packChips(widths,enabled,970,22))
    }
}
