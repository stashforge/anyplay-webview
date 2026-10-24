package dev.anyplay.webview.worker

interface WorkerRunner {
    fun execute(script: String)
    fun reply(text: String) { throw UnsupportedOperationException() }
    fun destroy()
    fun flushCookies()
}
