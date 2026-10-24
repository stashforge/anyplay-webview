package dev.anyplay.webview.protocol

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

fun readBounded(source: InputStream, limit: Int): ByteArray {
    val result = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = source.read(buffer, 0, minOf(buffer.size, limit - result.size() + 1))
        if (count < 0) return result.toByteArray()
        if (count == 0) throw IOException("Invalid pipe read")
        if (result.size() + count > limit) throw IOException("Result exceeds size limit")
        result.write(buffer, 0, count)
    }
}
