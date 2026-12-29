package dev.anyplay.webview

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.InputType
import android.view.Gravity
import android.widget.EditText

/** One scrolling text layout keeps the line numbers aligned with the cursor and IME. */
internal class CodeField @JvmOverloads constructor(context: Context, palette: Appearance = Appearance(context)) : EditText(context) {
    private val accent = palette.color(R.color.accent)
    private val surface = palette.color(R.color.library_surface)
    private val muted = palette.color(R.color.text_secondary)
    private val gutter = Paint(Paint.ANTI_ALIAS_FLAG)
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private val inset = dp(32)
    private var currentLine = 0
    var onCursor: ((Int,Int) -> Unit)? = null

    init {
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        typeface = Typeface.MONOSPACE
        textSize = 14f
        setTextColor(palette.color(R.color.text_primary))
        setHintTextColor(muted)
        highlightColor = palette.color(R.color.track_active)
        gravity = Gravity.TOP or Gravity.START
        textDirection = TEXT_DIRECTION_LTR
        layoutDirection = LAYOUT_DIRECTION_LTR
        setHorizontallyScrolling(true)
        isVerticalScrollBarEnabled = false
        setLineSpacing(dp(4).toFloat(),1f)
        setPadding(inset,dp(16),dp(16),dp(16))
        setBackgroundColor(surface)
        gutter.typeface = Typeface.MONOSPACE
        gutter.textAlign = Paint.Align.RIGHT
        gutter.textSize = textSize * .77f
        isSaveEnabled = false
    }

    override fun onDraw(canvas: Canvas) {
        val lines = layout ?: return super.onDraw(canvas)
        val offset = selectionStart.coerceIn(0,lines.text.length)
        val line = lines.getLineForOffset(offset)
        if (line != currentLine) {
            currentLine = line
            onCursor?.invoke(line+1,lines.lineCount)
        }
        val y = totalPaddingTop
        val x = scrollX.toFloat()
        gutter.color = accent
        gutter.alpha = 15
        canvas.drawRect(x,(y+lines.getLineTop(line)).toFloat(),x+width,
            (y+lines.getLineBottom(line)).toFloat(),gutter)
        super.onDraw(canvas)
        // Only draw the visible gutter, even for large imports.
        gutter.color = surface
        canvas.drawRect(x,scrollY.toFloat(),x+inset-dp(5),scrollY+height.toFloat(),gutter)
        val first = lines.getLineForVertical(scrollY-y)
        val last = lines.getLineForVertical(scrollY+height-y)
        val numberRight = x + dp(21)
        val maxNumberWidth = dp(17).toFloat()
        for (i in first..last) {
            gutter.color = if (i == line) accent else muted
            gutter.alpha = if (i == line) 255 else 150
            val number = (i+1).toString()
            gutter.textScaleX = 1f
            gutter.textScaleX = minOf(1f,maxNumberWidth/gutter.measureText(number))
            canvas.drawText(number,numberRight,(y+lines.getLineBaseline(i)).toFloat(),gutter)
        }
    }
}
