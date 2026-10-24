package dev.anyplay.webview

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Binder
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.Process
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.anyplay.webview.worker.WebViewWorkerService
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkerCallbackIdentityTest {
    @Test fun remoteCallbacksRetainWorkerIdentity() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val connected = CountDownLatch(1)
        val ready = CountDownLatch(1)
        val result = CountDownLatch(1)
        var worker: IWorker? = null
        var readyPid = 0
        var resultPid = 0
        var readyUid = -1
        var capabilityPid = 0
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                worker = IWorker.Stub.asInterface(binder)
                connected.countDown()
            }
            override fun onServiceDisconnected(name: ComponentName) {}
        }
        val callback = object : IWorkerCallback.Stub() {
            override fun verification(id: String, generation: Long, ticket: String, host: String) {}
            override fun request(id: String, generation: Long, data: ParcelFileDescriptor) { data.close() }
            override fun ready(epoch: Long) {
                readyPid = Binder.getCallingPid()
                readyUid = Binder.getCallingUid()
                ready.countDown()
            }
            override fun capabilities(nativeProfiles: Boolean) {
                capabilityPid = Binder.getCallingPid()
            }
            override fun result(id: String, generation: Long, status: String, data: ParcelFileDescriptor) {
                resultPid = Binder.getCallingPid()
                data.close()
                result.countDown()
            }
        }
        assertTrue(context.bindService(Intent(context, WebViewWorkerService::class.java), connection, Context.BIND_AUTO_CREATE))
        try {
            assertTrue(connected.await(5, TimeUnit.SECONDS))
            worker!!.connect(1, "probe", callback)
            assertTrue(ready.await(5, TimeUnit.SECONDS))
            assertEquals(Process.myUid(), readyUid)
            assertTrue("Callback lost remote PID (one-way Binder reports zero)", readyPid > 0)
            assertNotEquals(Process.myPid(), readyPid)
            val pipe = ParcelFileDescriptor.createPipe()
            try {
                worker!!.execute("probe", "arithmetic", 1, "probe", false, pipe[0], callback)
                ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]).use { it.write("2+2".toByteArray()) }
                assertTrue(result.await(10, TimeUnit.SECONDS))
                assertEquals(readyPid, resultPid)
                assertEquals(readyPid, capabilityPid)
            } finally { pipe.forEach { try { it.close() } catch (_: Exception) {} } }
        } finally {
            worker?.shutdown()
            context.unbindService(connection)
        }
    }
}
