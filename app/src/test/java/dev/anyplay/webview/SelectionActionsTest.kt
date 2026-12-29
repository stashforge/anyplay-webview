package dev.anyplay.webview

import org.junit.Assert.assertEquals
import org.junit.Test

class SelectionActionsTest {
    private val entry = LibraryEntry(1,"Episode.02.mp4","Movies",0,0,0)

    @Test fun singleVideoKeepsDotsInTitleAndMovesTypeToMetadata() {
        assertEquals(SelectionHeader("Episode.02","MP4"),selectionHeader(entry,"",1))
        assertEquals(SelectionHeader("Clip","Video"),selectionHeader(entry.copy(name="Clip"),"",1))
    }

    @Test fun folderNameAndMultiSelectionUseVideoCounts() {
        assertEquals(SelectionHeader("Season.02","1 video"),
            selectionHeader(entry.copy(name="Season.02",count=1),"",1))
        assertEquals(SelectionHeader("2/28 selected","6 videos"),selectionHeader(null,"2/28 selected",6))
    }

    @Test fun mixedSelectionOffersBothWatchActions() {
        assertEquals(WatchAction.MARK,watchAction(2,0))
        assertEquals(WatchAction.CLEAR,watchAction(2,2))
        assertEquals(WatchAction.BOTH,watchAction(2,1))
    }
}
