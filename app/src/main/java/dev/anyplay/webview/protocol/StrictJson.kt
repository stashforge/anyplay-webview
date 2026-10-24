package dev.anyplay.webview.protocol

import com.google.gson.JsonParser
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.StringReader
import org.json.JSONObject

object StrictJson {
    private fun parse(text: String) = JsonReader(StringReader(text)).use { reader ->
        reader.setStrictness(Strictness.STRICT)
        reader.setNestingLimit(32)
        val element = JsonParser.parseReader(reader)
        require(reader.peek() == JsonToken.END_DOCUMENT)
        element
    }
    fun validateValue(text: String) { parse(text) }
    fun objectFromText(text: String): JSONObject {
        val element = parse(text)
        require(element.isJsonObject)
        // Android's recursive parser only sees already-validated, depth-bounded JSON.
        return JSONObject(element.toString())
    }
}
