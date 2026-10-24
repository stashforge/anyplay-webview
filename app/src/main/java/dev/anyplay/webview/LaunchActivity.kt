package dev.anyplay.webview

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PersistableBundle
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import dev.anyplay.webview.controller.ControllerService

class LaunchActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private var service: ControllerService.LocalBinder? = null
    private var bound = false
    private lateinit var status: TextView
    private lateinit var code: TextView
    private lateinit var pair: Button
    private lateinit var copy: Button
    private lateinit var revoke: Button
    private var codeExpires = 0L
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            service = binder as ControllerService.LocalBinder
            refresh()
        }
        override fun onServiceDisconnected(name: ComponentName) { service = null; refresh() }
    }
    private val refreshTask = object : Runnable {
        override fun run() { refresh(); handler.postDelayed(this, 500) }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val spacing = (20 * resources.displayMetrics.density).toInt()
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(spacing, spacing, spacing, spacing)
            setOnApplyWindowInsetsListener { v, insets ->
                v.setPadding(spacing, spacing + insets.systemWindowInsetTop, spacing, spacing + insets.systemWindowInsetBottom)
                insets
            }
        }
        layout.addView(TextView(this).apply { setText(R.string.app_name); textSize = 24f })
        status = TextView(this).apply { textSize = 16f; setPadding(0, spacing, 0, spacing) }
        layout.addView(status)
        code = TextView(this).apply { textSize = 24f; typeface = Typeface.MONOSPACE }
        layout.addView(code)
        fun button(label: Int, action: () -> Unit): Button = Button(this).apply {
            setText(label); setOnClickListener { action() }; layout.addView(this)
        }
        button(R.string.start) { startAndBind() }
        pair = button(R.string.pair) {
            try {
                code.text = service?.pairingCode().orEmpty()
                codeExpires = android.os.SystemClock.elapsedRealtime() + 120000
            } catch (_: Exception) { code.setText(R.string.pairing_unavailable) }
            refresh()
        }
        copy = button(R.string.copy_code) {
            val value = code.text.toString()
            if (service?.active() == true && service?.paired() == false
                && android.os.SystemClock.elapsedRealtime() < codeExpires && value.matches(Regex("[0-9]{12}"))) {
                val clip = ClipData.newPlainText(getString(R.string.pairing_code), value)
                clip.description.extras = PersistableBundle().apply {
                    putBoolean("android.content.extra.IS_SENSITIVE", true)
                }
                getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
                if (Build.VERSION.SDK_INT < 33) Toast.makeText(this, R.string.code_copied, Toast.LENGTH_SHORT).show()
            }
        }.apply { id = R.id.copy_code }
        revoke = button(R.string.revoke) {
            android.app.AlertDialog.Builder(this).setMessage(R.string.revoke_confirm)
                .setPositiveButton(R.string.revoke) { _, _ -> service?.revoke(); code.text = ""; refresh() }
                .setNegativeButton(android.R.string.cancel, null).show()
        }
        button(R.string.stop) {
            service?.stop()
            unbind()
            code.text = ""
            refresh()
        }
        setContentView(layout)
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        // Launch intents do not consume extras, credentials, scripts or provider IDs.
    }

    private fun startAndBind() {
        if (bound && service?.active() == true) return
        unbind()
        try {
            startForegroundService(Intent(this, ControllerService::class.java))
            bound = bindService(Intent(this, ControllerService::class.java), connection, 0)
        } catch (_: Exception) { status.setText(R.string.start_failed) }
    }

    private fun refresh() {
        if (!::status.isInitialized) return
        status.text = ControllerService.lastStatus
        val paired = service?.paired() == true
        pair.isEnabled = service?.active() == true && !paired
        revoke.isEnabled = service?.active() == true && paired
        if (paired || service?.active() != true || android.os.SystemClock.elapsedRealtime() >= codeExpires) code.text = ""
        copy.isEnabled = service?.active() == true && !paired && code.text.toString().matches(Regex("[0-9]{12}"))
    }

    private fun unbind() {
        if (bound) { unbindService(connection); bound = false }
        service = null
    }
    override fun onStart() { super.onStart(); startAndBind(); handler.post(refreshTask) }
    override fun onStop() { handler.removeCallbacks(refreshTask); unbind(); super.onStop() }
    override fun onDestroy() { unbind(); super.onDestroy() }
}
