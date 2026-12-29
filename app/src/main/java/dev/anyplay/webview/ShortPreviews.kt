package dev.anyplay.webview

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Size
import android.widget.ImageView
import java.util.concurrent.Executors
import java.util.concurrent.Future

/** Cache one page on each side. All ownership and binding changes happen on the UI thread. */
internal class ShortPreviews(private val context: Context) {
    private class Slot {
        var bitmap: Bitmap? = null
        var job: Future<*>? = null
    }
    private val slots = mutableMapOf<Long,Slot>()
    private val targets = mutableMapOf<ImageView,Long>()
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newFixedThreadPool(2)

    fun prepare(clips: List<LibraryEntry>, index: Int) {
        val window = previewWindow(clips.size,index).map { clips[it] }
        val keep = window.map { it.id }
        for (id in slots.keys - keep.toSet()) slots.remove(id)?.job?.cancel(true)
        for (clip in window) {
            if (clip.id in slots) continue
            val slot = Slot()
            slots[clip.id] = slot
            slot.job = worker.submit {
                val frame = read(clip)
                main.post {
                    if (slots[clip.id] !== slot) return@post
                    slot.bitmap = frame
                    targets.forEach { (view,id) -> if (id == clip.id) render(view,frame) }
                }
            }
        }
    }

    private fun read(clip: LibraryEntry): Bitmap? {
        val uri = clip.mediaUri()
        val resolver = context.contentResolver
        val frame = runCatching {
            val reader = MediaMetadataRetriever()
            try {
                reader.setDataSource(context,uri)
                // Some clips start with a black fade. Prefer the opening frame when usable.
                val first = reader.getScaledFrameAtTime(0,MediaMetadataRetriever.OPTION_CLOSEST_SYNC,540,1080)
                if (first != null && hasPicture(first)) first
                else reader.getScaledFrameAtTime(-1,MediaMetadataRetriever.OPTION_CLOSEST_SYNC,540,1080) ?: first
            } finally { reader.release() }
        }.getOrNull()
        return frame ?: runCatching {
            if (Build.VERSION.SDK_INT >= 29) resolver.loadThumbnail(uri,Size(540,1080),null)
            else MediaStore.Video.Thumbnails.getThumbnail(resolver,clip.id,1,null)
        }.getOrNull()
    }

    private fun hasPicture(frame: Bitmap): Boolean {
        for (x in 1..7) for (y in 1..7) {
            val pixel = frame.getPixel(frame.width*x/8,frame.height*y/8)
            if (android.graphics.Color.red(pixel) + android.graphics.Color.green(pixel) +
                android.graphics.Color.blue(pixel) > 72) return true
        }
        return false
    }

    private fun render(view: ImageView, bitmap: Bitmap?) {
        if (bitmap != null) {
            view.setImageBitmap(bitmap)
            view.setBackgroundColor(android.graphics.Color.BLACK)
        } else {
            view.setImageDrawable(null)
            val icon = requireNotNull(context.getDrawable(R.drawable.ms_video_library)).mutate()
            icon.alpha = 96
            view.background = android.graphics.drawable.LayerDrawable(arrayOf(
                android.graphics.drawable.ColorDrawable(Appearance(context).color(R.color.player_menu)),icon
            )).apply {
                setLayerSize(1,context.px(40),context.px(40))
                setLayerGravity(1,android.view.Gravity.CENTER)
            }
        }
    }

    fun bind(view: ImageView,clip: LibraryEntry) {
        targets[view] = clip.id
        render(view,slots[clip.id]?.bitmap)
    }

    fun release(view: ImageView) {
        targets.remove(view)
        view.setImageDrawable(null)
    }

    fun close() {
        slots.clear()
        targets.clear()
        worker.shutdownNow()
    }
}
