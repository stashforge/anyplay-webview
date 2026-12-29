package dev.anyplay.webview.player

import android.content.Context
import android.widget.FrameLayout

/** The gesture detector and accessibility activation share the same primary action. */
internal class PlaybackTouchLayer(context: Context) : FrameLayout(context) {
    var primaryAction: (() -> Unit)? = null
        set(value) {
            field = value
            isClickable = value != null
            isFocusable = isClickable
        }

    override fun performClick(): Boolean {
        val action = primaryAction ?: return super.performClick()
        super.performClick()
        action()
        return true
    }
}
