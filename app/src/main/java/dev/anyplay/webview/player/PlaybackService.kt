package dev.anyplay.webview.player

import android.app.*
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Binder
import android.os.Handler
import android.os.Looper
import dev.anyplay.webview.R

/** One Android session for the live libmpv instance. All transport callbacks run on main. */
class PlaybackService : Service() {
    private companion object {
        const val CHANNEL = "video_playback"
        const val ID = 42
    }

    internal inner class LocalBinder : Binder() {
        val service get() = this@PlaybackService
    }
    private val binder = LocalBinder()
    private var owner: PlayerActivity? = null
    private var session: MediaSession? = null
    private var returnToPlayer: PendingIntent? = null
    private var last: Item? = null
    private var publishedPause: Boolean? = null
    private data class Item(val title: String, val duration: Long, val previous: Boolean, val next: Boolean, val artwork: android.graphics.Bitmap?)

    override fun onBind(intent: Intent): android.os.IBinder = binder

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL,"Media playback",NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false)
                setSound(null,null)
            })
    }

    private fun action(name: String, title: String, icon: Int): Notification.Action {
        val target = Intent(this,PlaybackService::class.java).setAction(name)
        val pending = PendingIntent.getService(this,0,target,PendingIntent.FLAG_IMMUTABLE)
        return Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this,icon),title,pending).build()
    }

    private fun notification(item: Item, paused: Boolean): Notification {
        val style = Notification.MediaStyle().setMediaSession(session!!.sessionToken)
        val builder = Notification.Builder(this,CHANNEL)
            .setSmallIcon(R.drawable.ic_material_round_play_arrow)
            .setContentTitle(item.title)
            .setColorized(item.artwork != null)
            .apply { item.artwork?.let { setLargeIcon(it) } }
            .setContentIntent(returnToPlayer)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
        if (item.previous) builder.addAction(action("previous","Previous",R.drawable.ic_material_round_skip_previous))
        builder.addAction(if (paused) action("play","Play",R.drawable.ic_material_round_play_arrow)
            else action("pause","Pause",R.drawable.ic_material_round_pause))
        if (item.next) builder.addAction(action("next","Next",R.drawable.ic_material_round_skip_next))
        builder.addAction(action("stop","Stop",R.drawable.ms_close))
        val primary = if (item.previous) 1 else 0
        style.setShowActionsInCompactView(primary,primary + if (item.next) 2 else 1)
        return builder.setStyle(style).build()
    }

    private val callback = object : MediaSession.Callback() {
        override fun onPlay() = dispatch("play")
        override fun onPause() = dispatch("pause")
        override fun onStop() = dispatch("stop")
        override fun onSkipToPrevious() = dispatch("previous")
        override fun onSkipToNext() = dispatch("next")
        override fun onSeekTo(pos: Long) { owner?.mediaAction("seek",pos) }
        override fun onCustomAction(action: String, extras: android.os.Bundle?) {
            if (action == "stop") dispatch(action)
        }
    }

    private fun dispatch(action: String) {
        owner?.mediaAction(action)
        if (action == "stop") clear()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        intent?.action?.let(::dispatch)
        if (owner == null) stopSelf()
        return START_NOT_STICKY
    }

    internal fun update(activity: PlayerActivity, title: String, duration: Double, position: Double,
                        paused: Boolean, speed: Double, previous: Boolean, next: Boolean, artwork: android.graphics.Bitmap?) {
        if (owner !== activity) {
            if (!activity.hasWindowFocus() && !activity.isInPictureInPictureMode) return
            clear()
            owner = activity
            val open = Intent(this,activity.javaClass).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
            returnToPlayer = PendingIntent.getActivity(this,0,open,PendingIntent.FLAG_IMMUTABLE)
            session = MediaSession(this,"Anyplay playback").apply {
                setCallback(callback,Handler(Looper.getMainLooper()))
                setSessionActivity(returnToPlayer)
                isActive = true
            }
        }
        val active = session ?: return
        val item = Item(title,(duration*1000).toLong(),previous,next,artwork)
        if (item != last) {
            active.setMetadata(MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE,title)
                .apply { artwork?.let { putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, it) } }
                .putLong(MediaMetadata.METADATA_KEY_DURATION,item.duration).build())
        }
        var actions = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP
        if (item.duration > 0) actions = actions or PlaybackState.ACTION_SEEK_TO
        if (previous) actions = actions or PlaybackState.ACTION_SKIP_TO_PREVIOUS
        if (next) actions = actions or PlaybackState.ACTION_SKIP_TO_NEXT
        active.setPlaybackState(PlaybackState.Builder().setActions(actions)
            .addCustomAction("stop","Stop",R.drawable.ms_close)
            .setState(if (paused) PlaybackState.STATE_PAUSED else PlaybackState.STATE_PLAYING,
                (position*1000).toLong(),if (paused) 0f else speed.toFloat()).build())
        if (item != last || paused != publishedPause) {
            val card = notification(item,paused)
            if (last == null) {
                try {
                    startService(Intent(this,PlaybackService::class.java))
                    startForeground(ID,card)
                } catch (_: IllegalStateException) {
                    clear()
                    return
                }
            } else getSystemService(NotificationManager::class.java).notify(ID,card)
            last = item
            publishedPause = paused
        }
    }

    internal fun detach(activity: PlayerActivity) {
        if (owner === activity) clear()
    }

    private fun clear() {
        if (owner == null) return
        owner = null
        session?.release()
        session = null
        returnToPlayer?.cancel()
        returnToPlayer = null
        last = null
        publishedPause = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        clear()
        super.onDestroy()
    }
}
