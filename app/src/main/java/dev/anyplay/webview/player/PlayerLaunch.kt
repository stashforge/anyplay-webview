package dev.anyplay.webview.player

import android.app.Activity
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri

// Android selects the starting window orientation before onCreate. Both entry
// points inherit the same player and allow manual rotation after launch.
class LandscapePlayerActivity : PlayerActivity()
class PortraitPlayerActivity : PlayerActivity()

internal object PlayerLaunch {
    var pendingQueue: List<QueueVideo> = emptyList()
    fun open(host: Activity, uri: Uri? = null, mode: VideoOrientation.Mode = VideoOrientation.Mode.SYSTEM, temporary: Boolean = false) {
        val target = when (mode) {
            VideoOrientation.Mode.LANDSCAPE -> LandscapePlayerActivity::class.java
            VideoOrientation.Mode.PORTRAIT -> PortraitPlayerActivity::class.java
            VideoOrientation.Mode.SYSTEM -> PlayerActivity::class.java
        }
        val options = ActivityOptions.makeCustomAnimation(host, android.R.anim.fade_in, 0)
        host.startActivity(Intent(host, target).setData(uri).putExtra("temporary",temporary), options.toBundle())
    }

    /** Run off the UI thread. Null means the file could not be opened. */
    fun inspect(context: Context, uri: Uri): VideoOrientation.Mode? = try {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { file ->
            runCatching {
                val reader = MediaMetadataRetriever()
                try {
                    reader.setDataSource(file.fileDescriptor)
                    fun metadata(key: Int) = reader.extractMetadata(key)?.toIntOrNull() ?: 0
                    val video = VideoOrientation()
                    video.detect(
                        metadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH),
                        metadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT),
                        metadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                    )
                    video.mode ?: VideoOrientation.Mode.SYSTEM
                } finally {
                    reader.release()
                }
            }.getOrDefault(VideoOrientation.Mode.SYSTEM)
        }
    } catch (_: java.io.IOException) {
        null
    } catch (_: RuntimeException) {
        null
    }
}
