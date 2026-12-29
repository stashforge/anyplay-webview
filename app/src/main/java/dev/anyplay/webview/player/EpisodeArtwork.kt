package dev.anyplay.webview.player

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.LruCache
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.URI
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection

/** Only drawn List rows request artwork. Never resolve video URLs or reuse media headers. */
internal object EpisodeArtwork {
    private val workers = Executors.newFixedThreadPool(2)
    private val cache = object : LruCache<String, Bitmap>(6 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    fun load(view: android.view.View, url: String, done: (Bitmap) -> Unit) {
        cache.get(url)?.let { done(it); return }
        workers.execute {
            if (!view.isAttachedToWindow) return@execute
            val bitmap = cache.get(url) ?: runCatching { fetch(url) }.getOrNull() ?: return@execute
            cache.put(url, bitmap)
            view.post { if (view.isAttachedToWindow) done(bitmap) }
        }
    }

    private fun fetch(url: String): Bitmap? {
        val uri = URI(url)
        if (uri.scheme != "https" || uri.host.isNullOrEmpty() || uri.userInfo != null ||
            uri.port !in listOf(-1,443)) return null
        if (InetAddress.getAllByName(uri.host).any {
            it.isAnyLocalAddress || it.isLoopbackAddress || it.isSiteLocalAddress ||
                it.isLinkLocalAddress || it.isMulticastAddress || (it.address[0].toInt() and 0xfe) == 0xfc && it.address.size == 16
        }) return null
        val connection = uri.toURL().openConnection() as HttpsURLConnection
        val bytes = try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 4000
            connection.readTimeout = 5000
            if (connection.responseCode != 200 || connection.contentType?.startsWith("image/") != true) return null
            connection.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val chunk = ByteArray(8192)
                while (true) {
                    val n = input.read(chunk)
                    if (n < 0) break
                    if (out.size() + n > 2 * 1024 * 1024) return null
                    out.write(chunk, 0, n)
                }
                out.toByteArray()
            }
        } finally { connection.disconnect() }
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        if (opts.outWidth !in 1..8192 || opts.outHeight !in 1..8192) return null
        opts.inJustDecodeBounds = false
        opts.inSampleSize = 1
        while (maxOf(opts.outWidth, opts.outHeight) / opts.inSampleSize > 384) opts.inSampleSize *= 2
        val source = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
        val result = Bitmap.createBitmap(192,108,Bitmap.Config.ARGB_8888)
        val scale = maxOf(192f/source.width,108f/source.height)
        val shader = android.graphics.BitmapShader(source, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP)
        shader.setLocalMatrix(android.graphics.Matrix().apply {
            setScale(scale,scale)
            postTranslate((192-source.width*scale)/2,(108-source.height*scale)/2)
        })
        Canvas(result).drawRoundRect(RectF(0f,0f,192f,108f),22f,22f,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.shader = shader })
        return result
    }
}
