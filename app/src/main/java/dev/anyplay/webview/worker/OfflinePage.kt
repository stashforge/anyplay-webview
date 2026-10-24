package dev.anyplay.webview.worker

/** Browser-enforced connect restriction also covers WebSockets, unlike request interception. */
object OfflinePage {
    val html = """<!doctype html><html><head>
        <meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'unsafe-eval'; connect-src 'none'; frame-src 'none'; worker-src 'none'; form-action 'none'; base-uri 'none'">
        </head><body></body></html>""".trimIndent()
}
