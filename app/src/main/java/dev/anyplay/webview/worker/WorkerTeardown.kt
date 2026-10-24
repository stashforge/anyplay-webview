package dev.anyplay.webview.worker

/** Shared across controller/main threads: killProcess returning is not proof of exit. */
class WorkerTeardown {
    @Volatile private var detached = false
    @Volatile private var binderDead = false
    fun markDetached() { detached = true }
    fun markBinderDead() { binderDead = true }
    fun isComplete(workerPresent: Boolean) = detached && binderDead && !workerPresent
}
