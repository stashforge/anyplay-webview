package dev.anyplay.webview

import android.content.Context
import android.text.Layout
import android.text.StaticLayout
import android.text.TextUtils
import android.widget.TextView

/** Android's middle ellipsis only works for one line. Fit a middle cut to two measured lines. */
internal class SheetTitle(context: Context, private val original: String) : TextView(context) {
    private var measuredFor = -1
    init {
        text = original
        textSize = Ui.compact
        useSettingsFont(500)
        isAccessibilityHeading = true
        contentDescription = original
        includeFontPadding = false
        maxLines = 2
        hyphenationFrequency = Layout.HYPHENATION_FREQUENCY_NONE
    }

    override fun onMeasure(widthMeasureSpec: Int,heightMeasureSpec: Int) {
        val limit = MeasureSpec.getSize(widthMeasureSpec)
        if (limit > 0 && limit != measuredFor) {
            measuredFor = limit
            fun fits(value: CharSequence) = StaticLayout.Builder.obtain(value,0,value.length,paint,limit)
                .setMaxLines(3).setBreakStrategy(breakStrategy).setHyphenationFrequency(hyphenationFrequency).build().lineCount <= 2
            if (fits(original)) text = original
            else {
                var low = limit.toFloat()
                var high = low*2
                var best = TextUtils.ellipsize(original,paint,low,TextUtils.TruncateAt.MIDDLE)
                repeat(10) {
                    val width = (low+high)/2
                    val trial = TextUtils.ellipsize(original,paint,width,TextUtils.TruncateAt.MIDDLE)
                    if (fits(trial)) { best = trial; low = width } else high = width
                }
                text = best
            }
        }
        super.onMeasure(widthMeasureSpec,heightMeasureSpec)
    }
}
