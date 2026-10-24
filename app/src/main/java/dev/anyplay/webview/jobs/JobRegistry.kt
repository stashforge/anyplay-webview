package dev.anyplay.webview.jobs

import java.util.UUID
import dev.anyplay.webview.profiles.ProbeProfiles
import dev.anyplay.webview.profiles.SitePolicy
import dev.anyplay.webview.protocol.FetchExchange

data class JobSnapshot(
    val id: String, val sessionId: String, val generation: Long, val script: String,
    val deadline: Long, val status: String, val result: String? = null, val finishedAt: Long? = null,
    val mediated: Boolean = false,
)

class JobRegistry(private val now: () -> Long) {
    private val jobs = linkedMapOf<String, JobSnapshot>()
    private var session: String? = null
    private var selectedProfile: String? = null
    private var generation = 0L
    private var activity = now()
    private val pending = setOf("queued", "running")
    private val requests = mutableMapOf<String, ArrayDeque<String>>()
    private val requestCounts = mutableMapOf<String, Int>()
    private val requestIds = mutableMapOf<String, MutableSet<Int>>()
    private val verification = mutableMapOf<String, Pair<String, String>>()

    @Synchronized fun touch() { activity = now() }

    @Synchronized fun createSession(profile: String = "probe"): String {
        ProbeProfiles.nativeName(profile)
        check(session == null) { "Close the existing session first" }
        selectedProfile = profile
        generation++
        return UUID.randomUUID().toString().also { session = it; touch() }
    }

    @Synchronized fun profile(): String = checkNotNull(selectedProfile)

    @Synchronized fun submit(sessionId: String, script: String, timeoutMs: Long = 30000, mediated: Boolean = false): JobSnapshot {
        require(sessionId == session) { "Unknown session" }
        require(!mediated || selectedProfile == "senshi")
        if (selectedProfile in SitePolicy.profiles) SitePolicy.request(checkNotNull(selectedProfile), script)
        require(script.toByteArray(Charsets.UTF_8).size <= if (mediated) FetchExchange.SCRIPT_LIMIT else 524288) { "Script too large" }
        require(timeoutMs in 1..120000) { "Invalid deadline" }
        check(jobs.values.count { it.status == "queued" } < 8) { "Queue full" }
        touch()
        return JobSnapshot(UUID.randomUUID().toString(), sessionId, generation, script,
            now() + timeoutMs, "queued", mediated = mediated).also { jobs[it.id] = it }
    }

    @Synchronized fun offerRequest(id: String, epoch: Long, text: String): Boolean {
        val job = jobs[id] ?: return false
        if (!job.mediated || job.status != "running" || job.generation != epoch || epoch != generation || now() >= job.deadline) return false
        val obj = FetchExchange.request(text)
        val count = requestCounts[id] ?: 0
        val seen = requestIds.getOrPut(id) { mutableSetOf() }
        require(count < 8 && seen.add(obj.getInt("id")))
        requests.getOrPut(id) { ArrayDeque() }.addLast(text)
        requestCounts[id] = count + 1
        return true
    }

    @Synchronized fun pendingRequest(id: String): String? = requests[id]?.firstOrNull()

    @Synchronized fun offerVerification(id: String, epoch: Long, ticket: String, host: String): Boolean {
        val job = jobs[id] ?: return false
        if (job.status != "running" || job.generation != epoch || epoch != generation
            || now() >= job.deadline || selectedProfile !in SitePolicy.profiles) return false
        require(ticket.matches(Regex("[a-f0-9]{64}")))
        val url = SitePolicy.request(checkNotNull(selectedProfile), job.script)
        require(java.net.URI(url).host == host)
        verification[id] = ticket to host
        return true
    }
    @Synchronized fun verification(id: String): Pair<String, String>? {
        val job = jobs[id] ?: return null
        return verification[id]?.takeIf { job.status == "running" && now() < job.deadline }
    }

    @Synchronized fun answer(id: String, text: String): JobSnapshot {
        val job = jobs[id]
        require(job != null && job.mediated && job.status == "running" && job.generation == generation && now() < job.deadline)
        val obj = FetchExchange.response(text)
        val head = requests[id]?.firstOrNull()
        require(head != null && FetchExchange.request(head).getInt("id") == obj.getInt("id"))
        requests.getValue(id).removeFirst()
        touch()
        return job
    }

    @Synchronized fun startNext(): JobSnapshot? {
        expire()
        if (jobs.values.any { it.status == "running" }) return null
        val next = jobs.values.firstOrNull { it.status == "queued" } ?: return null
        return next.copy(status = "running").also { jobs[it.id] = it }
    }

    @Synchronized fun poll(id: String): JobSnapshot? { touch(); return jobs[id] }
    @Synchronized fun active(): JobSnapshot? = jobs.values.firstOrNull { it.status == "running" }
    @Synchronized fun hasPending(): Boolean = jobs.values.any { it.status in pending }

    @Synchronized fun cancel(id: String): JobSnapshot? {
        val job = jobs[id] ?: return null
        touch()
        if (job.status in pending) settle(job, "cancelled", null)
        return jobs[id]
    }

    @Synchronized fun complete(id: String, epoch: Long, status: String, result: String?): Boolean {
        val job = jobs[id] ?: return false
        if (job.status != "running" || job.generation != epoch || epoch != generation) return false
        if (now() >= job.deadline) { settle(job, "timeout", null); return false }
        if (status !in setOf("ok", "failed", "unsupported", "cancelled")) return false
        if (result != null && result.toByteArray(Charsets.UTF_8).size > 1048576) {
            settle(job, "failed", null)
        } else settle(job, status, result)
        touch()
        return true
    }

    @Synchronized fun expire(): List<String> {
        val expired = jobs.values.filter { it.status in pending && now() >= it.deadline }
        expired.forEach { settle(it, "timeout", null) }
        jobs.entries.removeAll { (_, job) -> job.finishedAt?.let { now() - it >= 60000 } == true }
        val terminal = jobs.values.filter { it.status !in pending }
        terminal.take((terminal.size - 32).coerceAtLeast(0)).forEach { jobs.remove(it.id) }
        return expired.map { it.id }
    }

    @Synchronized fun closeSession(id: String) {
        require(id == session) { "Unknown session" }
        jobs.values.filter { it.status in pending }.toList().forEach { settle(it, "cancelled", null) }
        session = null
        selectedProfile = null
        generation++
        touch()
    }

    @Synchronized fun workerLost() {
        jobs.values.filter { it.status in pending }.toList().forEach { settle(it, "failed", null) }
        session = null
        selectedProfile = null
        generation++
        touch()
    }

    @Synchronized fun idleExpired(): Boolean =
        jobs.values.none { it.status in pending } && now() - activity >= 60000

    private fun settle(job: JobSnapshot, status: String, result: String?) {
        verification.remove(job.id)
        requests.remove(job.id)
        requestCounts.remove(job.id)
        requestIds.remove(job.id)
        jobs[job.id] = job.copy(script = "", status = status, result = result, finishedAt = now())
    }
}
