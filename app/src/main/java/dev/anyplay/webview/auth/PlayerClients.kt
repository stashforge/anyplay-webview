package dev.anyplay.webview.auth

data class PairedClient(val id: String, val name: String, val scope: String)

/** Each paired client gets an independent replay cache, boot challenge, and permission scope. */
class PlayerClients(
    saved: Map<String, String> = emptyMap(),
    savedScopes: Map<String, String> = emptyMap(),
    private val persist: (Map<String, String>) -> Unit = {},
    private val persistScopes: (Map<String, String>) -> Unit = {},
) {
    constructor(persist: (Map<String, String>) -> Unit) : this(emptyMap(), emptyMap(), persist, {})
    private val clients = saved.toMutableMap()
    private val scopes = saved.keys.associateWith { savedScopes[it]?.takeIf(::validScope) ?: SCOPE_PLAYER }.toMutableMap()
    private val signers = mutableMapOf<String, RequestSigning>()
    private var pending = PairingStore()
    private var pendingScopeValue = SCOPE_PLAYER

    companion object {
        const val SCOPE_FULL = "full"
        const val SCOPE_WEBVIEW = "webview"
        const val SCOPE_PLAYER = "player"

        fun validScope(scope: String) = scope in setOf(SCOPE_FULL, SCOPE_WEBVIEW, SCOPE_PLAYER)
        fun scopeLabel(scope: String) = when (scope) {
            SCOPE_FULL -> "WebView + player"
            SCOPE_WEBVIEW -> "WebView only"
            else -> "Player only"
        }
        fun id(token: String) = RequestSigning.digest(token.toByteArray()).take(32)
    }

    @Synchronized fun start(now: Long, scope: String = SCOPE_PLAYER): String {
        require(validScope(scope))
        pendingScopeValue = scope
        pending = PairingStore()
        return pending.startPairing(now)
    }
    @Synchronized fun pendingScope(): String = pendingScopeValue
    @Synchronized fun cancel() { pending = PairingStore() }
    @Synchronized fun active(now: Long) = pending.hasActivePairing(now)

    @Synchronized fun pair(name: String, code: String, now: Long): String? {
        require(name.matches(Regex("[A-Za-z0-9][A-Za-z0-9 ._-]{0,39}")))
        val token = pending.exchange(code, now) ?: return null
        val scope = pendingScopeValue
        // Save the scope before the credential becomes usable, including after a restart.
        persistScopes(scopes + (token to scope))
        persist(clients + (token to name))
        clients[token] = name
        scopes[token] = scope
        return token
    }

    @Synchronized fun names() = clients.mapKeys { id(it.key) }
    @Synchronized fun scope(client: String): String? {
        val token = clients.keys.find { id(it) == client } ?: return null
        return scopes[token] ?: SCOPE_PLAYER
    }
    @Synchronized fun canAccessPlayer(client: String): Boolean =
        scope(client) in setOf(SCOPE_FULL, SCOPE_PLAYER)
    @Synchronized fun canAccessWebView(client: String): Boolean =
        scope(client) in setOf(SCOPE_FULL, SCOPE_WEBVIEW)
    @Synchronized fun entries(): List<PairedClient> =
        clients.map { (token, name) -> PairedClient(id(token), name, scopes[token] ?: SCOPE_PLAYER) }
            .sortedBy { it.name.lowercase() }

    @Synchronized fun signer(client: String): RequestSigning? {
        signers[client]?.let { return it }
        val token = clients.keys.find { id(it) == client } ?: return null
        return RequestSigning(PairingStore(token), System::currentTimeMillis).also { signers[client] = it }
    }

    @Synchronized fun revoke(client: String) {
        val token = clients.keys.find { id(it) == client } ?: return
        persist(clients - token)
        persistScopes(scopes - token)
        clients.remove(token)
        scopes.remove(token)
        signers.remove(client)
    }
}
