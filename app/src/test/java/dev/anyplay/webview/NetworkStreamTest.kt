package dev.anyplay.webview

import org.junit.Assert.*
import org.junit.Test

class NetworkStreamTest {
    @Test fun allowsOnlyHttpAndHttpsWithValidHost() {
        assertEquals("https://example.com/video.mp4", validateNetworkUrl("  https://example.com/video.mp4  "))
        assertEquals("http://192.168.1.5:8080/live.m3u8", validateNetworkUrl("http://192.168.1.5:8080/live.m3u8"))
        assertNull(validateNetworkUrl(""))
        assertNull(validateNetworkUrl("file:///sdcard/video.mp4"))
        assertNull(validateNetworkUrl("content://media/external/video/1"))
        assertNull(validateNetworkUrl("fd://3"))
        assertNull(validateNetworkUrl("ftp://example.com/file.mp4"))
        assertNull(validateNetworkUrl("https://"))
        assertNull(validateNetworkUrl("https://example.com/a\nb"))
    }

    @Test fun sanitizesControlCharactersInHeaders() {
        assertEquals("https://ref.example/", sanitizeHeaderValue(" https://ref.example/\r\nX-Evil: 1 ".substringBefore("\r")))
        assertEquals("MyAgent/1.0evil", sanitizeHeaderValue("MyAgent/1.0\r\nevil"))
    }
}
