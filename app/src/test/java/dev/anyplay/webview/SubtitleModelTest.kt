package dev.anyplay.webview

import java.nio.ByteBuffer
import org.junit.Assert.*
import org.junit.Test

class SubtitleModelTest {
    @Test fun captionFontReadsWindowsMetricsInEitherTableOrder() {
        for (headFirst in listOf(true, false)) {
            val head = if (headFirst) 44 else 122
            val os2 = if (headFirst) 64 else 44
            val table = ByteBuffer.allocate(142)
            table.putShort(4, 2)
            table.putInt(12, 0x68656164).putInt(20, head).putInt(24, 20)
            table.putInt(28, 0x4f532f32).putInt(36, os2).putInt(40, 78)
            table.putShort(head + 18, 1000)
            table.putShort(os2 + 74, 1124).putShort(os2 + 76, 395)
            assertEquals(1000f / 1519, captionEmRatio { table.array().inputStream() }, .0001f)
        }
        assertEquals(1f, captionEmRatio { byteArrayOf().inputStream() }, .0001f)
    }

    @Test fun plainAndAuthoredDefaults() {
        val options = CaptionStyle().options()
        assertEquals("no",options["sub-ass-override"])
        assertEquals("outline-and-shadow",options["sub-border-style"])
        assertEquals("#FFFFFFFF",options["sub-color"])
        assertEquals("force",CaptionStyle(respect=false).options()["sub-ass-override"])
    }
    @Test fun boxUsesArgbAndShadowReturns() {
        val style = CaptionStyle(opacity=50,box=0xff113355.toInt(),shadow=6,shade=0xffaabbcc.toInt())
        assertEquals("#80113355",style.options()["sub-back-color"])
        assertEquals("background-box",style.options()["sub-border-style"])
        assertEquals("#FFAABBCC",style.copy(opacity=0).options()["sub-back-color"])
        assertEquals("6",style.copy(opacity=0).options()["sub-shadow-offset"])
    }
    @Test fun configAccountsForAliasesAndNegations() {
        assertEquals(setOf("sub-scale","sub-outline-size","sub-bold","sid"),
            configSubtitleKeys("# sub-pos=80\n sub-scale = 1.1\nsub-border-size=3\nno-sub-bold\nsid=no\nvo=gpu"))
    }
    @Test fun siblingNamesAndLanguages() {
        for (name in listOf("Part.1.srt","part.1.EN.ass","Part.1.hi.ssa","Part.1.eng.forced.VTT"))
            assertTrue(sidecarMatches("Part.1.mp4",name))
        for (name in listOf("Part.10.srt","Part.1.srt.exe","Part.srt"))
            assertFalse(sidecarMatches("Part.1.mp4",name))
        assertTrue(languageMatches("en","ENG.forced"))
        assertTrue(languageMatches("te","tel"))
        assertEquals("eng.forced",sidecarTags("It.mp4","It.eng.forced.srt"))
        assertEquals("",sidecarTags("It.mp4","It.srt"))
        assertFalse(languageMatches("en","ben"))
    }
    @Test fun importedFontUsesNameTable() {
        val name = "Example Sans".toByteArray(Charsets.UTF_16BE)
        val bytes = ByteBuffer.allocate(46+name.size)
        bytes.putInt(0x4f54544f).putShort(1).position(12)
        bytes.putInt(0x6e616d65).putInt(0).putInt(28).putInt(18+name.size)
        bytes.putShort(0).putShort(1).putShort(18)
        bytes.putShort(3).putShort(1).putShort(0x409).putShort(1).putShort(name.size.toShort()).putShort(0).put(name)
        assertEquals("Example Sans",fontFamily(bytes))
        assertTrue(runCatching { fontFamily(ByteBuffer.allocate(10)) }.isFailure)
    }
}
