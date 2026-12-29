package dev.anyplay.webview

import android.app.*
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import java.util.concurrent.Executors

internal data class FileJob(val ids: List<String>, val sources: List<Uri>, val destination: Uri?,
                           val action: String, val option: String, val subs: Boolean,
                           val history: Map<String,String>)

class TransferService : Service() {
    companion object {
        internal var complete: (() -> Unit)? = null
        internal var job: FileJob? = null
        @Volatile internal var cancelled = false
    }
    private val thread = Executors.newSingleThreadExecutor()
    private var running = false
    override fun onBind(intent: Intent?) = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "cancel") cancelled = true
        if (running) return START_NOT_STICKY
        val work = job ?: run { stopSelf(); return START_NOT_STICKY }
        running = true
        val manager = getSystemService(NotificationManager::class.java)
        val channel = "library_files"
        manager.createNotificationChannel(NotificationChannel(channel,"File operations",NotificationManager.IMPORTANCE_LOW))
        val cancel = PendingIntent.getService(this,0,Intent(this,javaClass).setAction("cancel"),PendingIntent.FLAG_IMMUTABLE)
        fun notice(text: String, active: Boolean, percent: Int = -1) = Notification.Builder(this,channel)
            .setSmallIcon(android.R.drawable.stat_sys_upload).setContentTitle("Anyplay · ${work.action}")
            .setContentText(text).setOngoing(active).setOnlyAlertOnce(true).apply {
                if (active) {
                    setProgress(100,percent.coerceAtLeast(0),percent < 0)
                    addAction(Notification.Action.Builder(null,"Cancel",cancel).build())
                }
            }.build()
        startForeground(632,notice("Preparing files…",true))
        thread.execute {
            var last = 0L
            val result = try {
                val skipped = LibraryFiles(this,work.history,{ cancelled }) { name,percent ->
                    val now = android.os.SystemClock.elapsedRealtime()
                    if (now-last > 300) {
                        last = now
                        runCatching { manager.notify(632,notice(name,true,percent)) }
                    }
                }.run(work.ids,work.sources,work.destination,work.action,work.option,work.subs)
                if (skipped == 0) "${work.action} complete" else "Finished · $skipped skipped"
            } catch (_: InterruptedException) {
                "Cancelled. Completed changes were kept."
            } catch (e: Exception) {
                "Stopped. ${e.message?.take(110) ?: "Check folder access."} Completed changes were kept."
            }
            Handler(Looper.getMainLooper()).post {
                job = null
                running = false
                stopForeground(STOP_FOREGROUND_REMOVE)
                runCatching { manager.notify(633,notice(result,false)) }
                Toast.makeText(this,result,Toast.LENGTH_LONG).show()
                complete?.invoke()
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }
    override fun onDestroy() {
        thread.shutdown()
        super.onDestroy()
    }
    override fun onTimeout(startId: Int, fgsType: Int) {
        cancelled = true
        stopSelf()
    }
}
