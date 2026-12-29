package dev.anyplay.webview

import dev.anyplay.webview.auth.PlayerClients
import dev.anyplay.webview.player.Playback
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PlayerTest {
    @Test fun swipeIsRelativeAndStaysInsideMedia() {
        assertEquals(30.0, dev.anyplay.webview.player.swipeTarget(0.0, 600.0, 600.0), 0.01)
        assertEquals(0.0, dev.anyplay.webview.player.swipeTarget(5.0, -500.0, 60.0), 0.01)
        assertEquals(60.0, dev.anyplay.webview.player.swipeTarget(50.0, 500.0, 60.0), 0.01)
    }
    @Test fun pairingAndSelectiveRevocationSurviveRestart() {
        var saved = emptyMap<String, String>()
        val clients = PlayerClients { saved = it }
        assertNull(clients.pair("a", "000000000000", 0))
        val code = clients.start(0)
        val first = PlayerClients.id(clients.pair("a", code, 1)!!)
        assertNull(clients.pair("b", code, 2))
        val second = PlayerClients.id(clients.pair("b", clients.start(3), 4)!!)
        assertEquals(mapOf(first to "a", second to "b"), PlayerClients(saved).names())
        clients.revoke(first)
        assertNull(clients.signer(first))
        assertNull(PlayerClients(saved).signer(first))
        assertNotNull(PlayerClients(saved).signer(second))
        val cancelled = clients.start(5)
        clients.cancel()
        assertNull(clients.pair("a", cancelled, 6))
    }

    @Test fun explicitReleaseRespectsOwnerAndSuppliedSession() {
        val player = Playback { 0L }
        player.attach { JSONObject() }
        fun call(owner: String, action: String, session: String? = null) =
            player.route(owner, JSONObject().put("action",action).put("session",session)).getString("state")
        assertEquals("ready", call("a","play","one"))
        assertEquals("busy", call("b","release"))
        assertEquals("busy", call("a","release","old"))
        assertEquals("released", call("a","release"))
        assertNull(player.current())
    }

    @Test fun exclusiveControlWithExpiryAndLocalRelease() {
        var now = 0L
        val player = Playback { now }
        fun call(client: String, action: String) =
            player.route(client, JSONObject().put("action", action)).getString("state")
        assertEquals("open_player", call("a", "play"))
        player.attach { JSONObject() }
        assertEquals("ready", call("a", "play"))
        assertEquals("busy", call("b", "stop"))
        now = 25000
        assertEquals("ready", call("a", "status"))
        now = 30001
        assertEquals("busy", call("b", "play"))
        now = 55000
        assertEquals("ready", call("b", "play"))
        player.release("a")
        assertEquals("busy", call("a", "play"))
        player.release()
        assertEquals("ready", call("a", "play"))
        assertEquals("released", call("a", "release"))
        assertEquals("unclaimed", call("b", "status"))
    }

    @Test fun restrictedMediaSources() {
        for (url in listOf("file:///data/local", "fd://2", "http://example.org/", "https://a:b@example.org/"))
            assertThrows(IllegalArgumentException::class.java) { Playback.source(url) }
        assertEquals("http://127.0.0.1:8080/x", Playback.source("http://127.0.0.1:8080/x"))
    }

    @Test fun lifecycleReportsBackgroundCloseAndRetainsLastPlaybackBriefly() {
        var now = 0L
        val player = Playback { now }
        val handler: (JSONObject) -> JSONObject = { body ->
            JSONObject()
                .put("media", "loaded")
                .put("position", 42.5)
                .put("duration", 120.0)
                .put("eof", body.optString("action") == "close")
                .put("remote", true)
        }
        assertEquals("closed", player.lifecycle())
        assertFalse(player.alive())
        player.attach(handler, "foreground")
        assertTrue(player.alive())
        assertEquals("foreground", player.lifecycle())
        val play = player.route("cli", JSONObject().put("action", "play").put("session", "s1"))
        assertEquals("ready", play.getString("state"))
        assertEquals("foreground", play.getString("lifecycle"))

        // Still alive and closable when backgrounded.
        player.setLifecycle(handler, "background")
        assertTrue(player.alive())
        assertEquals("background", player.lifecycle())
        val status = player.route("cli", JSONObject().put("action", "status").put("session", "s1"))
        assertEquals("background", status.getString("lifecycle"))
        assertTrue(status.getBoolean("remote"))
        val closed = player.route("cli", JSONObject().put("action", "close").put("session", "s1"))
        assertEquals("ready", closed.getString("state"))
        assertEquals("background", closed.getString("lifecycle"))

        // After Activity destroys, open_player exposes last_playback until 60s expiry.
        player.detach(handler)
        assertFalse(player.alive())
        assertEquals("closed", player.lifecycle())
        now = 10_000L
        val after = player.route("cli", JSONObject().put("action", "status").put("session", "s1"))
        assertEquals("open_player", after.getString("state"))
        assertEquals("closed", after.getString("lifecycle"))
        assertFalse(player.route("other", JSONObject().put("action","status").put("session","s1")).has("last_playback"))
        val snap = after.getJSONObject("last_playback")
        assertEquals(42.5, snap.getDouble("position"), 0.01)
        assertTrue(snap.getBoolean("eof"))

        now = 61_000L
        val expired = player.route("cli", JSONObject().put("action", "status").put("session", "s1"))
        assertFalse(expired.has("last_playback"))
    }

    @Test fun threeScopeClientsPersistAndEnforcePermissions() {
        var names = emptyMap<String, String>()
        var scopes = emptyMap<String, String>()
        val store = PlayerClients(
            persist = { names = it },
            persistScopes = { scopes = it },
        )
        val fullCode = store.start(0, PlayerClients.SCOPE_FULL)
        val fullId = PlayerClients.id(store.pair("AnyplayCLI", fullCode, 1)!!)
        val webCode = store.start(2, PlayerClients.SCOPE_WEBVIEW)
        val webId = PlayerClients.id(store.pair("SearchCLI", webCode, 3)!!)
        val playCode = store.start(4, PlayerClients.SCOPE_PLAYER)
        val playId = PlayerClients.id(store.pair("RemoteApp", playCode, 5)!!)

        val reloaded = PlayerClients(names, scopes)
        assertTrue(reloaded.canAccessWebView(fullId) && reloaded.canAccessPlayer(fullId))
        assertTrue(reloaded.canAccessWebView(webId) && !reloaded.canAccessPlayer(webId))
        assertTrue(!reloaded.canAccessWebView(playId) && reloaded.canAccessPlayer(playId))
        assertEquals(3, reloaded.entries().size)

        reloaded.revoke(webId)
        assertNull(reloaded.scope(webId))
        assertNotNull(reloaded.scope(fullId))
        assertNotNull(reloaded.scope(playId))
    }
}
