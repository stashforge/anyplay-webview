package dev.anyplay.webview.worker

/** Controller-owned timer: it must never run on the worker's main thread. */
class WorkerWatchdog(private val now: () -> Long, private val terminate: (Int) -> Unit) {
    private data class Lease(val generation: Long, val pid: Int, val stopAt: Long? = null)
    private var lease: Lease? = null
    fun isCurrent(generation: Long) = lease?.generation == generation

    fun register(generation: Long, pid: Int, controllerPid: Int, verified: Boolean) {
        require(verified && pid > 0 && pid != controllerPid)
        lease = Lease(generation, pid)
    }

    fun beginStop(generation: Long) {
        lease?.takeIf { it.generation == generation && it.stopAt == null }?.let {
            lease = it.copy(stopAt = now() + 1000)
        }
    }

    fun disconnected(generation: Long): Boolean {
        if (lease?.generation != generation) return false
        lease = null
        return true
    }

    fun tick() {
        val current = lease ?: return
        if (current.stopAt?.let { now() >= it } == true) {
            lease = null
            terminate(current.pid)
        }
    }
}
