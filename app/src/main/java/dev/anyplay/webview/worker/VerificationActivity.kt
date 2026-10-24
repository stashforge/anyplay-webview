package dev.anyplay.webview.worker

import android.app.Activity
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/** External callers possess only a short-lived ticket, never a URL or script. */
class VerificationActivity : Activity() {
    private var owner: SiteRunner? = null
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val id = intent.getStringExtra("job_id") ?: run { finish(); return }
        val ticket = intent.getStringExtra("ticket") ?: run { finish(); return }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val header = TextView(this).apply { textSize = 18f; setPadding(20, 16, 20, 16) }
        val container = FrameLayout(this)
        root.addView(header)
        root.addView(container, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        val claim = SiteWindow.claim(id, ticket, container) { finish() } ?: run { finish(); return }
        owner = claim.first
        header.text = claim.second
        root.addView(Button(this).apply { text = "Cancel"; setOnClickListener { owner?.cancel(); finish() } })
        setContentView(root)
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, (resources.displayMetrics.heightPixels * .8).toInt())
    }
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { owner?.cancel(); finish() }
    override fun onDestroy() {
        // Recreation cannot reclaim a consumed ticket; settle the original job instead.
        owner?.cancel()
        owner = null
        super.onDestroy()
    }
}
