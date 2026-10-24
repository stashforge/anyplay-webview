package dev.anyplay.webview.profiles

import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.StringReader
import java.net.URI

/** Website capability is fixed native policy, not a caller-provided allowlist. */
object SitePolicy {
    val profiles = setOf("animepahe", "kwik")
    const val BODY_LIMIT = 262144
    private val hosts = mapOf(
        "animepahe" to setOf("animepahe.pw", "animepahe.org", "animepahe.com", "animepahe.ru"),
        "kwik" to setOf("kwik.cx", "kwik.si"),
    )
    private val resources = setOf("challenges.cloudflare.com", "cdnjs.cloudflare.com", "cdn.jsdelivr.net")

    private fun uri(url: String): URI {
        require(url.length in 1..8192 && url.none { it.isWhitespace() || it.code < 32 || it == '\\' || it.code == 127 })
        require(!Regex("%(?:0[0-9a-f]|1[0-9a-f]|7f|5c)", RegexOption.IGNORE_CASE).containsMatchIn(url))
        val parsed = URI(url)
        require(parsed.scheme == "https" && parsed.host != null && parsed.rawUserInfo == null
            && parsed.port in setOf(-1, 443) && parsed.rawFragment == null)
        return parsed
    }
    fun validate(profile: String, url: String): String {
        require(uri(url).host in checkNotNull(hosts[profile]))
        return url
    }
    fun request(profile: String, text: String): String {
        val url = JsonReader(StringReader(text)).use { reader ->
            reader.setStrictness(Strictness.STRICT)
            reader.setNestingLimit(2)
            reader.beginObject()
            require(reader.hasNext() && reader.nextName() == "url" && reader.peek() == JsonToken.STRING)
            val value = reader.nextString()
            require(!reader.hasNext())
            reader.endObject()
            require(reader.peek() == JsonToken.END_DOCUMENT)
            value
        }
        return validate(profile, url)
    }
    fun origin(url: String): String = uri(url).let { "https://${it.host}" }
    fun navigation(base: String, target: String): Boolean = try { origin(base) == origin(target) } catch (_: Exception) { false }
    fun resource(base: String, target: String): Boolean = try {
        navigation(base, target) || uri(target).host in resources
    } catch (_: Exception) { false }
    fun allowed(base: String, target: String, mainFrame: Boolean): Boolean =
        if (mainFrame) navigation(base, target) else resource(base, target)
}
