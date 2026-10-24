package dev.anyplay.webview

import dev.anyplay.webview.worker.SitePage
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SitePageTest {
    private val url = "https://animepahe.pw/api?m=search&q=test"
    private fun raw(text: String, html: String = "<html><title>AnimePahe</title></html>") =
        JSONArray().put(text).put(html).toString()

    @Test fun completedApiJsonReturnsProviderDataWithoutNetworkProofClaim() {
        val page = SitePage("animepahe", url)
        val epoch = page.started()
        val body = """{"data":[{"title":"Example"}]}"""
        val value = JSONObject(page.collect(raw(body), epoch, url, "WebView UA")!!)
        assertEquals(body, value.getString("body"))
        assertEquals(url, value.getString("url"))
        assertEquals(200, value.getInt("status"))
        assertEquals("untrusted-webview-dom", value.getJSONObject("headers").getString("X-Anyplay-Body-Source"))
        assertEquals("inferred-no-main-frame-http-error", value.getJSONObject("headers").getString("X-Anyplay-Status-Source"))
    }
    @Test fun oldDocumentAndDifferentSameOriginTargetCannotSupplyResult() {
        val page = SitePage("animepahe", url)
        val old = page.started()
        val current = page.started()
        assertNull(page.collect(raw("{}"), old, url, "UA"))
        assertNull(page.collect(raw("{}"), current, "https://animepahe.pw/api?m=other", "UA"))
        assertNotNull(page.collect(raw("{}"), current, url, "UA"))
    }
    @Test fun nativeHttpErrorCannotBecomeInferredSuccessAndResetsOnNewDocument() {
        val page = SitePage("animepahe", url)
        val epoch = page.started()
        page.httpError(403)
        assertThrows(Exception::class.java) { page.collect(raw("{}"), epoch, url, "UA") }
        assertNotNull(page.collect(raw("{}"), page.started(), url, "UA"))
    }
    @Test fun challengeClearsWhenSameViewContainsCompletedJson() {
        val page = SitePage("animepahe", url)
        val epoch = page.started()
        val challenge = "<html><title>Just a moment</title><script src='/cdn-cgi/challenge-platform/x'></script></html>"
        assertNull(page.collect(raw("Please wait", challenge), epoch, url, "UA"))
        assertTrue(page.challenged)
        assertNotNull(page.collect(raw("{}"), epoch, url, "UA"))
        assertFalse(page.challenged)
    }
    @Test fun ordinaryJsdIsNotAChallengeAndIncompleteJsonIsNotSuccess() {
        val page = SitePage("animepahe", url)
        val epoch = page.started()
        assertNotNull(page.collect(raw("{}", "<title>AnimePahe</title><script src='/cdn-cgi/challenge-platform/jsd/api.js'></script>"), epoch, url, "UA"))
        assertThrows(Exception::class.java) { page.collect(raw("{\"data\":"), epoch, url, "UA") }
    }
    @Test fun kwikReturnsFullHtmlAsUntrustedInput() {
        val target = "https://kwik.cx/e/test"
        val page = SitePage("kwik", target)
        val html = "<html><script>var providerData = 42;</script></html>"
        val value = JSONObject(page.collect(raw(html, html), page.started(), target, "UA")!!)
        assertEquals(html, value.getString("body"))
    }
    @Test fun nativeUtf8LimitRejectsOversizedPageText() {
        val page = SitePage("kwik", "https://kwik.cx/e/test")
        val body = "x".repeat(262145)
        val epoch = page.started()
        assertThrows(IllegalArgumentException::class.java) { page.collect(raw(body), epoch, "https://kwik.cx/e/test", "UA") }
    }
}
