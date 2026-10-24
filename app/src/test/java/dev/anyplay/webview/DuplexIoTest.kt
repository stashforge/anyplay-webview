package dev.anyplay.webview

import dev.anyplay.webview.worker.DuplexIo
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class DuplexIoTest {
    @Test fun writesCannotStarveReadsAndRequestsPublishInOrder() {
        val io = DuplexIo()
        val releaseWriter = CountDownLatch(1)
        val done = CountDownLatch(1)
        val seen = mutableListOf<Int>()
        try {
            io.send { releaseWriter.await(2, TimeUnit.SECONDS) }
            io.receive { seen.add(1); releaseWriter.countDown() }
            io.receive { seen.add(2); done.countDown() }
            assertTrue(done.await(1, TimeUnit.SECONDS))
            assertEquals(listOf(1, 2), seen)
        } finally { releaseWriter.countDown(); io.close() }
    }
}
