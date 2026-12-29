package dev.anyplay.webview

import org.junit.Assert.*
import org.junit.Test

class ColorParserTest {
    @Test fun formatRoundTrips() {
        val random=java.util.Random(71)
        val colors=listOf(0,0xffffff,0xff0000,0x00ff00,0x0000ff,0xcba6f7,0x101010,0x010203)+List(50) { random.nextInt() }
        for(format in ColorFormat.entries) for(rgb in colors) {
            val color=rgb or -0x1000000
            val value=ColorParser.format(color,format)
            assertEquals("$format $value",color,ColorParser.parse(value,format)?.second)
        }
    }
    @Test fun explicitNotationAndAlpha() {
        fun hex(value:String)=ColorParser.parse(value)?.second?.let { ColorParser.format(it) }
        assertEquals("#AABBCC",hex("#abc8"))
        assertEquals("#123456",hex("#12345680"))
        assertEquals("#123456",hex("0x80123456"))
        assertEquals("#FF0000",hex("rgb(100% 0% 0% / 30%)"))
        assertEquals("#00FF00",hex("hsla(120deg, 100%, 50%, 0.4)"))
        assertEquals("#00FFFF",hex("hwb(.5turn 0% 0%)"))
        assertEquals("#0000FF",hex("hsb(240, 100%, 100%)"))
        assertEquals("#FF0000",hex("cmyk(0%,100%,100%,0%)"))
        assertEquals("#FF0000",hex("oklch(62.7955% 0.257683 29.2339)"))
        assertEquals("#FF0000",hex("lab(54.2917 80.8125 69.8851)"))
        assertEquals("#FF8000",hex("color(srgb 1 0.5 0)"))
    }
    @Test fun malformedInputCannotApply() {
        for(s in listOf("#12","rgb(NaN 0 1)","rgb(256,0,0)","rgba(1,2,3,7)","hsl(20 120% 10%)",
            "rgb(1,2,3)junk","lab(10 3 NaN)","oklch(.5 -1 90)","1,2,3,garbage"))
            assertNull(s,ColorParser.parse(s))
    }
}
