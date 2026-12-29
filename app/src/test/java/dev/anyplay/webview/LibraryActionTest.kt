package dev.anyplay.webview

import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryActionTest {
    @Test fun toolbarKeepsFiveFixedCommands() {
        assertEquals(listOf("Cut","Copy","Share","Delete","More"),
            LibraryAction.toolbar.map { it.command })
    }

    @Test fun shortCaptionsKeepExplicitCommands() {
        assertEquals("Mark watched" to "Mark watched", LibraryAction.WATCHED.run { caption to command })
        assertEquals("Mark unwatched" to "Mark unwatched", LibraryAction.UNWATCHED.run { caption to command })
        assertEquals("Queue" to "Add to queue", LibraryAction.QUEUE.run { caption to command })
    }
}
