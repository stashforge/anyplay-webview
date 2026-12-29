package dev.anyplay.webview.player

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import org.json.JSONArray
import org.json.JSONObject

/** Public VIEW accepts media only. Never forward caller flags, options or commands. */
class OpenMediaActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        runCatching {
            require(intent.action == Intent.ACTION_VIEW && PlayerActivity.bridge.current() == null)
            val url = Playback.source(requireNotNull(intent.dataString))
            require(url.startsWith("https://"))
            val tracks = JSONArray(intent.getStringExtra("tracks") ?: "[]")
            for ((key, kind) in listOf("audio_urls" to "audio", "subtitle_urls" to "sub")) {
                intent.getStringArrayExtra(key)?.forEachIndexed { index, link ->
                    tracks.put(JSONObject().put("kind", kind).put("url", link).put("default", index == 0))
                }
            }
            val body = JSONObject().put("tracks", tracks)
            MediaRequest.parse(body, external = true)
            val start = intent.getLongExtra("position", 0L).coerceAtLeast(0) / 1000.0
            startActivity(Intent(this, PlayerActivity::class.java).apply {
                data = android.net.Uri.parse(url)
                putExtra("title", this@OpenMediaActivity.intent.getStringExtra("title")?.take(240))
                putExtra("externalMedia", body.toString())
                putExtra("start", start)
            })
        }.onFailure {
            android.widget.Toast.makeText(this, "Cannot open this stream", android.widget.Toast.LENGTH_SHORT).show()
        }
        finish()
    }
}
