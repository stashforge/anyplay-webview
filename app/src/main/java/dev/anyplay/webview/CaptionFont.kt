package dev.anyplay.webview

import java.io.DataInputStream
import java.io.InputStream

/** Android Paint sizes the em square. libass normalizes it to the font's Windows
 * ascent + descent. Read only those two table entries, once per preview font. */
internal fun captionEmRatio(open: () -> InputStream): Float = runCatching {
    DataInputStream(open().buffered()).use { input ->
        input.readInt()
        val count = input.readUnsignedShort()
        require(count in 1..4095)
        input.skipBytes(6)
        val fields = mutableListOf<Pair<Int, Boolean>>()
        repeat(count) {
            val tag = input.readInt()
            input.readInt()
            val start = input.readInt()
            val length = input.readInt()
            when (tag) {
                0x68656164 -> if (length >= 20) fields.add(start + 18 to true) // head.unitsPerEm
                0x4f532f32 -> if (length >= 78) fields.add(start + 74 to false) // OS/2.usWinAscent
            }
        }
        var cursor = 12 + count * 16
        var em = 0
        var height = 0
        for ((offset, isEm) in fields.sortedBy { it.first }) {
            require(offset >= cursor && input.skipBytes(offset - cursor) == offset - cursor)
            if (isEm) em = input.readUnsignedShort()
            else height = input.readUnsignedShort() + input.readUnsignedShort()
            cursor = offset + if (isEm) 2 else 4
        }
        require(em in 16..16384 && height > 0)
        (em.toFloat() / height).takeIf { it in 0.1f..2f } ?: 1f
    }
}.getOrDefault(1f)
