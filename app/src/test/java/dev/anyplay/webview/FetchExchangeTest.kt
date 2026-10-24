package dev.anyplay.webview

import dev.anyplay.webview.jobs.JobRegistry
import dev.anyplay.webview.protocol.FetchExchange
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class FetchExchangeTest {
    private var now = 0L
    private fun request(id: Int) = JSONObject().put("id", id).put("url", "https://s.vidcloud.se/x")
        .put("method", "GET").put("headers", JSONObject()).put("body", JSONObject.NULL).toString()
    private fun response(id: Int) = JSONObject().put("id", id).put("status", 200)
        .put("headers", JSONObject()).put("body", "eA==").toString()

    @Test fun plainJobsCannotExchangeOrUseLargeScripts() {
        val r = JobRegistry { now }; val s = r.createSession()
        assertThrows(IllegalArgumentException::class.java) { r.submit(s, "x", mediated = true) }
        val j = r.submit(s, "x"); r.startNext()
        assertFalse(r.offerRequest(j.id, j.generation, request(1)))
    }
    @Test fun fifoRepliesAndDuplicateRejection() {
        val r = JobRegistry { now }; val s = r.createSession("senshi")
        val j = r.submit(s, "x".repeat(600000), mediated = true); r.startNext()
        assertTrue(r.offerRequest(j.id, j.generation, request(1)))
        assertTrue(r.offerRequest(j.id, j.generation, request(2)))
        assertEquals(1, JSONObject(r.pendingRequest(j.id)!!).getInt("id"))
        assertThrows(IllegalArgumentException::class.java) { r.answer(j.id, response(2)) }
        r.answer(j.id, response(1))
        assertEquals(2, JSONObject(r.pendingRequest(j.id)!!).getInt("id"))
        assertThrows(IllegalArgumentException::class.java) { r.answer(j.id, response(1)) }
        r.answer(j.id, response(2)); assertNull(r.pendingRequest(j.id))
    }
    @Test fun countsNeverResetAndStaleCallbacksCannotWrite() {
        val r = JobRegistry { now }; val s = r.createSession("senshi")
        val j = r.submit(s, "x", mediated = true); r.startNext()
        for (n in 1..8) { assertTrue(r.offerRequest(j.id, j.generation, request(n))); r.answer(j.id, response(n)) }
        assertThrows(IllegalArgumentException::class.java) { r.offerRequest(j.id, j.generation, request(9)) }
        assertFalse(r.offerRequest(j.id, j.generation + 1, request(1)))
        r.cancel(j.id); assertNull(r.pendingRequest(j.id))
        assertThrows(IllegalArgumentException::class.java) { r.answer(j.id, response(8)) }
    }
    @Test fun deadlineAndCloseRejectOutstandingReply() {
        val r = JobRegistry { now }; val s = r.createSession("senshi")
        val j = r.submit(s, "x", 1000, true); r.startNext()
        r.offerRequest(j.id, j.generation, request(1)); now = 1000
        assertThrows(IllegalArgumentException::class.java) { r.answer(j.id, response(1)) }
        r.expire(); assertNull(r.pendingRequest(j.id))
        r.closeSession(s); assertFalse(r.offerRequest(j.id, j.generation, request(2)))
    }
    @Test fun validatesEncodedSizesAndStrictShapes() {
        FetchExchange.request(request(1)); FetchExchange.response(response(1))
        assertThrows(IllegalArgumentException::class.java) { FetchExchange.request(request(1).replace("1,", "true,")) }
        assertThrows(IllegalArgumentException::class.java) { FetchExchange.response(response(1).replace("eA==", "!bad")) }
        assertThrows(IllegalArgumentException::class.java) { FetchExchange.response(response(1).replace("200", "302")) }
        assertThrows(IllegalArgumentException::class.java) { FetchExchange.response(response(1).replace("eA==", "eA==".repeat(400000))) }
    }
}
