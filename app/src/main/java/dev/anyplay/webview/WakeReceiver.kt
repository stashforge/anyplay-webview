package dev.anyplay.webview

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.anyplay.webview.auth.PairingStore
import dev.anyplay.webview.auth.WakeSigning
import dev.anyplay.webview.controller.ControllerService

/** Exported wake-only surface. No Activity, job, session or credential mutation. */
class WakeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        resultCode = Activity.RESULT_CANCELED
        try {
            if (intent.action != "dev.anyplay.webview.WAKE" || intent.data != null) return
            if (intent.extras?.keySet() != setOf("timestamp", "proof")) return
            val timestamp = intent.getStringExtra("timestamp")?.toLongOrNull() ?: return
            val proof = intent.getStringExtra("proof") ?: return
            val prefs = context.getSharedPreferences("pairing", Context.MODE_PRIVATE)
            val auth = PairingStore(prefs.getString("token", null))
            val signing = WakeSigning(auth, System::currentTimeMillis,
                { prefs.getLong("last_wake", 0L) },
                { prefs.edit().putLong("last_wake", it).commit() })
            if (!signing.authorize(timestamp, proof)) return
            context.startForegroundService(Intent(context, ControllerService::class.java))
            resultCode = Activity.RESULT_OK
        } catch (_: Exception) {
            // Refused starts and malformed extras never launch UI or expose secrets.
        }
    }
}
