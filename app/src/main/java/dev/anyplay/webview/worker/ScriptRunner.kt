package dev.anyplay.webview.worker

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.CookieManager
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import androidx.webkit.JavaScriptReplyProxy
import dev.anyplay.webview.protocol.StrictJson
import dev.anyplay.webview.protocol.FetchExchange
import java.io.ByteArrayInputStream
import java.security.SecureRandom
import org.json.JSONObject

/** Fixed synthetic profiles only. Real-site navigation remains a separate gate. */
@SuppressLint("SetJavaScriptEnabled")
class ScriptRunner(context: Context, storageEnabled: Boolean = false, nativeProfile: String? = null,
                   private val fetchRequest: ((String) -> Unit)? = null,
                   private val completion: (String, String?) -> Unit) : WorkerRunner {
    private val handler = Handler(Looper.getMainLooper())
    private val origin = "https://probe.anyplay.invalid"
    private val nonce = ByteArray(24).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it.toInt() and 255) }
    private val bridge = "bridge$nonce"
    private var view: WebView? = null
    private var settled = false
    private var started = false
    private lateinit var cookies: CookieManager
    private val replies = mutableMapOf<Int, JavaScriptReplyProxy>()
    private var requestCount = 0

    init {
        check(Looper.myLooper() == Looper.getMainLooper())
        WebView.setWebContentsDebuggingEnabled(false)
        val created = WebView(context)
        view = created
        try {
        created.apply {
            cookies = if (nativeProfile == null) CookieManager.getInstance()
            else if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
                WebViewCompat.setProfile(this, nativeProfile)
                WebViewCompat.getProfile(this).cookieManager
            } else throw UnsupportedOperationException("WebView profiles unavailable")
            cookies.setAcceptCookie(storageEnabled)
            settings.javaScriptEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.blockNetworkLoads = true
            settings.domStorageEnabled = storageEnabled
            settings.setSupportMultipleWindows(false)
            settings.mediaPlaybackRequiresUserGesture = true
            settings.safeBrowsingEnabled = true
            setDownloadListener { _, _, _, _, _ -> finish("failed", null) }
            webChromeClient = object : WebChromeClient() {
                override fun onPermissionRequest(request: PermissionRequest) { request.deny() }
            }
            if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
                WebViewCompat.addWebMessageListener(this, bridge, setOf(origin)) { _, message, source, mainFrame, reply ->
                    if (!mainFrame || source.toString().trimEnd('/') != origin || settled) return@addWebMessageListener
                    try {
                        val raw = message.data ?: throw IllegalArgumentException()
                        require(raw.toByteArray(Charsets.UTF_8).size <= 1048576)
                        val data = StrictJson.objectFromText(raw)
                        if (data.optString("nonce") != nonce) return@addWebMessageListener
                        val status = data.getString("status")
                        if (status == "fetch") {
                            val sink = checkNotNull(fetchRequest)
                            val request = data.getJSONObject("request").toString()
                            val id = FetchExchange.request(request).getInt("id")
                            require(requestCount < 8 && id == requestCount + 1)
                            requestCount++
                            replies[id] = reply
                            sink(request)
                        } else if (status == "ok" && data.has("result")) {
                            val value = data.get("result")
                            finish("ok", if (value is String) JSONObject.quote(value) else value.toString())
                        } else finish("failed", null)
                    } catch (_: Exception) { finish("failed", null) }
                }
            } else throw UnsupportedOperationException("WebView messaging unavailable")
        }
        } catch (error: Exception) {
            created.destroy()
            view = null
            throw error
        }
    }

    override fun flushCookies() { cookies.flush() }

    override fun reply(text: String) {
        check(!settled && fetchRequest != null)
        val value = FetchExchange.response(text)
        val target = checkNotNull(replies.remove(value.getInt("id")))
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            target.postMessage(JSONObject().put("nonce", nonce).put("response", value).toString())
        } else throw UnsupportedOperationException("WebView messaging unavailable")
    }

    override fun execute(script: String) {
        check(!started && !settled)
        started = true
        view!!.webViewClient = object : WebViewClient() {
            private var evaluated = false
            override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest): Boolean {
                finish("failed", null)
                return true
            }
            override fun shouldInterceptRequest(v: WebView, request: WebResourceRequest): WebResourceResponse =
                WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(byteArrayOf()))
            override fun onPageFinished(v: WebView, url: String) {
                if (settled || evaluated) return
                if (url != "$origin/") { finish("failed", null); return }
                evaluated = true
                val program = """
                    (() => {
                      const channel = window[${JSONObject.quote(bridge)}];
                      const nonce = ${JSONObject.quote(nonce)};
                      const send = payload => channel.postMessage(JSON.stringify(payload));
                      if (${fetchRequest != null}) {
                        const pending = new Map();
                        let serial = 0;
                        let uploads = Promise.resolve();
                        channel.onmessage = event => {
                          try {
                            const message = JSON.parse(event.data);
                            if (message.nonce !== nonce) return;
                            const r = message.response;
                            const done = pending.get(r.id);
                            if (!done) return;
                            pending.delete(r.id);
                            const bytes = Uint8Array.from(atob(r.body), c => c.charCodeAt(0));
                            done.resolve(new Response([204,205].includes(r.status)?null:bytes, {status:r.status,headers:r.headers}));
                          } catch (_) { send({nonce,status:'failed'}); }
                        };
                        window.fetch = (url, options = {}) => {
                          if (serial >= 8) return Promise.reject(new Error('Fetch limit'));
                          const id = ++serial;
                          return new Promise((resolve,reject) => {
                            pending.set(id,{resolve,reject});
                            uploads = uploads.then(async () => {
                              const request = new Request(url,options);
                              const bytes = new Uint8Array(await request.arrayBuffer());
                              if (bytes.length > 262500) throw new Error('Body limit');
                              let binary = '';
                              for (let i=0;i<bytes.length;i+=8192) binary += String.fromCharCode(...bytes.subarray(i,i+8192));
                              return {id,url:request.url,method:request.method,
                                headers:Object.fromEntries(request.headers),body:bytes.length?btoa(binary):null};
                            }).then(request => send({nonce,status:'fetch',request})).catch(() => send({nonce,status:'failed'}));
                          });
                        };
                      }
                      Promise.resolve().then(() => (0,eval)(${JSONObject.quote(script)})).then(value => {
                        const encoded = JSON.stringify({nonce,status:'ok',result:value === undefined ? null : value});
                        if (encoded === undefined || encoded.length > 1048576) throw new Error();
                        channel.postMessage(encoded);
                      }).catch(() => send({nonce,status:'failed'}));
                    })();
                """.trimIndent()
                v.evaluateJavascript(program, null)
            }
            override fun onRenderProcessGone(v: WebView, detail: RenderProcessGoneDetail): Boolean {
                view = null
                v.destroy()
                finish("failed", null)
                return true
            }
        }
        view!!.loadDataWithBaseURL("$origin/", OfflinePage.html, "text/html", "UTF-8", null)
    }

    private fun finish(status: String, result: String?) {
        if (settled) return
        settled = true
        handler.post { completion(status, result) }
    }

    override fun destroy() {
        settled = true
        replies.clear()
        view?.apply {
            stopLoading()
            if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER))
                WebViewCompat.removeWebMessageListener(this, bridge)
            destroy()
        }
        view = null
    }
}
