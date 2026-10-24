package dev.anyplay.webview.protocol

import dev.anyplay.webview.jobs.JobRegistry
import dev.anyplay.webview.jobs.JobSnapshot
import org.json.JSONObject
import org.json.JSONTokener

class ProtocolRouter(
    private val jobs: JobRegistry,
    private val wake: () -> Unit,
    private val interrupt: () -> Unit,
    private val shutdown: () -> Unit,
    private val capabilities: () -> JSONObject,
    private val retireSession: () -> Unit = interrupt,
    private val respond: (JobSnapshot, String) -> Unit = { _, _ -> throw UnsupportedOperationException() },
) {
    fun route(method: String, path: String, body: JSONObject): JSONObject {
        jobs.touch()
        when {
            method == "GET" && path == "/v1/health" -> return capabilities()
            method == "POST" && path == "/v1/sessions" -> {
                require(body.length() == 0 || body.keys().asSequence().toSet() == setOf("profile"))
                val profile = if (body.has("profile")) body.get("profile") else "probe"
                require(profile is String)
                return JSONObject().put("session_id", jobs.createSession(profile))
            }
            method == "POST" && path == "/v1/jobs" -> {
                val keys = body.keys().asSequence().toSet()
                require(keys.containsAll(setOf("session_id", "script")) && keys.all { it in setOf("session_id", "script", "timeout_ms", "mediated") })
                val session = body.get("session_id"); val script = body.get("script")
                val timeout = body.opt("timeout_ms") ?: 30000
                val mediated = body.opt("mediated") ?: false
                require(session is String && script is String && (timeout is Int || timeout is Long))
                require(mediated is Boolean)
                val job = jobs.submit(session, script, (timeout as Number).toLong(), mediated)
                wake()
                return JSONObject().put("job", snapshot(job))
            }
            method == "POST" && path == "/v1/shutdown" -> {
                require(body.length() == 0)
                shutdown()
                return JSONObject()
            }
        }
        val jobRoute = Regex("/v1/jobs/([A-Za-z0-9_-]{1,80})(/cancel|/reply)?").matchEntire(path)
        if (jobRoute != null) {
            val id = jobRoute.groupValues[1]
            if (method == "GET" && jobRoute.groupValues[2].isEmpty()) {
                return JSONObject().put("job", snapshot(requireNotNull(jobs.poll(id))))
            }
            if (method == "POST" && jobRoute.groupValues[2] == "/cancel") {
                require(body.length() == 0)
                val wasRunning = jobs.poll(id)?.status == "running"
                val job = requireNotNull(jobs.cancel(id))
                if (wasRunning) interrupt()
                return JSONObject().put("job", snapshot(job))
            }
            if (method == "POST" && jobRoute.groupValues[2] == "/reply") {
                val text = body.toString()
                val job = jobs.answer(id, text)
                try { respond(job, text) } catch (error: Exception) { interrupt(); throw error }
                return JSONObject()
            }
        }
        val closeRoute = Regex("/v1/sessions/([A-Za-z0-9_-]{1,80})/close").matchEntire(path)
        if (method == "POST" && closeRoute != null) {
            require(body.length() == 0)
            val hadPending = jobs.hasPending()
            jobs.closeSession(closeRoute.groupValues[1])
            if (hadPending) interrupt() else retireSession()
            return JSONObject()
        }
        throw IllegalArgumentException("Unknown route")
    }

    private fun snapshot(job: JobSnapshot): JSONObject = JSONObject()
        .put("id", job.id).put("session_id", job.sessionId).put("status", job.status).apply {
            jobs.pendingRequest(job.id)?.let { put("request", JSONObject(it)) }
            jobs.verification(job.id)?.let { (ticket, host) ->
                put("verification", JSONObject().put("ticket", ticket).put("host", host))
            }
            if (job.status == "ok") put("result", JSONTokener(job.result ?: "null").nextValue())
        }
}
