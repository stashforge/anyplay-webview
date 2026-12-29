package dev.anyplay.webview

import org.junit.Assert.*
import org.junit.Test

class FolderVisibilityTest {
    @Test fun mixedSelectionChangesOnlySelectedFolders() {
        val rules = FolderVisibility(setOf("A","C"),listOf("A","B"))
        assertEquals(1,rules.hidden)
        assertEquals(setOf("A","B","C"),rules.update(true))
        assertEquals(setOf("C"),rules.update(false))
    }

    @Test fun childCannotUnhideParentOrSiblings() {
        val rules = FolderVisibility(setOf("Movies"),listOf("Movies/Shorts"))
        assertFalse(rules.canEdit)
        assertTrue(rules.hasInherited)
        assertEquals(setOf("Movies"),rules.update(false))
    }

    @Test fun explicitlySelectedParentAndChildCanBothBeRestored() {
        val rules = FolderVisibility(setOf("A","A/B","A/C"),listOf("A","A/B"))
        assertEquals(setOf("A/C"),rules.update(false))
    }
}
