package dev.anyplay.webview.worker

import android.annotation.SuppressLint
import android.content.Context
import android.net.http.SslError
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.*
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import dev.anyplay.webview.profiles.SitePolicy
import java.io.ByteArrayInputStream
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom

/** Collect bounded, untrusted provider DOM using the profile's WebView transport. */
@SuppressLint("SetJavaScriptEnabled")
class SiteRunner(context: Context, nativeProfile: String, private val profile: String,
                 val jobId: String, private val interaction: (String, String) -> Unit,
                 private val completion: (String, String?) -> Unit) : WorkerRunner {
    private val main = Handler(Looper.getMainLooper())
    private val nonce = ByteArray(32).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it.toInt() and 255) }
    private val view = WebView(context)
    private lateinit var cookies: CookieManager
    private lateinit var target: String
    private lateinit var page: SitePage
    private var started = false
    private var pageReady = false
    private var collecting = false
    private var revealReady = false
    private var announced = false
    private var claimed = false
    private var destroyed = false
    var settled = false
        private set
    private var closeWindow: (() -> Unit)? = null

    init {
        check(Looper.myLooper() == Looper.getMainLooper())
        try {
        WebView.setWebContentsDebuggingEnabled(false)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            WebViewCompat.setProfile(view, nativeProfile)
            cookies = WebViewCompat.getProfile(view).cookieManager
        } else throw UnsupportedOperationException("WebView profiles unavailable")
        cookies.setAcceptCookie(true)
        cookies.setAcceptThirdPartyCookies(view, false)
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            blockNetworkLoads = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = false
            mediaPlaybackRequiresUserGesture = true
            safeBrowsingEnabled = true
            cacheMode = WebSettings.LOAD_NO_CACHE
        }
        // No service worker can silently retain an unrestricted network client.
        ServiceWorkerController.getInstance().serviceWorkerWebSettings.blockNetworkLoads = true
        view.setDownloadListener { _, _, _, _, _ -> finish("failed", null) }
        view.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) { request.deny() }
            override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) {
                callback.invoke(origin, false, false)
            }
        }
        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest): Boolean {
                val allowed = SitePolicy.allowed(target, request.url.toString(), request.isForMainFrame)
                if (!allowed && request.isForMainFrame) finish("failed", null)
                return !allowed
            }
            override fun shouldInterceptRequest(v: WebView, request: WebResourceRequest): WebResourceResponse? {
                if (SitePolicy.allowed(target, request.url.toString(), request.isForMainFrame)) return null
                if (request.isForMainFrame) main.post { finish("failed", null) }
                return WebResourceResponse("text/plain", "UTF-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(byteArrayOf()))
            }
            override fun onPageStarted(v: WebView, url: String, icon: android.graphics.Bitmap?) {
                pageReady = false
                collecting = false
                page.started()
                if (!SitePolicy.navigation(target, url)) finish("failed", null)
            }
            override fun onPageFinished(v: WebView, url: String) {
                if (!SitePolicy.navigation(target, url)) finish("failed", null)
                else if (url == v.url) {
                    if (url != target) finish("failed", null) else pageReady = true
                }
            }
            override fun onReceivedHttpError(v: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                if (request.isForMainFrame && request.url.toString() == target) page.httpError(response.statusCode)
            }
            override fun onReceivedError(v: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) finish("failed", null)
            }
            override fun onReceivedSslError(v: WebView, handler: SslErrorHandler, error: SslError) {
                handler.cancel()
                finish("failed", null)
            }
            override fun onRenderProcessGone(v: WebView, detail: RenderProcessGoneDetail): Boolean {
                finish("failed", null)
                return true
            }
        }
        } catch (error: Exception) {
            view.destroy()
            throw error
        }
    }

    override fun execute(script: String) {
        check(!started && !settled)
        started = true
        target = SitePolicy.request(profile, script)
        page = SitePage(profile, target)
        SiteWindow.install(this)
        view.loadUrl(target)
        main.postDelayed({ revealReady = true }, 15000)
        main.postDelayed(::poll, 250)
    }

    private fun announceIfNeeded() {
        if (!settled && page.challenged && revealReady && !announced) {
            announced = true
            interaction(nonce, URI(target).host)
        }
    }

    private fun poll() {
        if (settled) return
        if (pageReady && !collecting) collectPage()
        if (!settled) main.postDelayed(::poll, 300)
    }

    private fun collectPage() {
        if (settled || view.url != target) { finish("failed", null); return }
        collecting = true
        val generation = page.generation
        // No caller script, bridge, fetch shim, ticket or credential enters the page.
        val script = """
            (() => {
              const html = document.documentElement ? document.documentElement.outerHTML : '';
              const pre = document.querySelector('pre');
              const body = ${if (page.expectsJson) "(pre ? pre.textContent : (document.body ? document.body.innerText : ''))" else "html"};
              if (body.length > ${SitePolicy.BODY_LIMIT}) return null;
              return [body, html.slice(0, 32768)];
            })()
        """.trimIndent()
        view.evaluateJavascript(script) { raw ->
            if (settled || generation != page.generation) return@evaluateJavascript
            collecting = false
            try {
                require(view.url == target && SitePolicy.navigation(target, view.url ?: ""))
                val result = page.collect(raw, generation, view.url, view.settings.userAgentString)
                if (result != null) finish("ok", result) else announceIfNeeded()
            } catch (_: Exception) { finish("failed", null) }
        }
    }

    fun claim(id: String, ticket: String, container: ViewGroup, closed: () -> Unit): String? {
        if (settled || !page.challenged || view.url != target || !announced || claimed || id != jobId || !ticket.matches(Regex("[a-f0-9]{64}"))
            || !MessageDigest.isEqual(ticket.toByteArray(), nonce.toByteArray())) return null
        claimed = true
        (view.parent as? ViewGroup)?.removeView(view)
        container.addView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        closeWindow = closed
        view.onResume()
        return URI(target).host
    }

    fun cancel() { finish("cancelled", null) }
    private fun finish(status: String, result: String?) {
        if (settled) return
        settled = true
        main.post { completion(status, result) }
    }
    override fun flushCookies() { cookies.flush() }
    override fun destroy() {
        if (destroyed) return
        destroyed = true
        settled = true
        main.removeCallbacksAndMessages(null)
        SiteWindow.release(this)
        (view.parent as? ViewGroup)?.removeView(view)
        view.stopLoading()
        view.destroy()
        closeWindow?.invoke()
        closeWindow = null
    }
}

object SiteWindow {
    // The worker service owns the active runner. This lookup never extends its lifetime.
    private var current = java.lang.ref.WeakReference<SiteRunner>(null)
    fun install(runner: SiteRunner) {
        check(current.get() == null)
        current = java.lang.ref.WeakReference(runner)
    }
    fun release(runner: SiteRunner) { if (current.get() === runner) current.clear() }
    fun claim(id: String, ticket: String, container: ViewGroup, closed: () -> Unit): Pair<SiteRunner, String>? {
        val runner = current.get() ?: return null
        val host = runner.claim(id, ticket, container, closed) ?: return null
        return runner to host
    }
}
