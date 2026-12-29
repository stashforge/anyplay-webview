package dev.anyplay.webview

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.*
import android.widget.LinearLayout.LayoutParams

/** Pending local playback, shared by the library and the Shorts feed. */
internal object LibraryQueue {
    val ids = linkedSetOf<Long>()
}

internal class SelectionSheet(private val host: Activity) {
    private val colors = Appearance(host)
    private val ink = colors.color(R.color.text_primary)
    private val muted = colors.color(R.color.text_secondary)
    private val accent = colors.color(R.color.accent)
    private val rowFill = if (colors.light) colors.settingsBackground() else colors.color(R.color.card_surface)
    private lateinit var sheet: AnyplayBottomSheet
    private val body = LinearLayout(host).apply {
        orientation = LinearLayout.VERTICAL
    }
    private fun px(n: Int) = host.px(n)
    private fun label(value: String, size: Float, tint: Int) = TextView(host).apply {
        text = value
        textSize = size
        setTextColor(tint)
        includeFontPadding = false
        ellipsize = TextUtils.TruncateAt.END
        maxLines = 1
    }
    private fun line(top: Int) = LinearLayout(host).also {
        it.gravity = Gravity.CENTER_VERTICAL
        body.addView(it, LayoutParams(-1, -2).apply { topMargin = px(top) })
    }

    private fun countBadge(count: Int) = label(count.toString(), Ui.caption, colors.color(R.color.on_accent)).apply {
        typeface = compactTitleFace
        minWidth = px(20)
        gravity = Gravity.CENTER
        setPadding(px(5), 0, px(5), 0)
        background = host.sheetShape(accent, 12)
    }

    private fun thumbCard(entry: LibraryEntry, thumbnail: (ImageView, LibraryEntry, () -> Unit) -> Unit): FrameLayout {
        val stroke = if (colors.light) 0x1A000000 else 0x33000000
        val radius = px(10).toFloat()
        return object : FrameLayout(host) {
            private val clipPath = android.graphics.Path()
            private val clipRect = android.graphics.RectF()
            override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
                super.onSizeChanged(w, h, oldw, oldh)
                clipRect.set(0f, 0f, w.toFloat(), h.toFloat())
                clipPath.reset()
                clipPath.addRoundRect(clipRect, radius, radius, android.graphics.Path.Direction.CW)
            }
            override fun dispatchDraw(canvas: android.graphics.Canvas) {
                val save = canvas.save()
                canvas.clipPath(clipPath)
                super.dispatchDraw(canvas)
                canvas.restoreToCount(save)
            }
        }.apply {
            background = host.sheetShape(colors.color(R.color.card_surface), 10)
            clipToOutline = true
            foreground = host.sheetShape(Color.TRANSPARENT, 10, stroke)
            val image = ImageView(host).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
            }
            addView(image, FrameLayout.LayoutParams(-1, -1))
            thumbnail(image, entry) {
                image.scaleType = ImageView.ScaleType.CENTER
                image.setImageResource(R.drawable.ms_video_library)
                image.setColorFilter(muted)
            }
        }
    }

    private fun artwork(items: List<LibraryEntry>, thumbnail: (ImageView, LibraryEntry, () -> Unit) -> Unit): FrameLayout {
        val slot = FrameLayout(host)
        val single = items.singleOrNull()
        val videoSamples = items.filter { it.count == 0 }.take(3)
        if (single?.count == 0) {
            val card = thumbCard(single, thumbnail)
            slot.addView(card, FrameLayout.LayoutParams(-1, -1))
        } else if (items.all { it.count > 0 }) {
            if (items.size > 1) {
                val backFolder = ImageView(host).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setImageResource(R.drawable.lib_folder)
                    setColorFilter(blendColor(colors.color(R.color.folder_icon), colors.color(R.color.dialog_surface), 0.45f))
                    translationX = px(5).toFloat()
                    translationY = -px(4).toFloat()
                }
                slot.addView(backFolder, FrameLayout.LayoutParams(-1, -1))
            }
            slot.addView(ImageView(host).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageResource(R.drawable.lib_folder)
                setColorFilter(colors.color(R.color.folder_icon))
            }, FrameLayout.LayoutParams(-1, -1))
            if (items.size > 1) {
                slot.addView(countBadge(items.size), FrameLayout.LayoutParams(-2, px(20), Gravity.TOP or Gravity.END).apply {
                    marginEnd = px(6)
                })
            } else {
                val unseen = items.sumOf { it.unwatched }
                if (unseen > 0 && host.getSharedPreferences("library", 0).getBoolean("badges", true)) {
                    slot.addView(countBadge(unseen), FrameLayout.LayoutParams(-2, px(20), Gravity.TOP or Gravity.END).apply {
                        marginEnd = px(6)
                    })
                }
            }
        } else if (videoSamples.isNotEmpty()) {
            // Stack up to 3 real video thumbnails (back-to-front so the first selected video sits on top).
            val cardW = px(82)
            val cardH = px(50)
            val ordered = videoSamples.reversed()
            val lastIdx = ordered.lastIndex
            ordered.forEachIndexed { idx, entry ->
                val depth = lastIdx - idx // 0 = front card, 1 = middle, 2 = back
                val card = thumbCard(entry, thumbnail)
                slot.addView(card, FrameLayout.LayoutParams(cardW, cardH, Gravity.BOTTOM or Gravity.START).apply {
                    marginStart = px(depth * 6)
                    bottomMargin = px(depth * 5)
                })
            }
            slot.addView(countBadge(items.size), FrameLayout.LayoutParams(-2, px(20), Gravity.TOP or Gravity.END).apply {
                marginEnd = px(2)
                topMargin = px(1)
            })
        } else {
            val panelBg = colors.color(R.color.dialog_surface)
            val frontFill = blendColor(panelBg, accent, if (colors.light) 0.16f else 0.18f)
            if (items.size > 1) {
                slot.addView(View(host).apply {
                    background = host.sheetShape(blendColor(panelBg, accent, if (colors.light) 0.08f else 0.09f), Ui.smallRadius)
                    translationX = px(5).toFloat()
                    translationY = -px(4).toFloat()
                }, FrameLayout.LayoutParams(-1, -1))
            }
            slot.addView(ImageView(host).apply {
                setImageResource(R.drawable.ms_video_library)
                setColorFilter(accent)
                scaleType = ImageView.ScaleType.CENTER
                background = host.sheetShape(frontFill, Ui.smallRadius)
            }, FrameLayout.LayoutParams(-1, -1))
            if (items.size > 1) {
                slot.addView(countBadge(items.size), FrameLayout.LayoutParams(-2, px(20), Gravity.TOP or Gravity.END).apply {
                    marginEnd = px(6)
                })
            }
        }
        return slot
    }

    private fun joinedActionRow(action: LibraryAction, enabled: Boolean = true, click: () -> Unit): LinearLayout =
        LinearLayout(host).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = px(50)
            setPadding(px(16), px(8), px(16), px(8))
            isEnabled = enabled
            if (!enabled) alpha = 0.38f
            addView(ImageView(host).apply {
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                setImageResource(action.icon)
                setColorFilter(muted)
            }, LayoutParams(px(20), px(20)).apply { marginEnd = px(14) })
            addView(TextView(host).apply {
                text = action.command
                textSize = 15f
                useSettingsFont(400)
                setTextColor(ink)
                includeFontPadding = false
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }, LayoutParams(0, -2, 1f))
            pressFeedback(5)
            setOnClickListener {
                selectionPulse()
                sheet.closeSheet(click)
            }
        }

    fun show(
        title: String,
        summary: String,
        items: List<LibraryEntry>,
        pinned: Boolean,
        count: Int,
        watched: Int,
        thumbnail: (ImageView, LibraryEntry, () -> Unit) -> Unit,
        run: (String) -> Unit,
        changed: (Map<String, Set<String>>) -> Unit,
    ) {
        val single = items.singleOrNull()
        val folders = items.filter { it.count > 0 }.map { it.path }
        sheet = AnyplayBottomSheet(host, title, "", artworkHeader = true)
        val video = single?.count == 0
        val headerLabels = sheet.header.getChildAt(0) as? LinearLayout
        if (headerLabels != null && summary.isNotBlank()) {
            val parts = summary.split(" · ").map { it.trim() }.filter { it.isNotEmpty() }
            val chipRow = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            parts.forEachIndexed { idx, part ->
                chipRow.addView(label(part, 11f, muted).apply {
                    typeface = compactTitleFace
                    fontFeatureSettings = "tnum"
                    setPadding(px(8), px(3), px(8), px(3))
                    background = host.sheetShape(
                        if (colors.light) colors.settingsBackground() else colors.settingsSearch(),
                        6,
                    )
                }, LayoutParams(-2, -2).apply {
                    if (idx > 0) marginStart = px(6)
                })
            }
            headerLabels.addView(chipRow, LayoutParams(-2, -2).apply { topMargin = px(6) })
        }
        sheet.header.addView(artwork(items, thumbnail), 0, LayoutParams(px(98), px(62)).apply { marginEnd = px(12) })

        // Option C top row: 3 sleek horizontal full-pill buttons (Play | Shuffle | Queue).
        fun LinearLayout.playbackPill(item: LibraryAction, enabled: Boolean = true) {
            val primary = item == LibraryAction.PLAY
            val tint = if (primary) colors.color(R.color.on_accent) else ink
            val fill = if (primary) accent else colors.settingsControl()
            val stroke = if (primary) null else (if (colors.light) 0x16000000 else 0x16FFFFFF)
            val button = host.libraryButton(item, ActionStyle.PLAYBACK, tint).apply {
                background = host.sheetShape(fill, 23, stroke)
                setPadding(px(12), 0, px(12), 0)
                pressFeedback(23)
                setOnClickListener {
                    selectionPulse()
                    sheet.closeSheet { run(item.command) }
                }
                isEnabled = enabled
                if (!enabled) alpha = 0.38f
            }
            addView(button, LayoutParams(0, px(46), 1f).apply {
                if (childCount > 0) marginStart = px(8)
            })
        }
        line(0).apply {
            playbackPill(LibraryAction.PLAY, enabled = count > 0)
            if (count > 1) playbackPill(LibraryAction.SHUFFLE)
            playbackPill(LibraryAction.QUEUE, enabled = count > 0)
        }

        // Option C joined Settings-style card list (22dp outer / 5dp inner corners, 4dp gaps).
        val joinedRows = mutableListOf<View>()
        val watch = watchAction(count, watched)
        if (single != null) {
            val canRename = single.documentId.isNotBlank() && !single.documentId.endsWith(':')
            joinedRows.add(joinedActionRow(LibraryAction.RENAME, enabled = canRename) { run(LibraryAction.RENAME.command) })
        }
        val pinAction = if (pinned) LibraryAction.UNPIN else LibraryAction.PIN
        joinedRows.add(joinedActionRow(pinAction) { run(pinAction.command) })
        if (watch != WatchAction.CLEAR && count > 0) {
            joinedRows.add(joinedActionRow(LibraryAction.WATCHED) { run(LibraryAction.WATCHED.command) })
        }
        if (watch != WatchAction.MARK) {
            joinedRows.add(joinedActionRow(LibraryAction.UNWATCHED) { run(LibraryAction.UNWATCHED.command) })
        }
        joinedRows.add(joinedActionRow(LibraryAction.PROPERTIES) { run(LibraryAction.PROPERTIES.command) })
        if (video) {
            joinedRows.add(joinedActionRow(LibraryAction.OPEN_WITH) { run(LibraryAction.OPEN_WITH.command) })
        }
        if (folders.size == items.size) {
            val prefs = host.getSharedPreferences("library", 0)
            val edits = mutableMapOf<String, Set<String>>()
            for ((key, name) in listOf("excluded" to "Exclude from library", "shortExcluded" to "Exclude from Shorts")) {
                val before = prefs.getStringSet(key, null).orEmpty()
                val rules = FolderVisibility(before, folders)
                val hidden = rules.hidden
                val row = LinearLayout(host).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(AnyplaySwitch(host, colors, rowFeedback = false).apply {
                        text = name
                        textSize = 15f
                        useSettingsFont(400)
                        setTextColor(ink)
                        background = null
                        minHeight = px(50)
                        setPadding(px(16), px(6), px(16), px(6))
                        isChecked = hidden == folders.size
                        if (!rules.canEdit) { isEnabled = false; alpha = 0.6f }
                        if (hidden in 1 until folders.size) text = host.getString(R.string.folder_hidden_count, name, hidden, folders.size)
                        setOnCheckedChangeListener { _, on ->
                            val after = rules.update(on)
                            if (after == before) edits.remove(key) else edits[key] = after
                            text = name
                        }
                    }, LayoutParams(-1, -2))
                    if (rules.hasInherited) {
                        addView(label("Parent folder exclusions still apply", Ui.caption, muted).apply {
                            setPadding(px(16), 0, px(16), px(10))
                        })
                    }
                }
                joinedRows.add(row)
            }
            sheet.setOnDismissListener { if (!host.isDestroyed && !host.isFinishing && edits.isNotEmpty()) changed(edits) }
        }

        val joined = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
        val outer = px(22).toFloat()
        val inner = px(5).toFloat()
        joinedRows.forEachIndexed { idx, row ->
            val t = if (idx == 0) outer else inner
            val b = if (idx == joinedRows.lastIndex) outer else inner
            val shape = GradientDrawable().apply {
                setColor(rowFill)
                cornerRadii = floatArrayOf(t, t, t, t, b, b, b, b)
            }
            row.background = shape
            (row.foreground as? PressStates)?.matchCorners(floatArrayOf(t, t, t, t, b, b, b, b))
            joined.addView(row, LayoutParams(-1, -2).apply { if (idx > 0) topMargin = px(4) })
        }
        body.addView(joined, LayoutParams(-1, -2).apply { topMargin = px(14) })

        sheet.body.addView(body)
        sheet.show()
    }
}
