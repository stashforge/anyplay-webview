package dev.anyplay.webview.server

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.SequenceInputStream
import java.net.SocketException

/** Validates raw framing before NanoHTTPD merges duplicate headers or allocates a body. */
class RequestGate(private val source: InputStream, private val expectedHost: String) : InputStream() {
    private var verified: InputStream? = null

    private fun stream(): InputStream {
        verified?.let { return it }
        val header = ByteArrayOutputStream()
        var tail = 0
        while (true) {
            val next = source.read()
            if (next < 0 || header.size() >= 8192 || next > 127) reject()
            header.write(next)
            tail = (tail shl 8) or next
            if (tail == 0x0d0a0d0a) break
        }
        val raw = header.toByteArray()
        val lines = raw.toString(Charsets.US_ASCII).removeSuffix("\r\n\r\n").split("\r\n")
        val request = lines.first().split(" ")
        if (request.size != 3 || request[0] !in setOf("GET", "POST") || request[2] != "HTTP/1.1"
            || !request[1].matches(Regex("/v1/[A-Za-z0-9_/-]+"))) reject()
        val fields = mutableMapOf<String, String>()
        for (line in lines.drop(1)) {
            val colon = line.indexOf(':')
            if (colon <= 0) reject()
            val name = line.substring(0, colon).lowercase(java.util.Locale.ROOT)
            if (!name.matches(Regex("[a-z0-9-]+")) || fields.containsKey(name)) reject()
            val value = line.substring(colon + 1).trim(' ')
            if (value.any { it.code !in 32..126 }) reject()
            fields[name] = value
        }
        if (fields["host"] != expectedHost || fields.containsKey("origin")
            || fields.containsKey("transfer-encoding") || fields.containsKey("expect")) reject()
        val lengthText = fields["content-length"] ?: if (request[0] == "GET") "0" else reject()
        if (!lengthText.matches(Regex("[0-9]{1,7}"))) reject()
        val length = lengthText.toIntOrNull() ?: reject()
        if (length > 3145728 || (request[0] == "GET" && length != 0)) reject()
        return SequenceInputStream(ByteArrayInputStream(raw), source).also { verified = it }
    }

    private fun reject(): Nothing = throw SocketException("NanoHttpd Shutdown")
    override fun read(): Int = stream().read()
    override fun read(bytes: ByteArray, offset: Int, length: Int): Int = stream().read(bytes, offset, length)
    override fun close() { source.close() }
}
