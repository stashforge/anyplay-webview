package dev.anyplay.webview.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.media.ThumbnailUtils
import android.net.Uri
import android.os.Build
import android.util.Size

internal const val ART_SIZE = 480

// Ignore the outer bars. A single non-black pixel can still be a fade or a white flash.
internal fun Bitmap.hasPicture(): Boolean {
    var visible = 0
    for (y in 1..9) for (x in 1..9) {
        val color = getPixel(width*x/10, height*y/10)
        val r = color shr 16 and 255
        val g = color shr 8 and 255
        val b = color and 255
        if (maxOf(r,g,b) > 24 && minOf(r,g,b) < 228) visible++
    }
    return visible >= 10
}

private fun decodeCover(bytes: ByteArray): Bitmap? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true; inSampleSize = 1 }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    if (options.outWidth <= 0 || options.outHeight <= 0) return null
    options.inJustDecodeBounds = false
    while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > ART_SIZE * 2) {
        options.inSampleSize *= 2
    }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
}

private fun MediaMetadataRetriever.artwork(): Bitmap? {
    runCatching { embeddedPicture?.let(::decodeCover) }.getOrNull()?.let { return it }
    val durationMs = extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
    // Next Player's default thumbnail position is 33%. Try other scenes only on failure.
    val times = if (durationMs > 0) listOf(33, 15, 65).map { durationMs * it * 10L } else listOf(-1L)
    for (timeUs in times) {
        if (Thread.currentThread().isInterrupted) return null
        val frame = runCatching {
            getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, ART_SIZE, ART_SIZE)
        }.getOrNull() ?: continue
        if (frame.hasPicture()) return frame
        frame.recycle()
    }
    return null
}

internal fun loadPlaybackThumbnail(context: Context, uri: Uri): Bitmap? {
    val image = runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            retriever.artwork()
        } finally {
            retriever.release()
        }
    }.getOrNull()
    if (Thread.currentThread().isInterrupted) return null
    val source = image ?: if (Build.VERSION.SDK_INT >= 29) runCatching {
        context.contentResolver.loadThumbnail(uri, Size(ART_SIZE, ART_SIZE), null)
    }.getOrNull()?.takeIf { it.hasPicture() } else null
    return source?.let { ThumbnailUtils.extractThumbnail(it, ART_SIZE, ART_SIZE) }
}
