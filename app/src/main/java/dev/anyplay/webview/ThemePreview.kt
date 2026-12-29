package dev.anyplay.webview

import android.app.Activity
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ScrollView
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import kotlin.math.roundToInt

internal val previewClips = listOf("Camera","Documentaries","Movies","Music","Recordings","Travel","Videos","WhatsApp").flatMapIndexed { i, folder ->
    (1..(i % 3) + 2).map { n ->
        LibraryEntry(100L*i+n,"Clip $n.mp4","Internal storage/$folder",182000L*n,1000L,
            64000000L*n,unwatched=if(n==1) 1 else 0,documentId="sample:$folder/$n")
    }
}

private fun cameraCutout(canvas:Canvas,paint:Paint,width:Int,d:Float) {
    val pillW = 64f * d
    val pillH = 16.5f * d
    val pillT = 7.5f * d
    val pillL = (width - pillW) / 2f
    val cy = pillT + pillH / 2f
    paint.style = Paint.Style.FILL
    paint.color = 0xFF000000.toInt()
    canvas.drawRoundRect(pillL, pillT, pillL + pillW, pillT + pillH, pillH / 2f, pillH / 2f, paint)
    // Right-side camera lens inside Dynamic Island
    val lensCx = pillL + pillW - 9.2f * d
    paint.color = 0xFF141822.toInt()
    canvas.drawCircle(lensCx, cy, 3.6f * d, paint)
    paint.color = 0xFF283454.toInt()
    canvas.drawCircle(lensCx, cy, 2.0f * d, paint)
    paint.color = 0xFF4F69A8.toInt()
    canvas.drawCircle(lensCx - 0.6f * d, cy - 0.6f * d, 0.7f * d, paint)
}

/** Draw an iPhone 15/16 Pro status bar matched to real proportions: slim Dynamic Island, 9:41, tight signal/Wi-Fi, percentage battery. */
private fun previewStatusBar(host: Activity, bg: Int, ink: Int, landscape: Boolean): View {
    val barH = host.px(if (landscape) 18 else 32)
    return object : View(host) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = host.px(if (landscape) 8 else 10).toFloat()
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
        }
        private val batTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = host.px(7).toFloat()
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
        }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            canvas.drawColor(bg)
            val d = resources.displayMetrics.density

            if (!landscape) {
                // Real iPhone 15/16 Pro proportions: slim Dynamic Island closer to top bezel
                val pillW = 64f * d

                val pillL = (width - pillW) / 2f
                val cy = 15.75f * d
                val fm = textPaint.fontMetrics
                val baseline = cy - (fm.bottom + fm.top) / 2f

                cameraCutout(canvas,paint,width,d)

                // Left ear: centered 9:41
                canvas.drawText("9:41", pillL / 2f + 1.5f * d, baseline, textPaint)

                // Right ear: compact 4-bar signal + 2-arc Wi-Fi + filled iOS percentage battery
                val rightCenter = pillL + pillW + (width - (pillL + pillW)) / 2f - 1.5f * d
                val clusterW = 47f * d
                val x0 = rightCenter - clusterW / 2f

                // 4 rounded vertical signal bars (tighter spacing like iOS)
                paint.style = Paint.Style.FILL
                val barW = 1.85f * d
                val barGap = 1.15f * d
                val barHeights = floatArrayOf(3.0f, 4.7f, 6.4f, 8.2f)
                val sigBottom = cy + 3.9f * d
                for (i in barHeights.indices) {
                    val bx = x0 + i * (barW + barGap)
                    val bh = barHeights[i] * d
                    paint.color = if (i < 3) ink else (ink and 0x00FFFFFF) or 0x50000000.toInt()
                    canvas.drawRoundRect(bx, sigBottom - bh, bx + barW, sigBottom, 0.9f * d, 0.9f * d, paint)
                }

                // Crisp iOS Wi-Fi (2 arcs + dot)
                val wifiCx = x0 + 18.2f * d
                val wifiCy = cy + 3.1f * d
                paint.color = ink
                paint.style = Paint.Style.STROKE
                paint.strokeCap = Paint.Cap.ROUND
                paint.strokeWidth = 1.35f * d
                for (rDp in floatArrayOf(3.5f, 6.2f)) {
                    val r = rDp * d
                    canvas.drawArc(wifiCx - r, wifiCy - r, wifiCx + r, wifiCy + r, 226f, 88f, false, paint)
                }
                paint.style = Paint.Style.FILL
                canvas.drawCircle(wifiCx, wifiCy, 1.15f * d, paint)

                // iOS 16+ filled percentage battery capsule with nub
                val batL = x0 + 26.8f * d
                val batW = 17.5f * d
                val batH = 9.4f * d
                val batT = cy - batH / 2f
                paint.style = Paint.Style.FILL
                paint.color = (ink and 0x00FFFFFF) or 0x3D000000.toInt()
                canvas.drawRoundRect(batL, batT, batL + batW, batT + batH, 2.8f * d, 2.8f * d, paint)
                // Active charge fill (82%)
                val fillW = batW * 0.82f
                paint.color = ink
                canvas.drawRoundRect(batL, batT, batL + fillW, batT + batH, 2.8f * d, 2.8f * d, paint)
                // Percentage number inside battery
                batTextPaint.color = if (Color.luminance(ink) > 0.5f) 0xFF141418.toInt() else Color.WHITE
                val bfm = batTextPaint.fontMetrics
                canvas.drawText("82", batL + batW / 2f, cy - (bfm.bottom + bfm.top) / 2f, batTextPaint)
                // Terminal nub
                paint.color = (ink and 0x00FFFFFF) or 0x60000000.toInt()
                canvas.drawArc(
                    batL + batW + 0.4f * d, cy - 1.7f * d, batL + batW + 2.2f * d, cy + 1.7f * d,
                    -90f, 180f, true, paint
                )
            } else {
                val cy = height / 2f
                val fm = textPaint.fontMetrics
                val baseline = cy - (fm.bottom + fm.top) / 2f
                textPaint.textAlign = Paint.Align.LEFT
                canvas.drawText("9:41", 14f * d, baseline, textPaint)
                val right = width - 12f * d
                val batW = 13f * d
                val batH = 6.8f * d
                val batL = right - batW
                val batT = cy - batH / 2f
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 0.8f * d
                paint.color = (ink and 0x00FFFFFF) or 0x77000000.toInt()
                canvas.drawRoundRect(batL, batT, batL + batW, batT + batH, 2f * d, 2f * d, paint)
                paint.style = Paint.Style.FILL
                paint.color = ink
                canvas.drawRoundRect(batL + 1.2f * d, batT + 1.2f * d, batL + batW - 2.6f * d, batT + batH - 1.2f * d, 1f * d, 1f * d, paint)
            }
        }
    }.apply { layoutParams = LayoutParams(-1, barH) }
}

internal enum class PreviewMode { PORTRAIT, LANDSCAPE }

/** Display the real library in the selected portion of the phone frame. */
internal fun homePreview(host: Activity, draft: ThemePalette, light: Boolean, mode: PreviewMode, offset: Int = 0): View {
    val landscape = mode == PreviewMode.LANDSCAPE
    val palette = Appearance(host, preview = draft, previewLight = light)
    val bg = palette.settingsBackground()
    val ink = palette.color(R.color.text_primary)
    val d = host.resources.displayMetrics.density
    val sideBtnW = 1.8f * d
    val titaniumW = 2f * d
    val bezelSide = 2.9f * d
    val outerR = 34f * d
    val innerR = outerR - bezelSide
    val bezelColor = 0xFF050507.toInt()
    val tiDark = if (light) 0xFF8C9099.toInt() else 0xFF3E4047.toInt()
    val tiLight = if (light) 0xFFD4D7DE.toInt() else 0xFF858892.toInt()
    val tiMid = if (light) 0xFFB0B4BC.toInt() else 0xFF5D5F68.toInt()

    val library = VideoLibrary(host, palette, previewClips) {}.apply { renderSample() }
    val appContent = LinearLayout(host).apply {
        orientation = if (landscape) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        setBackgroundColor(bg)
        HomeDock(host, palette, landscape).apply { select(0) }.mount(this, library)
        pivotX = 0f
        pivotY = 0f
    }

    val viewport = object : FrameLayout(host) {
        init { addView(appContent) }
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val w = MeasureSpec.getSize(widthMeasureSpec)
            val h = MeasureSpec.getSize(heightMeasureSpec)
            val scale = (if (landscape) h else w).toFloat() / host.px(393)
            appContent.scaleX = scale
            appContent.scaleY = scale
            val targetW = (w / scale).roundToInt()
            val targetH = (h / scale).roundToInt().coerceAtLeast(1)
            appContent.measure(
                MeasureSpec.makeMeasureSpec(targetW, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(targetH, MeasureSpec.EXACTLY),
            )
            setMeasuredDimension(w, h)
        }
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            appContent.layout(0, 0, appContent.measuredWidth, appContent.measuredHeight)
        }
    }

    val phoneScreen = object : LinearLayout(host) {
        private val clipPath = Path()
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bg }
        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            clipPath.reset()
            clipPath.addRoundRect(
                0f, 0f, w.toFloat(), h.toFloat(),
                innerR, innerR,
                Path.Direction.CW,
            )
        }
        override fun draw(canvas: Canvas) {
            val checkpoint = canvas.save()
            canvas.clipPath(clipPath)
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)
            super.draw(canvas)
            if (landscape) {
                canvas.translate(0f,height.toFloat())
                canvas.rotate(-90f)
                cameraCutout(canvas,bgPaint,height,d)
                bgPaint.color=bg
            }
            canvas.restoreToCount(checkpoint)
        }
    }.apply {
        orientation = LinearLayout.VERTICAL
        setWillNotDraw(false)
        if (landscape) setPadding(host.px(28),0,host.px(10),0)
        addView(previewStatusBar(host, bg, ink, landscape))
        addView(viewport, LayoutParams(-1, 0, 1f))
    }

    // Keep the frame outside the scaled library viewport.
    val short = host.px(258)
    val long = host.px(548)
    val frame = object : FrameLayout(host) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rail = Paint(Paint.ANTI_ALIAS_FLAG)
        private val outerPath = Path()
        private val bezelPath = Path()
        private val sidePad = (sideBtnW + titaniumW + bezelSide).roundToInt()
        private val topPad = (titaniumW + bezelSide).roundToInt()

        init {
            setWillNotDraw(false)
            descendantFocusability = FOCUS_BLOCK_DESCENDANTS
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            importantForAutofill = IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            if (landscape) setPadding(topPad, sidePad, topPad, sidePad)
            else setPadding(sidePad, topPad, sidePad, topPad)
            addView(phoneScreen, FrameLayout.LayoutParams(-1, -1))
        }

        override fun onMeasure(w:Int,h:Int) {
            // Scroll views leave the scrolling axis unconstrained.
            val cross = MeasureSpec.getSize(if (landscape) h else w).coerceIn(1,short)
            val length = (cross.toFloat()*long/short).roundToInt()
            super.onMeasure(
                MeasureSpec.makeMeasureSpec(if (landscape) length else cross,MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(if (landscape) cross else length,MeasureSpec.EXACTLY))
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            val shortEdge = if (landscape) h else w
            val longEdge = if (landscape) w else h
            val bodyL = sideBtnW
            val bodyR = shortEdge - sideBtnW
            rail.shader = LinearGradient(
                bodyL, 0f, bodyR, 0f,
                intArrayOf(tiDark, tiLight, tiMid, tiLight, tiDark),
                floatArrayOf(0f, 0.05f, 0.5f, 0.95f, 1f),
                Shader.TileMode.CLAMP,
            )
            val outR = outerR + titaniumW
            outerPath.reset()
            outerPath.addRoundRect(
                RectF(bodyL, 0f, bodyR, longEdge.toFloat()),
                outR, outR,
                Path.Direction.CW,
            )
            bezelPath.reset()
            bezelPath.addRoundRect(
                RectF(bodyL + titaniumW, titaniumW, bodyR - titaniumW, longEdge - titaniumW),
                outerR, outerR,
                Path.Direction.CW,
            )
        }

        override fun onDraw(canvas: Canvas) {
            val bodyL = sideBtnW
            val checkpoint=canvas.save()
            // Rotate only the hardware. Home uses its own landscape layout.
            if (landscape) {
                canvas.translate(0f,height.toFloat())
                canvas.rotate(-90f)
            }
            val bodyR = (if (landscape) height else width) - sideBtnW

            // Side hardware buttons: left (Action + Vol Up + Vol Down), right (Side/Power)
            run {
                paint.style = Paint.Style.FILL
                paint.color = tiMid
                val br = 1.2f * d
                // Action button
                canvas.drawRoundRect(0f, 62f * d, bodyL + 0.8f * d, 76f * d, br, br, paint)
                // Volume Up
                canvas.drawRoundRect(0f, 88f * d, bodyL + 0.8f * d, 114f * d, br, br, paint)
                // Volume Down
                canvas.drawRoundRect(0f, 122f * d, bodyL + 0.8f * d, 148f * d, br, br, paint)
                // Power / Side button
                canvas.drawRoundRect(bodyR - 0.8f * d, 92f * d, bodyR + sideBtnW, 132f * d, br, br, paint)
            }

            // Brushed titanium outer rail with realistic specular edge gradient
            paint.style = Paint.Style.FILL
            canvas.drawPath(outerPath, rail)

            // Subtle antenna band ticks on titanium rail
            run {
                paint.color = (if (light) 0xFF8E929B.toInt() else 0xFF2D2E35.toInt())
                canvas.drawRect(bodyL, 48f * d, bodyL + titaniumW, 50f * d, paint)
                canvas.drawRect(bodyR - titaniumW, 48f * d, bodyR, 50f * d, paint)
            }

            // Deep black inner glass bezel
            paint.color = bezelColor
            canvas.drawPath(bezelPath, paint)
            canvas.restoreToCount(checkpoint)
        }

        override fun onDetachedFromWindow() {
            library.dispose()
            super.onDetachedFromWindow()
        }
        override fun dispatchTouchEvent(event: MotionEvent) = false
        override fun dispatchGenericMotionEvent(ev: MotionEvent) = false
    }

    // The whole device scrolls. Its sample controls never receive taps.
    return if (landscape) object : HorizontalScrollView(host) {
        private var initial = true
        init {
            isHorizontalScrollBarEnabled = false
            addView(frame,FrameLayout.LayoutParams(long,-1,Gravity.CENTER_VERTICAL))
        }
        override fun onLayout(changed:Boolean,l:Int,t:Int,r:Int,b:Int) {
            super.onLayout(changed,l,t,r,b)
            if (initial && width>0) {
                scrollTo(offset,0)
                initial=false
            }
        }
    } else object : ScrollView(host) {
        private var initial = true
        init {
            isVerticalScrollBarEnabled = false
            addView(frame,FrameLayout.LayoutParams(-1,long,Gravity.CENTER_HORIZONTAL))
        }
        override fun onLayout(changed:Boolean,l:Int,t:Int,r:Int,b:Int) {
            super.onLayout(changed,l,t,r,b)
            if (initial && height>0) {
                scrollTo(0,offset)
                initial=false
            }
        }
    }
}
