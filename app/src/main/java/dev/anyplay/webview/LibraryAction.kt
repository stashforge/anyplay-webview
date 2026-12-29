package dev.anyplay.webview

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.TextView

/** Commands keep descriptive accessibility labels even when captions are abbreviated. */
internal enum class LibraryAction(val command: String, val icon: Int, val caption: String = command) {
    CUT("Cut",R.drawable.action_content_cut),
    COPY("Copy",R.drawable.action_content_copy),
    SHARE("Share",R.drawable.action_share),
    DELETE("Delete",R.drawable.action_delete),
    MORE("More",R.drawable.action_more_horiz),
    PLAY("Play",R.drawable.action_play_arrow),
    SHUFFLE("Shuffle",R.drawable.action_shuffle),
    QUEUE("Add to queue",R.drawable.action_playlist_add,"Queue"),
    RENAME("Rename",R.drawable.action_edit),
    PIN("Pin",R.drawable.action_push_pin),
    UNPIN("Unpin",R.drawable.action_keep_off),
    WATCHED("Mark watched",R.drawable.action_check_circle,"Mark watched"),
    UNWATCHED("Mark unwatched",R.drawable.action_history,"Mark unwatched"),
    PROPERTIES("Properties",R.drawable.action_info),
    OPEN_WITH("Open with",R.drawable.action_open_in_new);

    companion object {
        val toolbar = listOf(CUT,COPY,SHARE,DELETE,MORE)
    }
}

internal enum class ActionStyle { TOOLBAR, ORGANIZE, PLAYBACK }

internal fun Context.libraryButton(action: LibraryAction, style: ActionStyle, tint: Int) = LinearLayout(this).apply {
    val playback = style == ActionStyle.PLAYBACK
    val toolbar = style == ActionStyle.TOOLBAR
    orientation = if (playback) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
    gravity = Gravity.CENTER
    contentDescription = action.command
    tooltipText = action.command
    isFocusable = true
    minimumHeight = px(when {
        toolbar -> 48
        playback -> 46
        else -> 58
    })
    val size = when {
        playback -> 20
        toolbar -> 32
        else -> 40
    }
    val inset = if (playback) 0 else px((size - 22) / 2)
    addView(ImageView(context).apply {
        importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
        scaleType = ImageView.ScaleType.FIT_CENTER
        if (inset > 0) setPadding(inset, inset, inset, inset)
        setImageResource(action.icon)
        setColorFilter(tint)
        if (!playback) {
            isDuplicateParentStateEnabled = true
            pressFeedback(size/2)
        }
    }, LayoutParams(px(if (toolbar) 56 else size),px(size)))
    addView(TextView(context).apply {
        importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
        text = action.caption
        gravity = Gravity.CENTER
        textSize = if (playback) 14f else Ui.caption
        if (playback) useSettingsFont(500) else typeface = compactTitleFace
        includeFontPadding = false
        setSingleLine()
        ellipsize = android.text.TextUtils.TruncateAt.END
        setTextColor(tint)
    }, if (playback) {
        LayoutParams(-2, -2).apply { marginStart = px(6) }
    } else {
        LayoutParams(-1, -2).apply { topMargin = px(if (style == ActionStyle.ORGANIZE) 4 else 2) }
    })
}
