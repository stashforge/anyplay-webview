package dev.anyplay.webview

import android.animation.ValueAnimator
import android.content.Context
import android.view.View
import android.view.ViewGroup
import kotlin.math.abs

internal const val TAG_GAP_DP = 8

/** Pack measured chips in display order and animate changes between layouts. */
internal class TagRow(context: Context) : ViewGroup(context) {
    private val gap = context.px(TAG_GAP_DP)
    private val rowOverlap = context.px(6)
    private var rowStep = 0
    private var starts = BooleanArray(0)
    private var lineHeight = 0
    private var source = emptyList<ToggleChip>()
    private var tags = emptyList<View>()
    private var lastWidths = emptyList<Int>()
    private var available = -1
    private var animateNextLayout = false
    private val moves = mutableListOf<Move>()
    private val positions = mutableMapOf<View,Move>()
    // Fade through on row crossings instead of dragging text over other labels.
    private val movement = ValueAnimator.ofFloat(0f,1f).apply {
        duration = SheetMotion.slide
        interpolator = android.view.animation.LinearInterpolator()
        addUpdateListener { animation ->
            val f = animation.animatedFraction
            val remain = 1f-SheetMotion.glide.getInterpolation(f)
            for ((tag,dx,dy,alpha,wrap) in moves) {
                when {
                    !wrap -> {
                        tag.translationX = dx*remain
                        tag.translationY = dy*remain
                        tag.alpha = 1f-(1f-alpha)*remain
                    }
                    f < .35f -> {
                        tag.translationX = dx
                        tag.translationY = dy
                        tag.alpha = alpha*(1f-f/.35f)
                    }
                    else -> {
                        val enter = Ui.ease.getInterpolation((f-.35f)/.65f)
                        tag.translationX = 0f
                        tag.translationY = gap*(1f-enter)
                        tag.alpha = enter
                    }
                }
            }
        }
    }


    fun arrange(order: List<ToggleChip>) {
        animateNextLayout = isLaidOut && context.motionStyle() != "Off"
        available = -1
        source = order
        source.forEach { tag ->
            positions.getOrPut(tag) { Move(tag) }
            if (tag.id == NO_ID) tag.id = generateViewId()
        }
        requestLayout()
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val width = MeasureSpec.getSize(widthSpec)
        measureChildren(widthSpec,heightSpec)
        val widths = source.map { it.measuredWidth }
        if (available != width || widths != lastWidths) {
            available = width
            lastWidths = widths
            tags = packChips(widths,source.map { it.isChecked },width,gap).map(source::get)
            tags.forEachIndexed { index,tag ->
                tag.accessibilityTraversalAfter = tags.getOrNull(index-1)?.id ?: NO_ID
            }
            starts = chipLineStarts(tags.map { it.measuredWidth },width,gap)
        }
        val lines = if (tags.isEmpty()) 0 else 1 + starts.count { it }
        lineHeight = tags.maxOfOrNull { it.measuredHeight } ?: 0
        rowStep = (lineHeight - rowOverlap).coerceAtLeast(0)
        tags.filter { it.measuredHeight != lineHeight }.forEach {
            it.measure(MeasureSpec.makeMeasureSpec(it.measuredWidth,MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(lineHeight,MeasureSpec.EXACTLY))
        }
        val totalHeight = if (lines == 0) 0 else lineHeight + (lines - 1) * rowStep
        setMeasuredDimension(width,resolveSize(totalHeight,heightSpec))
    }

    private data class Move(val tag: View,var dx: Float = 0f,var dy: Float = 0f,var alpha: Float = 1f,var wrap: Boolean = false)

    override fun onLayout(changed: Boolean,l: Int,t: Int,r: Int,b: Int) {
        if (!changed && !animateNextLayout && movement.isRunning) return
        val animate = animateNextLayout
        animateNextLayout = false
        movement.cancel()
        moves.clear()
        var x = 0
        var y = 0
        tags.forEachIndexed { i,tag ->
            if (starts[i]) { x = 0; y += rowStep }
            val start = if (layoutDirection == LAYOUT_DIRECTION_RTL) width-x-tag.measuredWidth else x
            val dx = tag.x-start
            val dy = tag.y-y
            tag.layout(start,y,start+tag.measuredWidth,y+tag.measuredHeight)
            x += tag.measuredWidth+gap
            if (animate && (dx != 0f || dy != 0f || tag.alpha != 1f)) {
                val move = positions.getValue(tag)
                move.dx = dx
                move.dy = dy
                move.alpha = tag.alpha
                move.wrap = abs(dy)>lineHeight/2 || abs(dx)>tag.width*1.5f
                moves.add(move)
            } else {
                tag.translationX = 0f
                tag.translationY = 0f
                tag.alpha = 1f
            }
        }
        if (moves.isNotEmpty()) movement.start()
    }
}
