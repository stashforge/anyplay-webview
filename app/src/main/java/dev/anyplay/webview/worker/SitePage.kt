package dev.anyplay.webview.worker

import dev.anyplay.webview.profiles.SitePolicy
import dev.anyplay.webview.protocol.StrictJson
import java.net.URI
import org.json.JSONArray
import org.json.JSONObject

/** Provider-owned DOM is data, never an authentication or HTTP status proof. */
class SitePage(profile: String, private val target: String) {
    init { SitePolicy.validate(profile, target) }
    val expectsJson = profile == "animepahe" && URI(target).path.trimEnd('/') == "/api"
    var generation = 0L
        private set
    var challenged = false
        private set
    private var errorStatus: Int? = null

    fun started(): Long {
        generation++
        challenged = false
        errorStatus = null
        return generation
    }
    fun httpError(status: Int) { require(status in 400..599); errorStatus = status }

    fun collect(raw: String, epoch: Long, currentUrl: String?, userAgent: String): String? {
        if (epoch != generation || currentUrl != target) return null
        require(raw.length <= 2097152)
        StrictJson.validateValue(raw)
        val values = JSONArray(raw)
        require(values.length() == 2 && values.get(0) is String && values.get(1) is String)
        val body = values.getString(0)
        val html = values.getString(1)
        require(body.toByteArray(Charsets.UTF_8).size <= SitePolicy.BODY_LIMIT && html.length <= 32768)
        val title = Regex("<title\\b[^>]*>\\s*([^<]+)</title\\s*>", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.get(1) ?: ""
        val marker = html.contains("/cdn-cgi/challenge-platform/") || html.contains("cf-chl-")
        challenged = marker && Regex("just a moment|attention required|checking your browser", RegexOption.IGNORE_CASE)
            .containsMatchIn(title)
        if (challenged) return null
        require(errorStatus == null) { "Main-frame HTTP error" }
        require(body.isNotBlank())
        if (expectsJson) {
            require(body.trimStart().firstOrNull() in setOf('{', '['))
            StrictJson.validateValue(body)
        }
        // 200 is a compatibility success value, not an observed network status.
        val result = JSONObject().put("url", target).put("status", 200).put("body", body)
            .put("headers", JSONObject()
                .put("Content-Type", if (expectsJson) "application/json" else "text/html")
                .put("X-Anyplay-Body-Source", "untrusted-webview-dom")
                .put("X-Anyplay-Status-Source", "inferred-no-main-frame-http-error"))
            .put("user_agent", userAgent).toString()
        require(result.toByteArray(Charsets.UTF_8).size <= 1048576)
        return result
    }
}
