package dev.anyplay.webview

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.animation.PathInterpolator

/**
 * Pixel-matched shimmering skeleton placeholder mirroring VideoLibrary's FolderItem & Item layouts
 * (list/grid, Folders/Tree/Library, and active item metadata preferences).
 */
internal class LibrarySkeleton(
    context: Context,
    private val palette: Appearance,
) : View(context) {

    private val prefs = context.getSharedPreferences("library", 0)
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shimmerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
    }
    private val shimmerMatrix = Matrix()
    private val rect = RectF()
    private val folderDrawable = context.getDrawable(R.drawable.lib_folder)!!.mutate()
    private val bg = palette.color(R.color.library_surface)
    private val textPrimary = palette.color(R.color.text_primary)
    private val folderBase = palette.color(R.color.folder_icon)

    private val artColor = if (palette.light) blendColor(bg, textPrimary, 0.115f)
        else blendColor(bg, folderBase, 0.42f)
    private val titleColor = if (palette.light) blendColor(bg, textPrimary, 0.14f)
        else blendColor(bg, textPrimary, 0.15f)
    private val subColor = if (palette.light) blendColor(bg, textPrimary, 0.085f)
        else blendColor(bg, textPrimary, 0.085f)
    private val pillCutColor = if (palette.light) blendColor(bg, textPrimary, 0.18f)
        else blendColor(bg, artColor, 0.22f)
    private val shimmerColor = if (palette.light) 0x70FFFFFF else 0x1EFFFFFF

    private var shimmerShader: LinearGradient? = null
    private var shaderWidth = 0
    private var progress = 0.35f
    private var animator: ValueAnimator? = null

    private val titleWidths = floatArrayOf(0.42f, 0.39f, 0.48f, 0.54f, 0.50f, 0.38f, 0.46f, 0.41f)
    private val pathWidths = floatArrayOf(0.78f, 0.72f, 0.72f, 0.72f, 0.72f, 0.76f, 0.74f, 0.70f)
    private val chipWidthsA = intArrayOf(52, 52, 54, 52, 54, 48, 48, 52)
    private val chipWidthsB = intArrayOf(52, 52, 52, 52, 52, 46, 52, 50)
    private val videoTitleWidths = floatArrayOf(0.74f, 0.58f, 0.82f, 0.64f, 0.78f, 0.60f, 0.70f, 0.66f)
    private val videoPathWidths = floatArrayOf(0.56f, 0.48f, 0.62f, 0.44f, 0.54f, 0.50f, 0.58f, 0.46f)

    private var mode = "Folders"
    private var grid = false

    // Measured exact line/chip heights matching FolderItem & Item TextViews at the active fontScale/density.
    private data class Metrics(
        val folderTitleH: Int,
        val folderPathH: Int,
        val folderChipH: Int,
        val videoTitleH: Int,
        val videoPathH: Int,
        val videoSizeH: Int,
    )
    private val metrics: Metrics by lazy {
        val unspec = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        fun measureText(sizeSp: Float, face: android.graphics.Typeface?, includePad: Boolean, padV: Int = 0, sample: String = "Ag"): Int {
            val tv = android.widget.TextView(context).apply {
                text = sample
                textSize = sizeSp
                if (face != null) typeface = face
                includeFontPadding = includePad
                isSingleLine = true
                setPadding(0, padV, 0, padV)
            }
            tv.measure(unspec, unspec)
            return tv.measuredHeight
        }
        val settingsFace = context.settingsTypeface(400)
        val chipPadV = dp(2f).toInt()
        Metrics(
            folderTitleH = measureText(Ui.body, settingsFace, includePad = false),
            folderPathH = measureText(12f, null, includePad = false),
            folderChipH = maxOf(
                measureText(10f, compactTitleFace, includePad = true, padV = chipPadV, sample = "3 videos"),
                measureText(11f, null, includePad = true, padV = chipPadV, sample = "327 MB"),
            ),
            videoTitleH = measureText(Ui.body, settingsFace, includePad = true),
            videoPathH = measureText(12f, null, includePad = true),
            videoSizeH = measureText(11f, null, includePad = true, padV = chipPadV, sample = "327 MB"),
        )
    }

    init {
        background = GradientDrawable().apply {
            setColor(bg)
            cornerRadius = dp(24f)
        }
        clipToOutline = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    fun configure(mode: String, grid: Boolean) {
        if (this.mode == mode && this.grid == grid) return
        this.mode = mode
        this.grid = grid
        invalidate()
    }

    fun previewFrame(shimmerProgress: Float) {
        stopShimmer()
        progress = shimmerProgress.coerceIn(0f, 1f)
        invalidate()
    }

    private fun syncShimmer() {
        val shouldRun = visibility == VISIBLE && isAttachedToWindow && context.motionStyle() != "Off"
        if (shouldRun) startShimmer() else stopShimmer()
    }

    private fun startShimmer() {
        if (animator?.isRunning == true) return
        animator?.cancel()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1350L
            repeatCount = ValueAnimator.INFINITE
            interpolator = PathInterpolator(0.4f, 0f, 0.2f, 1f)
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun stopShimmer() {
        animator?.cancel()
        animator = null
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        syncShimmer()
    }

    override fun onDetachedFromWindow() {
        stopShimmer()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        syncShimmer()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && w != shaderWidth) {
            shaderWidth = w
            val band = w * 0.52f
            shimmerShader = LinearGradient(
                0f, 0f, band, h * 0.18f,
                intArrayOf(Color.TRANSPARENT, shimmerColor, Color.TRANSPARENT),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP,
            )
            shimmerPaint.shader = shimmerShader
        }
    }

    private fun round(l: Float, t: Float, r: Float, b: Float, rad: Float, color: Int, canvas: Canvas) {
        brush.color = color
        rect.set(l, t, r, b)
        canvas.drawRoundRect(rect, rad, rad, brush)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val padH = dp(8f)
        val padTop = dp(4f)
        val spacing = dp(8f)
        val itemPadH = dp(8f)
        val itemPadV = dp(12f)
        val showFolderDuration = prefs.getBoolean("folderDuration", prefs.getBoolean("duration", true))
        val showLocation = prefs.getBoolean("location", true)
        val showSize = prefs.getBoolean("size", true)
        val isLibrary = mode == "Library"

        val save = canvas.saveLayer(0f, 0f, w, h, null)
        val m = metrics

        if (grid) {
            val cols = (resources.configuration.screenWidthDp / 164).coerceAtLeast(2)
            val usableW = w - padH * 2f - spacing * (cols - 1)
            val colW = usableW / cols
            val tileH = if (isLibrary) {
                itemPadV * 2f + dp(100f) + dp(8f) + m.videoTitleH + dp(4f) + m.videoPathH
            } else {
                itemPadV * 2f + dp(64f) + dp(8f) + m.folderTitleH + dp(8f) + m.folderChipH
            }
            var y = padTop
            var idx = 0
            while (y < h) {
                for (c in 0 until cols) {
                    val x = padH + c * (colW + spacing)
                    if (isLibrary) {
                        drawVideoTile(canvas, x, y, colW, itemPadH, itemPadV, m, showFolderDuration)
                    } else {
                        drawFolderTile(canvas, x, y, colW, itemPadH, itemPadV, m, showSize)
                    }
                    idx++
                }
                y += tileH + spacing
            }
        } else {
            val pathVisible = mode == "Folders" && showLocation
            val folderLabelsH = m.folderTitleH + (if (pathVisible) dp(4f) + m.folderPathH else 0f) + dp(8f) + m.folderChipH
            val videoMetaH = if (showSize) maxOf(m.videoSizeH.toFloat(), m.videoPathH.toFloat()) else m.videoPathH.toFloat()
            val videoLabelsH = m.videoTitleH + dp(8f) + videoMetaH
            val rowH = if (isLibrary) {
                itemPadV * 2f + maxOf(dp(72f), videoLabelsH)
            } else {
                itemPadV * 2f + maxOf(dp(64f), folderLabelsH)
            }
            val rowW = w - padH * 2f
            var y = padTop
            var idx = 0
            while (y < h) {
                if (isLibrary) {
                    drawVideoRow(canvas, padH, y, rowW, rowH, itemPadH, m, idx, showFolderDuration, showLocation, showSize)
                } else {
                    drawFolderRow(canvas, padH, y, rowW, rowH, itemPadH, m, idx, showLocation, showSize)
                }
                y += rowH + spacing
                idx++
            }
        }

        val shader = shimmerShader
        if (shader != null && (animator?.isRunning == true || progress > 0f)) {
            val travel = w * 1.9f
            val dx = -w * 0.52f + travel * progress
            shimmerMatrix.setTranslate(dx, 0f)
            shader.setLocalMatrix(shimmerMatrix)
            canvas.drawRect(0f, 0f, w, h, shimmerPaint)
        }
        canvas.restoreToCount(save)
    }

    private fun drawFolderArt(canvas: Canvas, left: Float, top: Float) {
        val artW = dp(80f).toInt()
        val artH = dp(64f).toInt()
        val l = left.toInt()
        val t = top.toInt()
        folderDrawable.setTint(artColor)
        folderDrawable.setBounds(l, t, l + artW, t + artH)
        folderDrawable.draw(canvas)
    }

    private fun drawFolderRow(
        canvas: Canvas, x: Float, y: Float, rowW: Float, rowH: Float,
        padH: Float, m: Metrics, index: Int,
        showLocation: Boolean, showSize: Boolean,
    ) {
        val artW = dp(80f)
        val artH = dp(64f)
        val artLeft = x + padH
        val artTop = y + (rowH - artH) / 2f
        drawFolderArt(canvas, artLeft, artTop)

        val textLeft = artLeft + artW + dp(16f)
        val textAvail = (x + rowW - padH - textLeft).coerceAtLeast(dp(48f))
        val pathVisible = mode == "Folders" && showLocation
        val labelsH = m.folderTitleH + (if (pathVisible) dp(4f) + m.folderPathH else 0f) + dp(8f) + m.folderChipH
        var cy = y + (rowH - labelsH) / 2f

        val titleBarH = dp(15f).coerceAtMost(m.folderTitleH.toFloat())
        val tw = textAvail * titleWidths[index % titleWidths.size]
        val titleTop = cy + (m.folderTitleH - titleBarH) / 2f
        round(textLeft, titleTop, textLeft + tw, titleTop + titleBarH, dp(6f), titleColor, canvas)
        cy += m.folderTitleH

        if (pathVisible) {
            cy += dp(4f)
            val pathBarH = dp(10.5f).coerceAtMost(m.folderPathH.toFloat())
            val pw = textAvail * pathWidths[index % pathWidths.size]
            val pathTop = cy + (m.folderPathH - pathBarH) / 2f
            round(textLeft, pathTop, textLeft + pw, pathTop + pathBarH, dp(5f), subColor, canvas)
            cy += m.folderPathH
        }

        cy += dp(8f)
        val chipH = m.folderChipH.toFloat()
        val cw1 = dp(chipWidthsA[index % chipWidthsA.size].toFloat())
        round(textLeft, cy, textLeft + cw1, cy + chipH, dp(6f), subColor, canvas)
        if (showSize) {
            val cw2 = dp(chipWidthsB[index % chipWidthsB.size].toFloat())
            val sx = textLeft + cw1 + dp(8f)
            round(sx, cy, sx + cw2, cy + chipH, dp(6f), subColor, canvas)
        }
    }

    private fun drawFolderTile(
        canvas: Canvas, x: Float, y: Float, colW: Float,
        padH: Float, padV: Float, m: Metrics, showSize: Boolean,
    ) {
        val artW = dp(80f)
        val artH = dp(64f)
        val cx = x + colW / 2f
        drawFolderArt(canvas, cx - artW / 2f, y + padV)

        var cy = y + padV + artH + dp(8f)
        val titleBarH = dp(14f).coerceAtMost(m.folderTitleH.toFloat())
        val tw = (colW - padH * 2f) * 0.66f
        val titleTop = cy + (m.folderTitleH - titleBarH) / 2f
        round(cx - tw / 2f, titleTop, cx + tw / 2f, titleTop + titleBarH, dp(6f), titleColor, canvas)
        cy += m.folderTitleH + dp(8f)

        val cw1 = dp(48f)
        val cw2 = dp(44f)
        val gap = dp(8f)
        val chipH = m.folderChipH.toFloat()
        val total = if (showSize) cw1 + gap + cw2 else cw1
        val startX = cx - total / 2f
        round(startX, cy, startX + cw1, cy + chipH, dp(6f), subColor, canvas)
        if (showSize) {
            round(startX + cw1 + gap, cy, startX + cw1 + gap + cw2, cy + chipH, dp(6f), subColor, canvas)
        }
    }

    private fun drawVideoRow(
        canvas: Canvas, x: Float, y: Float, rowW: Float, rowH: Float,
        padH: Float, m: Metrics, index: Int,
        showDuration: Boolean, showLocation: Boolean, showSize: Boolean,
    ) {
        val artW = dp(128f)
        val artH = dp(72f)
        val artLeft = x + padH
        val artTop = y + (rowH - artH) / 2f
        round(artLeft, artTop, artLeft + artW, artTop + artH, dp(12f), artColor, canvas)
        if (showDuration) {
            val pw = dp(38f)
            val ph = dp(17f)
            round(
                artLeft + artW - dp(8f) - pw,
                artTop + artH - dp(8f) - ph,
                artLeft + artW - dp(8f),
                artTop + artH - dp(8f),
                dp(8f),
                pillCutColor,
                canvas,
            )
        }

        val textLeft = artLeft + artW + dp(16f)
        val textAvail = (x + rowW - padH - textLeft).coerceAtLeast(dp(48f))
        val metaH = if (showSize) maxOf(m.videoSizeH.toFloat(), m.videoPathH.toFloat()) else m.videoPathH.toFloat()
        val labelsH = m.videoTitleH + dp(8f) + metaH
        var cy = y + (rowH - labelsH) / 2f

        val titleBarH = dp(15f).coerceAtMost(m.videoTitleH.toFloat())
        val tw = textAvail * videoTitleWidths[index % videoTitleWidths.size]
        val titleTop = cy + (m.videoTitleH - titleBarH) / 2f
        round(textLeft, titleTop, textLeft + tw, titleTop + titleBarH, dp(6f), titleColor, canvas)
        cy += m.videoTitleH + dp(8f)

        var mx = textLeft
        if (showSize) {
            val sw = dp(48f)
            val sizeTop = cy + (metaH - m.videoSizeH) / 2f
            round(mx, sizeTop, mx + sw, sizeTop + m.videoSizeH, dp(6f), subColor, canvas)
            mx += sw + dp(8f)
        }
        if (showLocation) {
            val remain = (x + rowW - padH - mx).coerceAtLeast(dp(24f))
            val pw = remain * videoPathWidths[index % videoPathWidths.size]
            val pathBarH = dp(10.5f).coerceAtMost(m.videoPathH.toFloat())
            val pathTop = cy + (metaH - pathBarH) / 2f
            round(mx, pathTop, mx + pw, pathTop + pathBarH, dp(5f), subColor, canvas)
        }
    }

    private fun drawVideoTile(
        canvas: Canvas, x: Float, y: Float, colW: Float,
        padH: Float, padV: Float, m: Metrics, showDuration: Boolean,
    ) {
        val artLeft = x + padH
        val artRight = x + colW - padH
        val artTop = y + padV
        val artH = dp(100f)
        round(artLeft, artTop, artRight, artTop + artH, dp(12f), artColor, canvas)
        if (showDuration) {
            val pw = dp(38f)
            val ph = dp(17f)
            round(artRight - dp(8f) - pw, artTop + artH - dp(8f) - ph, artRight - dp(8f), artTop + artH - dp(8f), dp(8f), pillCutColor, canvas)
        }
        val avail = (artRight - artLeft).coerceAtLeast(dp(40f))
        var cy = artTop + artH + dp(8f)
        val titleBarH = dp(14f).coerceAtMost(m.videoTitleH.toFloat())
        val titleTop = cy + (m.videoTitleH - titleBarH) / 2f
        round(artLeft, titleTop, artLeft + avail * 0.78f, titleTop + titleBarH, dp(6f), titleColor, canvas)
        cy += m.videoTitleH + dp(4f)
        val pathBarH = dp(10.5f).coerceAtMost(m.videoPathH.toFloat())
        val pathTop = cy + (m.videoPathH - pathBarH) / 2f
        round(artLeft, pathTop, artLeft + avail * 0.50f, pathTop + pathBarH, dp(5f), subColor, canvas)
    }
}
