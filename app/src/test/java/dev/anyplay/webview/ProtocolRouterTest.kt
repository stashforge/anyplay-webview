package dev.anyplay.webview

import dev.anyplay.webview.jobs.JobRegistry
import dev.anyplay.webview.protocol.ProtocolRouter
import dev.anyplay.webview.protocol.readBounded
import java.io.ByteArrayInputStream
import java.io.IOException
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ProtocolRouterTest {
    @Test fun pendingFetchAndReplyAreBoundToTheActiveJob() {
        val jobs = JobRegistry { 0L }; val forwarded = mutableListOf<String>()
        val api = ProtocolRouter(jobs, {}, {}, {}, { JSONObject() }, {}, { job, _ -> forwarded.add(job.id) })
        val sid = jobs.createSession("senshi")
        val job = jobs.submit(sid, "x", mediated = true); jobs.startNext()
        val request = """{"id":1,"url":"https://s.vidcloud.se/x","method":"GET","headers":{},"body":null}"""
        jobs.offerRequest(job.id, job.generation, request)
        assertEquals(1, api.route("GET", "/v1/jobs/${job.id}", JSONObject()).getJSONObject("job").getJSONObject("request").getInt("id"))
        val response = JSONObject("""{"id":1,"status":200,"headers":{},"body":"eA=="}""")
        api.route("POST", "/v1/jobs/${job.id}/reply", response)
        assertEquals(listOf(job.id), forwarded)
        assertFalse(api.route("GET", "/v1/jobs/${job.id}", JSONObject()).getJSONObject("job").has("request"))
        assertThrows(IllegalArgumentException::class.java) { api.route("POST", "/v1/jobs/${job.id}/reply", response) }
    }
    @Test fun idleCloseRetiresSessionButPendingCloseInterruptsWorker() {
        val jobs = JobRegistry { 0L }; var retires = 0; var interrupts = 0
        val api = ProtocolRouter(jobs, {}, { interrupts++ }, {}, { JSONObject() }, { retires++ })
        val a = jobs.createSession("probe_a")
        api.route("POST", "/v1/sessions/$a/close", JSONObject())
        assertEquals(1, retires); assertEquals(0, interrupts)
        val b = jobs.createSession("probe_b")
        val pending = jobs.submit(b, "new Promise(()=>{})")
        api.route("POST", "/v1/sessions/$b/close", JSONObject())
        assertEquals(1, retires); assertEquals(1, interrupts)
        assertEquals("cancelled", jobs.poll(pending.id)!!.status)
    }
    @Test fun profilesAreExplicitAndNeverDirectoryOrOriginInputs() {
        val jobs = JobRegistry { 0L }
        val api = ProtocolRouter(jobs, {}, {}, {}, { JSONObject() })
        for (bad in listOf(JSONObject().put("profile", "../bad"), JSONObject().put("profile", 1),
            JSONObject().put("profile", "probe_a").put("origin", "https://example.test"))) {
            assertThrows(IllegalArgumentException::class.java) { api.route("POST", "/v1/sessions", bad) }
        }
        api.route("POST", "/v1/sessions", JSONObject().put("profile", "probe_a"))
        assertEquals("probe_a", jobs.profile())
    }
    @Test fun validatesTypedJobsAndDoesNotEchoScripts() {
        val r = JobRegistry { 0L }; var wakes = 0
        val api = ProtocolRouter(r, { wakes++ }, {}, {}, { JSONObject() })
        val session = api.route("POST", "/v1/sessions", JSONObject()).getString("session_id")
        for (bad in listOf("30000", true, 3.5)) {
            assertThrows(IllegalArgumentException::class.java) {
                api.route("POST", "/v1/jobs", JSONObject().put("session_id", session).put("script", "secret-script").put("timeout_ms", bad))
            }
        }
        val response = api.route("POST", "/v1/jobs", JSONObject().put("session_id", session).put("script", "secret-script"))
        assertFalse(response.toString().contains("secret-script"))
        assertEquals(1, wakes)
    }
    @Test fun cancelAndShutdownSignalOwnersAndUnknownRoutesFail() {
        val r = JobRegistry { 0L }; var interrupts = 0; var stops = 0
        val api = ProtocolRouter(r, {}, { interrupts++ }, { stops++ }, { JSONObject() })
        val s = r.createSession(); val job = r.submit(s, "2+2"); r.startNext()
        assertEquals("cancelled", api.route("POST", "/v1/jobs/${job.id}/cancel", JSONObject()).getJSONObject("job").getString("status"))
        assertEquals(1, interrupts)
        api.route("POST", "/v1/shutdown", JSONObject()); assertEquals(1, stops)
        assertThrows(IllegalArgumentException::class.java) { api.route("GET", "/v1/unknown", JSONObject()) }
    }
    @Test fun pipeReadsAreBoundedAndDoNotRequireNewAndroidApis() {
        assertEquals("abcd", readBounded(ByteArrayInputStream("abcd".toByteArray()), 4).toString(Charsets.UTF_8))
        assertThrows(IOException::class.java) { readBounded(ByteArrayInputStream("abcde".toByteArray()), 4) }
    }
}
