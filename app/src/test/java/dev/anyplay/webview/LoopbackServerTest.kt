package dev.anyplay.webview

import dev.anyplay.webview.auth.PairingStore
import dev.anyplay.webview.auth.PlayerClients
import dev.anyplay.webview.auth.RequestSigning
import java.util.UUID
import dev.anyplay.webview.server.LoopbackServer
import dev.anyplay.webview.server.RequestGate
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.Socket
import java.net.URL
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LoopbackServerTest {
    @Test fun framingRejectsBeforeBodyAllocation() {
        val prefix = "POST /v1/jobs HTTP/1.1\r\nHost: 127.0.0.1:18765\r\n"
        val suffix = "Content-Length: 2\r\n\r\n{}"
        for (bad in listOf("Authorization: a\r\nAuthorization: b\r\n",
            "Transfer-Encoding: chunked\r\n", "Content-Length: 1\r\n",
            "Origin: null\r\n", "Bad Header: x\r\n", "X: " + "x".repeat(8192) + "\r\n")) {
            assertThrows(IOException::class.java) {
                RequestGate(ByteArrayInputStream((prefix + bad + suffix).toByteArray()), "127.0.0.1:18765").read()
            }
        }
        for (length in listOf("-1", "3145729", "abc")) {
            assertThrows(IOException::class.java) {
                RequestGate(ByteArrayInputStream((prefix + "Content-Length: $length\r\n\r\n").toByteArray()), "127.0.0.1:18765").read()
            }
        }
    }
    @Test fun preservesFramedBodyAndRejectsNonlocalHost() {
        val good = "POST /v1/pair HTTP/1.1\r\nHost: 127.0.0.1:18765\r\nContent-Length: 2\r\n\r\n{}"
        assertEquals(good, RequestGate(ByteArrayInputStream(good.toByteArray()), "127.0.0.1:18765").readBytes().toString(Charsets.US_ASCII))
        assertThrows(IOException::class.java) {
            RequestGate(ByteArrayInputStream(good.replace("127.0.0.1", "example.com").toByteArray()), "127.0.0.1:18765").read()
        }
    }
    @Test fun authenticatedLocalRoutesAndPairing() {
        var calls = 0
        val auth = PairingStore()
        val code = auth.startPairing(0)
        val clients = PlayerClients()
        var released = ""
        val server = LoopbackServer(auth, { 1L }, { _, _, _ -> calls++; JSONObject().put("value", 4) }, 0, clients, webRelease = { released = it })
        server.start(5000, true)
        try {
            fun request(path: String, bearer: String? = null, body: String? = null, named: Boolean = false): Pair<Int, String> {
                val c = URL("http://127.0.0.1:${server.listeningPort}$path").openConnection() as HttpURLConnection
                c.connectTimeout = 1000; c.readTimeout = 1000
                if (bearer != null) {
                    val nonce = UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", "")
                    val timestamp = System.currentTimeMillis()
                    val hash = RequestSigning.digest(body?.toByteArray() ?: byteArrayOf())
                    val method = if (body == null) "GET" else "POST"
                    val id = PlayerClients.id(bearer)
                    val serverId = if (named) clients.signer(id)!!.serverId else server.serverId
                    if (named) c.setRequestProperty("X-Anyplay-Client", id)
                    val signature = RequestSigning.hmac(bearer, "request:v1\n$serverId\n$nonce\n$timestamp\n$method\n$path\n$hash")
                    c.setRequestProperty("Authorization", "Anyplay-HMAC $nonce:$signature")
                    c.setRequestProperty("X-Anyplay-Server", serverId)
                    c.setRequestProperty("X-Anyplay-Time", timestamp.toString())
                    c.setRequestProperty("X-Anyplay-Content-SHA256", hash)
                }
                if (body != null) {
                    c.requestMethod = "POST"; c.doOutput = true
                    c.setRequestProperty("Content-Type", "application/json")
                    c.outputStream.use { it.write(body.toByteArray()) }
                }
                val status = c.responseCode
                val text = (if (status == 200) c.inputStream else c.errorStream).use { it.readBytes().toString(Charsets.UTF_8) }
                c.disconnect(); return status to text
            }
            assertEquals("127.0.0.1", server.hostname)
            assertEquals(401, request("/v1/health").first)
            assertEquals(0, calls)
            val token = JSONObject(request("/v1/pair", body = JSONObject().put("code", code).toString()).second).getString("token")
            assertEquals(200, request("/v1/health", token).first)
            assertEquals(1, calls)
            assertEquals(401, request("/v1/jobs/private", "wrong").first)
            val other = LoopbackServer(auth, { 1L }, { _, _, _ -> JSONObject() }, server.listeningPort)
            assertThrows(IOException::class.java) { other.start(5000, true) }
            other.stop()
            Socket("127.0.0.1", server.listeningPort).use { socket ->
                socket.soTimeout = 1000
                socket.getOutputStream().write(("GET /v1/health?token=$token HTTP/1.1\r\nHost: 127.0.0.1:${server.listeningPort}\r\n\r\n").toByteArray())
                socket.shutdownOutput()
                socket.getInputStream().readBytes()
            }
            assertEquals(1, calls)
            val player = clients.pair("Player", clients.start(0), 1)!!
            val probe = request("/v1/health", player, named = true)
            assertEquals(200, probe.first)
            assertEquals("player", JSONObject(probe.second).getString("worker"))
            assertEquals(403, request("/v1/sessions", player, "{}", true).first)
            val web = clients.pair("Web", clients.start(0, PlayerClients.SCOPE_WEBVIEW), 1)!!
            assertEquals(403, request("/v1/player", web, "{}", true).first)
            assertEquals(403, request("/v1/shutdown", web, "{}", true).first)
            assertEquals(200, request("/v1/sessions/test/close", web, "{}", true).first)
            assertEquals(PlayerClients.id(web), released)
        } finally { server.stop() }
    }
}
