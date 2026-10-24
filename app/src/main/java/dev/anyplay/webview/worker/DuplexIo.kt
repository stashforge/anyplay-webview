package dev.anyplay.webview.worker

import java.util.concurrent.Executors

/** A blocked pipe writer cannot starve the reader needed to release its peer. */
class DuplexIo : AutoCloseable {
    private val incoming = Executors.newSingleThreadExecutor()
    private val outgoing = Executors.newSingleThreadExecutor()
    fun receive(work: () -> Unit) { incoming.execute(work) }
    fun send(work: () -> Unit) { outgoing.execute(work) }
    override fun close() { incoming.shutdownNow(); outgoing.shutdownNow() }
}
