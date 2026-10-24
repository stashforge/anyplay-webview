package dev.anyplay.webview.server

import dev.anyplay.webview.auth.PairingStore
import dev.anyplay.webview.auth.RequestSigning
import dev.anyplay.webview.protocol.StrictJson
import fi.iki.elonen.NanoHTTPD
import java.io.FilterInputStream
import java.io.InputStream
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.Collections
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import org.json.JSONObject

class LoopbackServer(
    private val auth: PairingStore,
    private val now: () -> Long,
    private val dispatch: (String, String, JSONObject) -> JSONObject,
    port: Int = 18765,
    private val activity: () -> Unit = {},
) : NanoHTTPD("127.0.0.1", port) {
    private val signing = RequestSigning(auth, System::currentTimeMillis)
    val serverId get() = signing.serverId
    private data class SignedRequest(val nonce: String, val timestamp: Long, val bodyHash: String)
    init { setAsyncRunner(BoundedRunner()) }

    override fun createClientHandler(socket: Socket, input: InputStream): ClientHandler {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        val bounded = object : FilterInputStream(input) {
            private fun checkTime() {
                val left = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime())
                if (left <= 0) throw SocketTimeoutException()
                socket.soTimeout = left.toInt().coerceAtLeast(1)
            }
            override fun read(): Int { checkTime(); return input.read() }
            override fun read(b: ByteArray, off: Int, len: Int): Int { checkTime(); return input.read(b, off, len) }
        }
        return ClientHandler(RequestGate(bounded, "127.0.0.1:$listeningPort"), socket)
    }

    override fun serve(session: IHTTPSession): Response {
        var signed: SignedRequest? = null
        return try {
            val path = session.uri
            val method = session.method.name
            if (method != "POST" || path !in setOf("/v1/pair", "/v1/prove")) {
                val header = session.headers["authorization"] ?: ""
                val pieces = header.removePrefix("Anyplay-HMAC ").split(':')
                val hash = session.headers["x-anyplay-content-sha256"].orEmpty()
                val timestamp = session.headers["x-anyplay-time"]?.toLongOrNull()
                if (!header.startsWith("Anyplay-HMAC ") || pieces.size != 2 || timestamp == null
                    || session.headers["x-anyplay-server"] != serverId
                    || !signing.authorize(pieces[0], pieces[1], method, path, hash, timestamp)) {
                    return reply(Response.Status.UNAUTHORIZED, JSONObject().put("error", "authentication_failed"), false)
                }
                signed = SignedRequest(pieces[0], timestamp, hash)
            }
            val length = session.headers["content-length"]?.toIntOrNull() ?: 0
            val limit = if (signed == null) 4096 else 3145728
            if (length !in 0..limit) return reply(Response.Status.BAD_REQUEST, JSONObject(), false, signed)
            val bytes = ByteArray(length)
            var position = 0
            while (position < length) {
                val count = session.inputStream.read(bytes, position, length - position)
                if (count < 0) return reply(Response.Status.BAD_REQUEST, JSONObject(), false, signed)
                position += count
            }
            if (signed != null && !RequestSigning.equal(signed.bodyHash, RequestSigning.digest(bytes))) {
                return reply(Response.Status.BAD_REQUEST, JSONObject(), false, signed)
            }
            val body = if (length == 0) JSONObject() else {
                if (session.headers["content-type"] != "application/json") {
                    return reply(Response.Status.BAD_REQUEST, JSONObject(), false, signed)
                }
                val text = Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString()
                StrictJson.objectFromText(text)
            }
            if (path == "/v1/pair" && method == "POST") {
                require(body.keys().asSequence().toSet() == setOf("code"))
                val code = body.get("code")
                val token = if (code is String && code.length <= 64) auth.exchange(code, now()) else null
                if (token == null) reply(Response.Status.FORBIDDEN, JSONObject().put("error", "pairing_failed"), false)
                else { activity(); reply(Response.Status.OK, JSONObject().put("token", token)) }
            } else if (path == "/v1/prove" && method == "POST") {
                require(body.keys().asSequence().toSet() == setOf("client_nonce"))
                val proof = signing.prove(body.getString("client_nonce"))
                if (proof == null) reply(Response.Status.FORBIDDEN, JSONObject(), false)
                else reply(Response.Status.OK, JSONObject().put("server_id", serverId).put("proof", proof))
            } else { activity(); reply(Response.Status.OK, dispatch(method, path, body), signed = signed) }
        } catch (_: IllegalStateException) {
            reply(Response.Status.CONFLICT, JSONObject().put("error", "state_conflict"), false, signed)
        } catch (_: Exception) {
            reply(Response.Status.BAD_REQUEST, JSONObject().put("error", "invalid_request"), false, signed)
        }
    }

    private fun reply(status: Response.Status, data: JSONObject, ok: Boolean = true, signed: SignedRequest? = null): Response {
        data.put("app", "anyplay-webview").put("protocol", 1).put("ok", ok)
        val text = data.toString()
        return newFixedLengthResponse(status, "application/json", text).apply {
            signed?.let { request ->
                signing.responseProof(request.nonce, request.timestamp, status.requestStatus, text.toByteArray(Charsets.UTF_8))
                    ?.let { addHeader("X-Anyplay-Response", it) }
            }
            addHeader("Cache-Control", "no-store")
            addHeader("Connection", "close")
            setKeepAlive(false)
        }
    }

    private class BoundedRunner : AsyncRunner {
        private val handlers = Collections.synchronizedSet(mutableSetOf<ClientHandler>())
        private val pool = ThreadPoolExecutor(0, 8, 5, TimeUnit.SECONDS, SynchronousQueue<Runnable>())
        override fun exec(handler: ClientHandler) {
            handlers.add(handler)
            try { pool.execute(handler) }
            catch (_: RejectedExecutionException) { handlers.remove(handler); handler.close() }
        }
        override fun closed(handler: ClientHandler) { handlers.remove(handler) }
        override fun closeAll() {
            synchronized(handlers) { handlers.toList().forEach { it.close() }; handlers.clear() }
            pool.shutdownNow()
        }
    }
}
