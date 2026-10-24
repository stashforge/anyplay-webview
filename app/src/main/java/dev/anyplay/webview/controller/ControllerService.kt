package dev.anyplay.webview.controller

import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.RemoteException
import android.os.SystemClock
import dev.anyplay.webview.IWorker
import dev.anyplay.webview.IWorkerCallback
import dev.anyplay.webview.LaunchActivity
import dev.anyplay.webview.auth.PairingStore
import dev.anyplay.webview.jobs.JobRegistry
import dev.anyplay.webview.protocol.ProtocolRouter
import dev.anyplay.webview.protocol.StrictJson
import dev.anyplay.webview.protocol.readBounded
import dev.anyplay.webview.protocol.FetchExchange
import dev.anyplay.webview.jobs.JobSnapshot
import dev.anyplay.webview.server.LoopbackServer
import dev.anyplay.webview.worker.WebViewWorkerService
import dev.anyplay.webview.worker.WorkerWatchdog
import dev.anyplay.webview.worker.WorkerTeardown
import dev.anyplay.webview.worker.DuplexIo
import java.util.Collections
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import org.json.JSONTokener

class ControllerService : Service() {
    companion object {
        const val STOP = "dev.anyplay.webview.STOP"
        @Volatile var lastStatus = "Stopped"
    }
    private val main = Handler(Looper.getMainLooper())
    private val control = Executors.newSingleThreadScheduledExecutor()
    private val io = Executors.newFixedThreadPool(2)
    private val exchangeIo = DuplexIo()
    private val jobs = JobRegistry(SystemClock::elapsedRealtime)
    private val pipes = Collections.synchronizedSet(mutableSetOf<ParcelFileDescriptor>())
    private val watchdog = WorkerWatchdog(SystemClock::elapsedRealtime, ::killOwnWorker)
    private lateinit var auth: PairingStore
    private var server: LoopbackServer? = null
    private var worker: IWorker? = null
    private var connection: ServiceConnection? = null
    private var epoch = 0L
    private var binding = false
    private var ready = false
    private var stopping = false
    @Volatile private var closing = false
    @Volatile private var workerState = "idle"
    @Volatile private var nativeProfiles: Boolean? = null

    inner class LocalBinder : Binder() {
        fun active() = !closing
        fun paired() = auth.isPaired()
        fun pairingCode(): String {
            check(!closing)
            return auth.startPairing(SystemClock.elapsedRealtime())
        }
        fun stop() { main.post { stopResources() } }
        fun revoke() {
            auth.revoke()
            control.execute { jobs.workerLost(); resetWorker() }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val prefs = getSharedPreferences("pairing", MODE_PRIVATE)
        auth = PairingStore(prefs.getString("token", null)) { value ->
            check(prefs.edit().apply { if (value == null) remove("token") else putString("token", value) }.commit())
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("bridge", "WebView assistance", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 0, Intent(this, ControllerService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(this, 0, Intent(this, LaunchActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(this, "bridge")
            .setSmallIcon(android.R.drawable.ic_menu_view).setContentTitle("Anyplay WebView")
            .setContentText("Local companion active").setContentIntent(open).setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build()).build()
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            else startForeground(1, notification)
            val api = ProtocolRouter(jobs, ::pump, ::resetWorker, ::requestStop, {
                JSONObject().put("mode", "offline_probe").put("worker", workerState).put("android_api", Build.VERSION.SDK_INT)
                    .put("native_profiles", nativeProfiles ?: JSONObject.NULL)
                    .put("mediated_fetch", true)
                    .put("site_get", true)
            }, ::retireIdleSession, ::replyToWorker)
            server = LoopbackServer(auth, SystemClock::elapsedRealtime, { method, path, body ->
                check(!closing)
                control.submit<JSONObject> {
                    check(!closing && !(stopping && path == "/v1/sessions"))
                    api.route(method, path, body)
                }.get(2, TimeUnit.SECONDS)
            }, activity = { if (!closing) control.execute { jobs.touch() } }).also {
                try { it.start(5000, true) } catch (error: Exception) { it.stop(); throw error }
            }
            lastStatus = "Listening on 127.0.0.1:18765"
            control.scheduleWithFixedDelay({
                if (!closing) {
                    val active = jobs.active()
                    val expired = jobs.expire()
                    if (active != null && active.id in expired) resetWorker()
                    watchdog.tick()
                    pump()
                    if (jobs.idleExpired() && !auth.hasActivePairing(SystemClock.elapsedRealtime())) requestStop()
                }
            }, 100, 100, TimeUnit.MILLISECONDS)
        } catch (_: Exception) {
            lastStatus = "Could not start local companion"
            stopResources()
        }
    }

    private fun pump() {
        if (closing || stopping || jobs.active() != null) return
        if (!ready) { ensureWorker(); return }
        val job = jobs.startNext() ?: return
        val target = worker ?: return
        val dispatchEpoch = epoch
        val callback = callback(epoch)
        val pipe = ParcelFileDescriptor.createPipe()
        pipes.add(pipe[1])
        try {
            target.execute(job.sessionId, job.id, job.generation, jobs.profile(), job.mediated, pipe[0], callback)
            pipe[0].close()
            io.execute {
                try {
                    ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]).use { it.write(job.script.toByteArray(Charsets.UTF_8)) }
                } catch (_: Exception) {
                    if (!closing) control.execute {
                        if (epoch == dispatchEpoch && watchdog.isCurrent(dispatchEpoch)
                            && jobs.complete(job.id, job.generation, "failed", null)) resetWorker()
                    }
                } finally { pipes.remove(pipe[1]) }
            }
        } catch (_: Exception) {
            pipe.forEach { try { it.close() } catch (_: Exception) {} }
            pipes.remove(pipe[1])
            resetWorker()
        }
    }

    private fun ensureWorker() {
        // Do not allocate a worker simply for a health poll or an idle timer tick.
        if (binding || stopping || !jobs.hasPending()) return
        binding = true
        workerState = "starting"
        nativeProfiles = null
        val currentEpoch = ++epoch
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                if (closing) return
                control.execute {
                    if (currentEpoch != epoch || stopping) return@execute
                    worker = IWorker.Stub.asInterface(binder)
                    try { worker!!.connect(currentEpoch, jobs.profile(), callback(currentEpoch)) }
                    catch (_: Exception) { resetWorker() }
                }
            }
            override fun onServiceDisconnected(name: ComponentName) {
                if (!closing) control.execute { if (currentEpoch == epoch && !stopping) resetWorker() }
            }
            override fun onBindingDied(name: ComponentName) = onServiceDisconnected(name)
            override fun onNullBinding(name: ComponentName) = onServiceDisconnected(name)
        }
        connection = conn
        main.post {
            if (closing) return@post
            val bound = try { bindService(Intent(this, WebViewWorkerService::class.java), conn, BIND_AUTO_CREATE) }
            catch (_: Exception) { false }
            if (!bound && !closing) control.execute { if (currentEpoch == epoch) resetWorker() }
        }
        control.schedule({
            if (!closing && currentEpoch == epoch && !ready && !stopping) resetWorker()
        }, 5, TimeUnit.SECONDS)
    }

    private fun callback(workerEpoch: Long) = object : IWorkerCallback.Stub() {
        override fun verification(jobId: String, generation: Long, ticket: String, host: String) {
            if (closing || Binder.getCallingUid() != Process.myUid()) return
            val pid = Binder.getCallingPid()
            control.execute {
                if (workerEpoch != epoch || stopping || !isOwnWorker(pid)) return@execute
                try { jobs.offerVerification(jobId, generation, ticket, host) }
                catch (_: Exception) { resetWorker() }
            }
        }
        override fun request(jobId: String, generation: Long, data: ParcelFileDescriptor) {
            if (closing || Binder.getCallingUid() != Process.myUid()) { data.close(); return }
            val pid = Binder.getCallingPid()
            control.execute {
                val active = jobs.active()
                if (workerEpoch != epoch || stopping || !isOwnWorker(pid)
                    || active?.id != jobId || active.generation != generation || !active.mediated) {
                    data.close(); return@execute
                }
                pipes.add(data)
                exchangeIo.receive {
                    val text = try {
                        ParcelFileDescriptor.AutoCloseInputStream(data).use {
                            Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(readBounded(it, FetchExchange.REQUEST_LIMIT))).toString()
                        }
                    } catch (_: Exception) { null }
                    finally { pipes.remove(data) }
                    if (!closing) control.execute {
                        if (workerEpoch == epoch && !stopping) {
                            try { require(text != null); jobs.offerRequest(jobId, generation, text) }
                            catch (_: Exception) { resetWorker() }
                        }
                    }
                }
            }
        }

        override fun capabilities(supported: Boolean) {
            if (closing || Binder.getCallingUid() != Process.myUid()) return
            val pid = Binder.getCallingPid()
            control.execute {
                if (workerEpoch == epoch && !stopping && isOwnWorker(pid)) nativeProfiles = supported
            }
        }

        override fun ready(announcedEpoch: Long) {
            val pid = Binder.getCallingPid()
            val uid = Binder.getCallingUid()
            if (closing || uid != Process.myUid()) return
            control.execute {
                if (workerEpoch != epoch || announcedEpoch != epoch || stopping || worker == null) return@execute
                if (!isOwnWorker(pid)) { resetWorker(); return@execute }
                watchdog.register(epoch, pid, Process.myPid(), true)
                ready = true
                workerState = "ready"
                pump()
            }
        }

        override fun result(jobId: String, generation: Long, status: String, data: ParcelFileDescriptor) {
            if (closing || Binder.getCallingUid() != Process.myUid()) { data.close(); return }
            val pid = Binder.getCallingPid()
            control.execute {
                val active = jobs.active()
                if (workerEpoch != epoch || stopping || !isOwnWorker(pid)
                    || active?.id != jobId || active.generation != generation) {
                    data.close(); return@execute
                }
                pipes.add(data)
                io.execute {
                    var value: String? = null
                    var outcome = status.takeIf { it in setOf("ok", "failed", "unsupported", "cancelled") } ?: "failed"
                    try {
                        val bytes = ParcelFileDescriptor.AutoCloseInputStream(data).use { readBounded(it, 1048576) }
                        if (outcome == "ok") {
                            value = Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString()
                            StrictJson.validateValue(value)
                        }
                    } catch (_: Exception) { outcome = "failed"; value = null }
                    finally { pipes.remove(data) }
                    if (!closing) control.execute {
                        if (workerEpoch == epoch && !stopping) {
                            jobs.complete(jobId, generation, outcome, value)
                            pump()
                        }
                    }
                }
            }
        }
    }

    private fun retireIdleSession() {
        if (nativeProfiles == true && ready && worker != null && !stopping) return
        resetWorker()
    }

    private fun replyToWorker(job: JobSnapshot, text: String) {
        val target = checkNotNull(worker)
        check(ready && !stopping)
        val currentEpoch = epoch
        val pipe = ParcelFileDescriptor.createPipe()
        pipes.add(pipe[1])
        try {
            target.reply(job.id, job.generation, pipe[0])
            pipe[0].close()
            exchangeIo.send {
                try {
                    ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]).use { it.write(text.toByteArray(Charsets.UTF_8)) }
                } catch (_: Exception) {
                    if (!closing) control.execute { if (epoch == currentEpoch && !stopping) resetWorker() }
                } finally { pipes.remove(pipe[1]) }
            }
        } catch (error: Exception) {
            pipe.forEach { try { it.close() } catch (_: Exception) {} }
            pipes.remove(pipe[1])
            throw error
        }
    }

    private fun resetWorker() {
        if (stopping || closing) return
        jobs.workerLost()
        ready = false
        if (!binding && worker == null) return
        stopping = true
        workerState = "stopping"
        watchdog.beginStop(epoch)
        val old = worker
        worker = null
        val oldConnection = connection
        val retiringEpoch = epoch
        val teardown = WorkerTeardown()
        val retiringBinder = old?.asBinder()
        if (retiringBinder == null) {
            teardown.markBinderDead()
        } else {
            try {
                retiringBinder.linkToDeath({ teardown.markBinderDead() }, 0)
            } catch (_: RemoteException) {
                teardown.markBinderDead()
            }
        }
        closePipes()
        main.post {
            try { old?.shutdown() } catch (_: Exception) {}
            try {
                oldConnection?.let { unbindService(it) }
                teardown.markDetached()
            } catch (_: IllegalArgumentException) {
                // Android already removed this binding.
                teardown.markDetached()
            } catch (_: Exception) {
                // Keep the session gate closed if detachment could not be confirmed.
            }
        }
        fun confirmExit() {
            // Keep BinderProxy (and its death recipient) alive until this polling task ends.
            java.lang.ref.Reference.reachabilityFence(retiringBinder)
            if (closing || epoch != retiringEpoch || !stopping) return
            watchdog.tick()
            val remaining = ownWorkerPids()
            if (!teardown.isComplete(remaining.isNotEmpty())) {
                // Also cover a worker that never completed its ready callback.
                remaining.forEach(::killOwnWorker)
                control.schedule(::confirmExit, 100, TimeUnit.MILLISECONDS)
                return
            }
            epoch++
            binding = false
            stopping = false
            connection = null
            workerState = "idle"
        }
        control.schedule(::confirmExit, 1100, TimeUnit.MILLISECONDS)
    }

    private fun ownWorkerPids(): List<Int> = getSystemService(ActivityManager::class.java)
        .runningAppProcesses.orEmpty().filter { it.uid == Process.myUid() && it.processName == "$packageName:webview" }
        .map { it.pid }

    private fun isOwnWorker(pid: Int) = pid != Process.myPid() && pid > 0 && pid in ownWorkerPids()
    private fun killOwnWorker(pid: Int) { if (isOwnWorker(pid)) Process.killProcess(pid) }

    private fun closePipes() {
        synchronized(pipes) {
            pipes.toList().forEach { try { it.close() } catch (_: Exception) {} }
            pipes.clear()
        }
    }

    private fun requestStop() { main.postDelayed({ stopResources() }, 300) }

    /** Android may retain a bound Service after stopSelf; release resources explicitly. */
    private fun stopResources() {
        if (closing) return
        closing = true
        server?.stop()
        server = null
        closePipes()
        try { worker?.shutdown() } catch (_: Exception) {}
        try { connection?.let { unbindService(it) } } catch (_: Exception) {}
        connection = null
        ownWorkerPids().forEach(::killOwnWorker)
        control.shutdownNow()
        io.shutdownNow()
        exchangeIo.close()
        stopForeground(STOP_FOREGROUND_REMOVE)
        if (lastStatus.startsWith("Listening")) lastStatus = "Stopped"
        stopSelf()
    }

    override fun onBind(intent: Intent): IBinder = LocalBinder()
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) stopResources()
        return START_NOT_STICKY
    }
    override fun onDestroy() {
        stopResources()
        super.onDestroy()
    }
}
