package dev.anyplay.webview.protocol

import java.util.Base64
import org.json.JSONObject

/** Wire budgets are independent of decoded HTTP-body and final-result limits. */
object FetchExchange {
    const val SCRIPT_LIMIT = 786432
    const val REQUEST_LIMIT = 524288
    const val RESPONSE_LIMIT = 2097152
    private fun headers(value: Any) {
        require(value is JSONObject && value.length() <= 64)
        require(value.toString().toByteArray(Charsets.UTF_8).size <= 32768)
        for (key in value.keys()) {
            val v = value.get(key)
            require(key.matches(Regex("[A-Za-z0-9!#$%&'*+.^_`|~-]{1,128}")))
            require(v is String && v.length <= 8192 && v.all { it.code in 32..126 })
        }
    }
    private fun body(value: Any, limit: Int) {
        require(value is String && value.length <= ((limit + 2) / 3) * 4)
        require(Base64.getDecoder().decode(value).size <= limit)
    }
    private fun parse(text: String, limit: Int, fields: Set<String>): JSONObject {
        require(text.toByteArray(Charsets.UTF_8).size <= limit)
        val obj = StrictJson.objectFromText(text)
        require(obj.keys().asSequence().toSet() == fields)
        require(obj.get("id") is Int && obj.getInt("id") in 1..8)
        headers(obj.get("headers"))
        return obj
    }
    fun request(text: String): JSONObject = parse(text, REQUEST_LIMIT,
        setOf("id", "url", "method", "headers", "body")).also {
        val url = it.get("url")
        require(url is String && url.length in 1..8192)
        require(it.get("method") in setOf("GET", "POST"))
        if (!it.isNull("body")) body(it.get("body"), 262500)
    }
    fun response(text: String): JSONObject = parse(text, RESPONSE_LIMIT,
        setOf("id", "status", "headers", "body")).also {
        require(it.get("status") is Int && it.getInt("status") in 200..299)
        body(it.get("body"), 1048576)
    }
}
