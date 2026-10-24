package dev.anyplay.webview

import dev.anyplay.webview.protocol.StrictJson
import org.junit.Assert.*
import org.junit.Test

class StrictJsonTest {
    @Test fun rejectsDeepUnpairedInputBeforeAndroidRecursiveParser() {
        val deeplyNested = "{\"code\":" + "[".repeat(1000) + "0" + "]".repeat(1000) + "}"
        assertThrows(Exception::class.java) { StrictJson.objectFromText(deeplyNested) }
        assertEquals("123", StrictJson.objectFromText("{\"code\":\"123\"}").getString("code"))
    }
    @Test fun doesNotCountBracketsInsideStringsAndRejectsLenientGrammar() {
        assertEquals("[".repeat(1000), StrictJson.objectFromText("{\"value\":\"" + "[".repeat(1000) + "\"}").getString("value"))
        for (invalid in listOf("{'code':'123'}", "{code:123}", "{\"code\":1} trailing", "{\"code\":/*comment*/1}")) {
            assertThrows(Exception::class.java) { StrictJson.objectFromText(invalid) }
        }
    }
    @Test fun boundsResultNestingBeforeControllerParsesIt() {
        val nested = "[".repeat(1000) + "0" + "]".repeat(1000)
        assertThrows(Exception::class.java) { StrictJson.validateValue(nested) }
        StrictJson.validateValue("[4,\"song\",null]")
    }
}
