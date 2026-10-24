package dev.anyplay.webview.worker

import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.Process
import android.webkit.WebView
import androidx.webkit.WebViewFeature
import dev.anyplay.webview.IWorker
import dev.anyplay.webview.IWorkerCallback
import dev.anyplay.webview.protocol.readBounded
import dev.anyplay.webview.profiles.WorkerProfile
import dev.anyplay.webview.profiles.ProbeProfiles
import dev.anyplay.webview.profiles.SitePolicy
import dev.anyplay.webview.protocol.FetchExchange
import java.util.concurrent.Executors

class WebViewWorkerService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val exchangeIo = DuplexIo()
    private var runner: WorkerRunner? = null
    private var runningId: String? = null
    private var runningGeneration: Long? = null
    @Volatile private var nativeProfiles: Boolean? = null
    private val profile = WorkerProfile()

    private fun authorized() = Binder.getCallingUid() == Process.myUid()
    private val binder = object : IWorker.Stub() {
        override fun connect(epoch: Long, name: String, callback: IWorkerCallback) {
            if (!authorized()) return
            main.post {
                try {
                    profile.connect(name, WebView::setDataDirectorySuffix)
                    callback.ready(epoch)
                } catch (_: Exception) { Process.killProcess(Process.myPid()) }
            }
        }

        override fun execute(sessionId: String, jobId: String, generation: Long, name: String, mediated: Boolean,
                             script: ParcelFileDescriptor, callback: IWorkerCallback) {
            if (!authorized()) { script.close(); return }
            io.execute {
                try {
                    require(!mediated || name == "senshi")
                    val bytes = ParcelFileDescriptor.AutoCloseInputStream(script).use {
                        readBounded(it, if (mediated) FetchExchange.SCRIPT_LIMIT else 524288)
                    }
                    val text = Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString()
                    main.post {
                        try {
                            check(runner == null)
                            val storage = ProbeProfiles.storageEnabled(name)
                            val supported = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
                            nativeProfiles = supported
                            val selected = profile.forJob(name, supported)
                            runningId = jobId
                            runningGeneration = generation
                            val completion: (String, String?) -> Unit = { status, result ->
                                val completed = runner
                                completed?.destroy()
                                runner = null
                                runningId = null
                                runningGeneration = null
                                if (storage) io.execute {
                                    try {
                                        checkNotNull(completed).flushCookies()
                                        send(callback, jobId, generation, status, result)
                                    } catch (_: Exception) { send(callback, jobId, generation, "failed", null) }
                                } else send(callback, jobId, generation, status, result)
                            }
                            runner = if (name in SitePolicy.profiles) {
                                require(!mediated && selected != null)
                                SiteRunner(this@WebViewWorkerService, selected, name, jobId, { ticket, host ->
                                    try { callback.verification(jobId, generation, ticket, host) }
                                    catch (_: Exception) { Process.killProcess(Process.myPid()) }
                                }, completion)
                            } else ScriptRunner(this@WebViewWorkerService, storage, selected,
                                if (mediated) { record -> request(callback, jobId, generation, record) } else null, completion)
                            runner!!.execute(text)
                        } catch (_: UnsupportedOperationException) {
                            send(callback, jobId, generation, "unsupported", null)
                        } catch (_: Exception) {
                            runner?.destroy(); runner = null
                            send(callback, jobId, generation, "failed", null)
                        }
                    }
                } catch (_: Exception) { send(callback, jobId, generation, "failed", null) }
            }
        }

        override fun reply(jobId: String, generation: Long, data: ParcelFileDescriptor) {
            if (!authorized()) { data.close(); return }
            exchangeIo.receive {
                val text = try {
                    ParcelFileDescriptor.AutoCloseInputStream(data).use {
                        Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(readBounded(it, FetchExchange.RESPONSE_LIMIT))).toString()
                    }
                } catch (_: Exception) { null }
                main.post {
                    if (runningId == jobId && runningGeneration == generation) {
                        try { require(text != null); checkNotNull(runner).reply(text) }
                        catch (_: Exception) { Process.killProcess(Process.myPid()) }
                    }
                }
            }
        }

        override fun shutdown() {
            if (!authorized()) return
            main.post {
                try { runner?.destroy() } finally { Process.killProcess(Process.myPid()) }
            }
        }
    }

    private fun request(callback: IWorkerCallback, id: String, generation: Long, text: String) {
        exchangeIo.send {
            val pipe = ParcelFileDescriptor.createPipe()
            try {
                callback.request(id, generation, pipe[0])
                pipe[0].close()
                ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]).use { it.write(text.toByteArray(Charsets.UTF_8)) }
            } catch (_: Exception) {
                pipe.forEach { try { it.close() } catch (_: Exception) {} }
                Process.killProcess(Process.myPid())
            }
        }
    }

    private fun send(callback: IWorkerCallback, id: String, generation: Long, status: String, result: String?) {
        io.execute {
            val pipe = ParcelFileDescriptor.createPipe()
            try {
                // Query only after normal initialization, not on health or the bind deadline.
                nativeProfiles?.let { callback.capabilities(it) }
                callback.result(id, generation, status, pipe[0])
                pipe[0].close()
                ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]).use {
                    it.write((result ?: "null").toByteArray(Charsets.UTF_8))
                }
            } catch (_: Exception) { pipe.forEach { try { it.close() } catch (_: Exception) {} } }
        }
    }

    override fun onBind(intent: Intent): IBinder = binder
    override fun onDestroy() {
        runner?.destroy()
        io.shutdownNow()
        exchangeIo.close()
        super.onDestroy()
    }
}
