package dev.anyplay.webview.player

import org.json.JSONObject

internal data class MenuItems(val labels: List<String> = emptyList(), val current: Int = -1, val details: List<String> = emptyList(),
                              val titles: List<String> = emptyList(), val artwork: List<String> = emptyList()) {
    fun accepts(index: Int) = index in labels.indices && index != current
}

internal data class ExternalTrack(val kind: String, val url: String, val title: String,
                                  val language: String, val selected: Boolean) {
    fun command() = arrayOf("$kind-add", url, if (selected) "select" else "auto", title, language)
}

internal data class MediaRequest(
    val tracks: List<ExternalTrack> = emptyList(),
    val episodes: MenuItems = MenuItems(),
    val mirrors: MenuItems = MenuItems(),
    val message: String = "",
    val referer: String = "",
    val agent: String = "",
    val transport: String = "",
    val mirrorAction: String = "mirror",
    val origin: String = ""
) {
    fun orderedTracks(audio: String, subtitles: String): List<ExternalTrack> =
        tracks.groupBy { it.kind }.flatMap { (kind, group) ->
            val preferred = if (kind == "audio") audio else subtitles
            val chosen = dev.anyplay.webview.bestLanguageMatch(group, preferred) { it.language }?.first
                ?: group.firstOrNull { it.selected }
            group.map { it.copy(selected = it === chosen) }
        }.sortedByDescending { it.selected }

    companion object {
        fun readMenu(body: JSONObject, key: String, limit: Int): MenuItems {
            val array = body.optJSONArray(key) ?: return MenuItems()
            require(array.length() in 1..limit)
            val current = body.getInt(key + "_index")
            require(current in 0 until array.length())
            val details = body.optJSONArray(key + "_details")
            val titles = body.optJSONArray(key + "_titles")
            val artwork = body.optJSONArray(key + "_artwork")
            return MenuItems(List(array.length()) { array.getString(it).take(120) }, current,
                List(array.length()) { details?.optString(it)?.take(40).orEmpty() },
                List(array.length()) { titles?.optString(it)?.take(160).orEmpty() },
                List(array.length()) { artwork?.optString(it)?.takeIf { url -> url.length <= 2048 && url.startsWith("https://") }.orEmpty() })
        }

        fun parse(body: JSONObject, external: Boolean = false): MediaRequest {
            val array = body.optJSONArray("tracks")
            val count = array?.length() ?: 0
            require(count <= 64)
            val tracks = List(count) {
                val item = checkNotNull(array).getJSONObject(it)
                val kind = item.getString("kind")
                require(kind == "audio" || kind == "sub")
                val url = Playback.source(item.getString("url"))
                require(!external || url.startsWith("https://"))
                ExternalTrack(kind, url, item.optString("title").take(120),
                    item.optString("lang").take(32), item.optBoolean("default", false))
            }
            if (external) return MediaRequest(tracks)
            fun header(key: String) = body.optString(key).also { value ->
                require(value.length <= 2048 && value.none { it.isISOControl() })
            }
            val origin = header("origin")
            if (origin.isNotEmpty()) {
                val uri = java.net.URI(Playback.source(origin))
                require(uri.scheme == "https" && origin == "https://" + uri.rawAuthority && ',' !in origin)
            }
            val legacy = !body.has("mirrors") && body.has("qualities")
            val transport = when {
                body.optString("url").startsWith("https://") -> "Direct"
                body.optString("transport") == "Local" -> "Local"
                else -> "Proxy"
            }
            return MediaRequest(tracks, readMenu(body, "episodes", 101),
                readMenu(body, if (legacy) "qualities" else "mirrors", 128),
                body.optString("osd").take(300), header("referer"), header("agent"),
                transport, if (legacy) "quality" else "mirror", origin)
        }
    }
}
