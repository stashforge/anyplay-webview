package dev.anyplay.webview.player

import org.json.JSONObject
import java.net.URI

/** One remote owner, renewed by polling. Local UI always has priority. */
class Playback(private val clock: () -> Long) {
    private var owner: String? = null
    private var session = ""
    private var until = 0L
    private var target: ((JSONObject) -> JSONObject)? = null
    private var lifecycleState = "closed"
    private var lastPlayback: JSONObject? = null
    private var lastPlaybackUntil = 0L
    private var lastSession = ""
    private var lastOwner: String? = null

    @Synchronized fun attach(handler: (JSONObject) -> JSONObject) = attach(handler, "foreground")

    @Synchronized fun attach(handler: (JSONObject) -> JSONObject, lifecycle: String) {
        owner = null
        target = handler
        lifecycleState = lifecycle
    }
    @Synchronized fun setLifecycle(handler: (JSONObject) -> JSONObject, lifecycle: String) {
        if (target === handler && lifecycle in setOf("foreground", "background")) {
            lifecycleState = lifecycle
        }
    }
    @Synchronized fun recordFinalPlayback(handler: (JSONObject) -> JSONObject, snapshot: JSONObject) {
        if (target === handler && owner != null) {
            lastOwner = owner
            lastPlayback = JSONObject(snapshot.toString())
            lastPlaybackUntil = clock() + 60_000L
            lastSession = session
        }
    }
    @Synchronized fun detach(handler: (JSONObject) -> JSONObject) {
        if (target === handler) {
            owner = null
            target = null
            lifecycleState = "closed"
        }
    }
    @Synchronized fun release(client: String? = null) {
        if (client == null || owner == client) owner = null
    }
    @Synchronized fun requestClose() {
        val run = target ?: return
        runCatching { run(JSONObject().put("action", "close")) }
        owner = null
    }
    @Synchronized fun current(): String? {
        if (clock() >= until) owner = null
        return owner
    }
    @Synchronized fun alive() = target != null
    @Synchronized fun opened() = target != null
    @Synchronized fun lifecycle() = if (target == null) "closed" else lifecycleState

    private fun freshLastPlayback(client: String, key: String): JSONObject? {
        val snap = lastPlayback ?: return null
        if (clock() >= lastPlaybackUntil) {
            lastPlayback = null
            lastSession = ""
            return null
        }
        return if (lastOwner == client && key == lastSession) JSONObject(snap.toString()) else null
    }

    @Synchronized fun route(client: String, body: JSONObject): JSONObject {
        val action = body.getString("action")
        val key = body.optString("session", "")
        require(key.length <= 64)
        val run = target ?: return JSONObject()
            .put("state", "open_player")
            .put("lifecycle", "closed")
            .apply { freshLastPlayback(client, key)?.let { put("last_playback", it) } }
        val active = current()
        // A separate CLI invocation can explicitly release its own current lease.
        val releaseCurrent = action == "release" && !body.has("session")
        if (active != null && (active != client || (!releaseCurrent && key != session)))
            return JSONObject().put("state", "busy")
        if (action == "release" && active != null) {
            release(client)
            return JSONObject().put("state", "released").put("lifecycle", lifecycleState)
        }
        if (active == null && action != "play") {
            return JSONObject()
                .put("state", "unclaimed")
                .put("lifecycle", lifecycleState)
                .apply { freshLastPlayback(client, key)?.let { put("last_playback", it) } }
        }
        if (action == "play") {
            lastPlayback = null
            lastPlaybackUntil = 0L
            lastSession = ""
        }
        val result = run(body)
        if (!result.has("lifecycle")) result.put("lifecycle", lifecycleState)
        if (action == "close" || action == "stop") {
            lastOwner = client
            lastPlayback = JSONObject()
                .put("position", result.optDouble("position", 0.0))
                .put("duration", result.optDouble("duration", 0.0))
                .put("eof", result.optBoolean("eof", false))
                .put("media", result.optString("media", "idle"))
            lastPlaybackUntil = clock() + 60_000L
            lastSession = key
        }
        session = key
        owner = if (action == "stop" || action == "close") null else client
        until = clock() + 30000
        return result.put("state", "ready")
    }

    companion object {
        fun source(value: String): String {
            val uri = URI(value)
            require(value.length <= 16384 && uri.userInfo == null && !uri.host.isNullOrEmpty())
            require(uri.scheme == "https" || (uri.scheme == "http" && uri.host == "127.0.0.1"))
            return value
        }
    }
}
