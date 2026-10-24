package dev.anyplay.webview

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.anyplay.webview.controller.ControllerService
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BoundShutdownTest {
    @Test fun stopClosesPortWhileActivityStyleBindingRemains() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val ready = CountDownLatch(1)
        var bound: ControllerService.LocalBinder? = null
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                bound = binder as ControllerService.LocalBinder; ready.countDown()
            }
            override fun onServiceDisconnected(name: ComponentName) {}
        }
        val intent = Intent(context, ControllerService::class.java)
        context.startForegroundService(intent)
        assertTrue(context.bindService(intent, connection, Context.BIND_AUTO_CREATE))
        try {
            assertTrue(ready.await(5, TimeUnit.SECONDS))
            bound!!.stop()
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            var closed = false
            while (System.nanoTime() < deadline && !closed) {
                try { Socket("127.0.0.1", 18765).close(); Thread.sleep(100) }
                catch (_: java.io.IOException) { closed = true }
            }
            assertTrue("Bound service retained its listener after Stop", closed)
        } finally { context.unbindService(connection); context.stopService(intent) }
    }
}
