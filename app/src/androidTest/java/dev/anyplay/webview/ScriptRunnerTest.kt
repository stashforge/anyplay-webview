package dev.anyplay.webview

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.anyplay.webview.worker.ScriptRunner
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.net.ServerSocket
import java.net.SocketTimeoutException
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.Assume.assumeTrue
import androidx.webkit.WebViewFeature
import org.json.JSONObject

@RunWith(AndroidJUnit4::class)
class ScriptRunnerTest {
    private fun execute(script: String, profile: String? = null, storage: Boolean = false): Pair<String, String?> {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val latch = CountDownLatch(1)
        var outcome: Pair<String, String?>? = null
        var runner: ScriptRunner? = null
        instrumentation.runOnMainSync {
            runner = ScriptRunner(instrumentation.targetContext, storage, profile) { status, result ->
                outcome = status to result
                latch.countDown()
            }
            runner!!.execute(script)
        }
        try {
            assertTrue("WebView job did not settle", latch.await(10, TimeUnit.SECONDS))
            return outcome!!
        } finally { instrumentation.runOnMainSync { runner?.destroy() } }
    }

    @Test fun detachedWebViewReturnsSynchronousValue() {
        assertEquals("ok" to "4", execute("2+2"))
    }
    @Test fun detachedWebViewReturnsPromiseValue() {
        assertEquals("ok" to "4", execute("Promise.resolve(2+2)"))
    }
    @Test fun mediatedFetchReturnsAsyncResponsesWithoutNavigation() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val latch = CountDownLatch(1)
        var outcome: Pair<String, String?>? = null
        var runner: ScriptRunner? = null
        val seen = mutableListOf<Int>()
        instrumentation.runOnMainSync {
            runner = ScriptRunner(instrumentation.targetContext, fetchRequest = { text ->
                val id = JSONObject(text).getInt("id")
                seen.add(id)
                runner!!.reply(JSONObject().put("id", id).put("status", 200)
                    .put("headers", JSONObject()).put("body", "MjE=").toString())
            }) { status, result -> outcome = status to result; latch.countDown() }
            runner!!.execute("Promise.all([fetch('https://s.vidcloud.se/a'),fetch('https://s.vidcloud.se/b')].map(p=>p.then(r=>r.text()))).then(a=>a.reduce((x,y)=>x+Number(y),0))")
        }
        try {
            assertTrue(latch.await(10, TimeUnit.SECONDS))
            assertEquals("ok" to "42", outcome)
            assertEquals(listOf(1, 2), seen)
        } finally { instrumentation.runOnMainSync { runner?.destroy() } }
    }
    @Test fun nativeProfilesKeepSameKeyCookiesAndLocalStorageSeparate() {
        assumeTrue(WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE))
        val key = "anyplay_test_" + java.util.UUID.randomUUID().toString().replace("-", "")
        val profiles = listOf("anyplay_probe_a", "anyplay_probe_b")
        try {
            for ((index, profile) in profiles.withIndex()) {
                val value = "marker$index"
                assertEquals("ok" to "true", execute("""
                    localStorage.setItem('$key','$value');
                    document.cookie='$key=$value; Path=/; Secure; SameSite=Lax';
                    true
                """.trimIndent(), profile, true))
            }
            for ((index, profile) in profiles.withIndex()) {
                val value = "marker$index"
                assertEquals("ok" to "true", execute("""
                    localStorage.getItem('$key') === '$value' &&
                      document.cookie.split(';').some(x => x.trim() === '$key=$value')
                """.trimIndent(), profile, true))
            }
        } finally {
            for (profile in profiles) execute("""
                localStorage.removeItem('$key');
                document.cookie='$key=; Max-Age=0; Path=/; Secure; SameSite=Lax';
                true
            """.trimIndent(), profile, true)
        }
    }
    @Test fun webSocketIsRejectedByDocumentPolicyWithoutNetworkContact() {
        ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 500
            val script = """
                new Promise(resolve => {
                  document.addEventListener('securitypolicyviolation', e => resolve(e.effectiveDirective), {once:true});
                  new WebSocket('wss://127.0.0.1:${server.localPort}/');
                  setTimeout(() => resolve('missing-policy-event'), 1000);
                })
            """.trimIndent()
            assertEquals("ok" to "\"connect-src\"", execute(script))
            try {
                server.accept().close()
                fail("Offline WebView attempted a socket connection")
            } catch (_: SocketTimeoutException) {}
        }
    }
    @Test fun exceptionsAndOversizedResultsSettleAsFailure() {
        assertEquals("failed", execute("throw new Error('do not echo this')").first)
        assertEquals("failed", execute("'x'.repeat(1048577)").first)
    }
    @Test fun undefinedIsSerializableAndNavigationIsNotAResult() {
        assertEquals("ok" to "null", execute("undefined"))
        assertEquals("failed", execute("location.href='https://example.com'; new Promise(()=>{})").first)
    }
}
