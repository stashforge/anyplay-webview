package dev.anyplay.webview

import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryIndexTest {
    private val videos = listOf(
        LibraryEntry(1,"B","Phone/TV",10,1,100),
        LibraryEntry(2,"A","Phone/TV/Season",20,3,80),
        LibraryEntry(3,"C","Card/TV",15,2,90)
    )
    @Test fun emptySearchDoesNotDisplayTheLibrary() {
        for (mode in listOf("Folders","Tree","Library")) {
            assertEquals(emptyList<LibraryEntry>(),searchLibrary(videos,mode,"   ","Name",false))
        }
    }

    @Test fun globalSearchFindsFilesAndFoldersWithoutReturningUnrelatedChildren() {
        assertEquals(listOf("Card/TV","Phone/TV"),
            searchLibrary(videos,"Library","tv","Name",false).map { it.path }.sorted())
        assertEquals(2L,searchLibrary(videos,"Folders","a","Name",false).single { it.count == 0 }.id)
        assertEquals(3L,searchLibrary(videos,"Tree","C","Name",false).single { it.count == 0 }.id)
    }

    @Test fun foldersAreDistinct() {
        val folders = libraryRows(videos,"Folders",null,"","Date added",true)
        assertEquals(listOf("Phone/TV/Season","Card/TV","Phone/TV"),folders.map { it.path })
        assertEquals(1L, libraryRows(videos,"Folders","Phone/TV","","Name",false).single().id)
    }
    @Test fun treeGroupsDescendantsAndKeepsFiles() {
        val root = libraryRows(videos,"Tree",null,"","Duration",true)
        assertEquals(listOf(2,1),root.map { it.count })
        assertEquals(listOf("Season","B"),libraryRows(videos,"Tree","Phone/TV","","Name",false).map { it.name })
        assertEquals("Season",libraryRows(videos,"Tree",null,"season","Name",false).single().name)
    }
    @Test fun filenameSearchReturnsPlayableItemsBeforeFolderMatches() {
        val items = listOf(LibraryEntry(10,"Blue_Moon.mkv","Phone/Blue",20,3,8),
            LibraryEntry(11,"Trailer.mp4","Phone/Blue",10,2,3))
        for (mode in listOf("Tree","Folders")) {
            val matches = libraryRows(items,mode,null,"blue","Name",false)
            assertEquals(listOf(10L,-1L),matches.map { it.id })
            assertEquals(2,matches.last().count)
            assertEquals(10L,libraryRows(items,mode,null," moon  BLUE ","Name",false).single().id)
        }
    }
    @Test fun searchRespectsFolderBoundaries() {
        assertEquals(listOf(2L),libraryRows(videos,"Tree","Phone/TV","a","Name",false).filter { it.count == 0 }.map { it.id })
        assertEquals(0,libraryRows(videos,"Folders","Phone/TV","a","Name",false).size)
        assertEquals(0,libraryRows(videos,"Tree","Phone","c","Name",false).size)
    }
    @Test fun sizeAndNameOrdering() {
        assertEquals(listOf("A","C","B"),libraryRows(videos,"Library",null,"","Size",false).map { it.name })
        assertEquals(listOf("C","B","A"),libraryRows(videos,"Library",null,"","Name",true).map { it.name })
    }
    @Test fun shortsRequireKnownDurationAndPortraitDisplay() {
        assertEquals(true,isShortVideo(180000,720,1280,0))
        assertEquals(true,isShortVideo(90000,1280,720,270))
        assertEquals(false,isShortVideo(180001,720,1280,0))
        assertEquals(false,isShortVideo(6000,720,1280,90))
        assertEquals(false,isShortVideo(0,720,1280,0))
        assertEquals(false,isShortVideo(1000,0,1280,0))
    }
}
