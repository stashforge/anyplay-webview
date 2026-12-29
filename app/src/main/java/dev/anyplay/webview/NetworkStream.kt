package dev.anyplay.webview

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.TextView
import org.json.JSONArray
import java.net.URI

private const val MAX_STREAM_URL_LEN = 16384
private const val MAX_RECENT_STREAMS = 10

internal fun validateNetworkUrl(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty() || trimmed.length > MAX_STREAM_URL_LEN) return null
    if (trimmed.any { it == '\r' || it == '\n' || it.isISOControl() }) return null
    val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase() ?: return null
    if (scheme != "http" && scheme != "https") return null
    if (uri.host.isNullOrBlank()) return null
    return trimmed
}

internal fun sanitizeHeaderValue(raw: String): String =
    raw.replace("\r", "").replace("\n", "").trim().take(2048)

internal fun loadRecentStreamUrls(prefs: SharedPreferences): List<String> {
    val raw = prefs.getString("recent", null) ?: return emptyList()
    return runCatching {
        val array = JSONArray(raw)
        buildList {
            for (i in 0 until array.length()) {
                val url = array.optString(i)
                if (validateNetworkUrl(url) != null) add(url)
            }
        }.distinct().take(MAX_RECENT_STREAMS)
    }.getOrDefault(emptyList())
}

internal fun saveRecentStreamUrl(prefs: SharedPreferences, url: String) {
    val clean = validateNetworkUrl(url) ?: return
    val updated = (listOf(clean) + loadRecentStreamUrls(prefs).filter { it != clean }).take(MAX_RECENT_STREAMS)
    val array = JSONArray()
    updated.forEach(array::put)
    prefs.edit().putString("recent", array.toString()).apply()
}

internal fun clearRecentStreamUrls(prefs: SharedPreferences) {
    prefs.edit().remove("recent").apply()
}

internal fun openNetworkStreamDialog(
    host: Activity,
    onPlay: (url: String, referer: String, userAgent: String) -> Unit,
) {
    val palette = menuAppearance(host)
    val accent = palette.color(R.color.accent)
    val ink = palette.color(R.color.text_primary)
    val muted = palette.settingsMuted()
    val errorInk = if (palette.light) 0xffa62121.toInt() else 0xffffb4ab.toInt()
    val prefs = host.getSharedPreferences("network_streams", Context.MODE_PRIVATE)
    val dialog = libraryDialog(host, "Open network stream", "HTTP/HTTPS video, HLS (.m3u8), or DASH (.mpd)")

    fun fieldBox(hintText: String): EditText = EditText(host).apply {
        hint = hintText
        textSize = DialogMetrics.optionSize
        useSettingsFont(400)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        setSingleLine()
        setTextColor(ink)
        setHintTextColor(muted)
        accentSelection(palette)
        background = null
        minimumHeight = host.px(48)
        setPadding(0, host.px(10), 0, host.px(10))
    }

    fun labeledField(title: String, edit: EditText, trailing: View? = null) = LinearLayout(host).apply {
        orientation = LinearLayout.VERTICAL
        addView(TextView(host).apply {
            text = title
            textSize = 12f
            useSettingsFont(500)
            setTextColor(accent)
            setPadding(0, 0, 0, host.px(6))
        }, LayoutParams(-1, -2))
        addView(LinearLayout(host).apply {
            isBaselineAligned = false
            gravity = Gravity.CENTER_VERTICAL
            background = palette.filledInputBackground(host, focused = true)
            setPaddingRelative(host.px(14), 0, host.px(if (trailing != null) 4 else 14), 0)
            addView(edit, LayoutParams(0, -2, 1f).apply {
                if (trailing != null) marginEnd = host.px(4)
            })
            if (trailing != null) addView(trailing, LayoutParams(-2, -2))
        }, LayoutParams(-1, -2))
    }

    val urlInput = fieldBox("https://.../stream.m3u8")
    val pasteButton = TextView(host).apply {
        text = host.getString(R.string.stream_paste)
        textSize = 13.5f
        useSettingsFont(500)
        gravity = Gravity.CENTER
        minHeight = host.px(40)
        setPadding(host.px(12), host.px(8), host.px(12), host.px(8))
        setTextColor(accent)
        pressFeedback(100)
        setOnClickListener {
            val clip = host.getSystemService(ClipboardManager::class.java)?.primaryClip
            val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(host)?.toString().orEmpty().trim()
            if (text.isNotEmpty()) {
                urlInput.setText(text)
                urlInput.setSelection(urlInput.text.length)
            }
        }
    }
    val errorText = TextView(host).apply {
        textSize = 12.5f
        setTextColor(errorInk)
        setPadding(0, host.px(6), 0, 0)
        visibility = View.GONE
    }
    val pinnedBox = LinearLayout(host).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(host.px(DialogMetrics.padH), 0, host.px(DialogMetrics.padH), host.px(12))
        addView(labeledField("Stream URL", urlInput, pasteButton), LayoutParams(-1, -2))
        addView(errorText, LayoutParams(-1, -2))
    }
    dialog.pinned(pinnedBox)

    val bodyBox = LinearLayout(host).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(host.px(DialogMetrics.padH), host.px(4), host.px(DialogMetrics.padH), host.px(8))
    }

    val refererInput = fieldBox("https://example.com/")
    val uaInput = fieldBox("Custom User-Agent")
    val headersPanel = LinearLayout(host).apply {
        orientation = LinearLayout.VERTICAL
        visibility = View.GONE
        addView(labeledField("Referer", refererInput), LayoutParams(-1, -2).apply { topMargin = host.px(10) })
        addView(labeledField("User-Agent", uaInput), LayoutParams(-1, -2).apply { topMargin = host.px(12) })
        addView(TextView(host).apply {
            text = host.getString(R.string.stream_header_help)
            textSize = 12f
            setTextColor(muted)
            setPadding(0, host.px(6), 0, 0)
        }, LayoutParams(-1, -2))
    }
    val headersToggle = TextView(host).apply {
        text = host.getString(R.string.stream_headers, "▾")
        textSize = 14f
        useSettingsFont(500)
        setTextColor(accent)
        minHeight = host.px(44)
        gravity = Gravity.CENTER_VERTICAL
        pressFeedback(8)
        setOnClickListener {
            val open = headersPanel.visibility != View.VISIBLE
            headersPanel.visibility = if (open) View.VISIBLE else View.GONE
            text = host.getString(R.string.stream_headers, if (open) "▴" else "▾")
        }
    }
    bodyBox.addView(headersToggle, LayoutParams(-1, -2))
    bodyBox.addView(headersPanel, LayoutParams(-1, -2))

    val recentContainer = LinearLayout(host).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, host.px(12), 0, 0)
    }
    fun renderRecents() {
        recentContainer.removeAllViews()
        val recents = loadRecentStreamUrls(prefs)
        if (recents.isEmpty()) {
            recentContainer.visibility = View.GONE
            return
        }
        recentContainer.visibility = View.VISIBLE
        recentContainer.addView(LinearLayout(host).apply {
            isBaselineAligned = false
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(host).apply {
                text = host.getString(R.string.stream_recent)
                textSize = 12f
                useSettingsFont(500)
                setTextColor(muted)
            }, LayoutParams(0, -2, 1f))
            addView(TextView(host).apply {
                text = host.getString(R.string.stream_clear)
                textSize = 12.5f
                useSettingsFont(500)
                setTextColor(accent)
                setPadding(host.px(8), host.px(4), host.px(4), host.px(4))
                pressFeedback(8)
                setOnClickListener {
                    clearRecentStreamUrls(prefs)
                    renderRecents()
                }
            })
        }, LayoutParams(-1, -2).apply { bottomMargin = host.px(4) })
        for (url in recents) {
            val hostLabel = runCatching { Uri.parse(url).host.orEmpty() }.getOrDefault("")
            recentContainer.addView(TextView(host).apply {
                text = url
                textSize = 13.5f
                setTextColor(ink)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
                minHeight = host.px(40)
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, host.px(6), 0, host.px(6))
                contentDescription = "Recent stream $hostLabel"
                pressFeedback(8)
                setOnClickListener {
                    urlInput.setText(url)
                    urlInput.setSelection(urlInput.text.length)
                    errorText.visibility = View.GONE
                }
            }, LayoutParams(-1, -2))
        }
    }
    renderRecents()
    bodyBox.addView(recentContainer, LayoutParams(-1, -2))
    dialog.content(bodyBox)

    dialog.confirm("Play") {
        val valid = validateNetworkUrl(urlInput.text.toString())
        if (valid == null) {
            errorText.text = host.getString(R.string.stream_error)
            errorText.visibility = View.VISIBLE
            false
        } else {
            errorText.visibility = View.GONE
            saveRecentStreamUrl(prefs, valid)
            onPlay(valid, sanitizeHeaderValue(refererInput.text.toString()), sanitizeHeaderValue(uaInput.text.toString()))
            true
        }
    }
    dialog.show()
}

internal fun Activity.openStream() {
    openNetworkStreamDialog(this) { url, referer, userAgent ->
        val intent = android.content.Intent(this, dev.anyplay.webview.player.PlayerActivity::class.java)
            .setData(android.net.Uri.parse(url))
        if (referer.isNotEmpty()) intent.putExtra("referer", referer)
        if (userAgent.isNotEmpty()) intent.putExtra("userAgent", userAgent)
        startActivity(intent)
    }
}
