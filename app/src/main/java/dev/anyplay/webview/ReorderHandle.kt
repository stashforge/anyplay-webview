package dev.anyplay.webview

import android.view.MotionEvent
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView

/** Preview the insertion with translations. Commit only after release. */
@android.annotation.SuppressLint("ViewConstructor") // Created in code with its owning controls, never inflated.
internal class ReorderHandle(private val list: LinearLayout, private val row: View,
                             private val move: (Int,Int) -> Unit) : ImageView(list.context) {
    private val position = IntArray(2)
    private var scroll: ScrollView? = null
    private var grab = 0f
    private var pointer = 0f
    private var from = -1
    private var to = -1
    private var motion = true
    private val tick = object : Runnable {
        override fun run() {
            if (from < 0 || !isAttachedToWindow) return
            scroll?.let {
                it.getLocationOnScreen(position)
                val y = pointer - position[1]
                val edge = context.px(40)
                val step = context.px(6)
                it.scrollBy(0,when {
                    y < edge -> -step
                    y > it.height - edge -> step
                    else -> 0
                })
            }
            update()
            postOnAnimation(this)
        }
    }

    private fun update() {
        list.getLocationOnScreen(position)
        val top = (pointer - position[1] - grab).coerceIn(0f,(list.height-row.height).coerceAtLeast(0).toFloat())
        row.translationY = top - row.top
        val centre = top + row.height/2
        var target = from
        for (i in 0 until list.childCount) {
            val child = list.getChildAt(i)
            if (centre >= child.top && centre < child.bottom) target = i
        }
        if (target == to) return
        to = target
        for (i in 0 until list.childCount) {
            if (i == from) continue
            val offset = when {
                i > from && i <= to -> -row.height
                i < from && i >= to -> row.height
                else -> 0
            }.toFloat()
            val child = list.getChildAt(i)
            if (motion) child.animate().translationY(offset).setDuration(120)
            else child.translationY = offset
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        pointer = event.rawY
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent.requestDisallowInterceptTouchEvent(true)
                from = list.indexOfChild(row)
                to = from
                row.getLocationOnScreen(position)
                grab = pointer - position[1]
                scroll = generateSequence(list.parent) { it.parent }.filterIsInstance<ScrollView>().firstOrNull()
                motion = context.motionStyle() != OFF
                row.translationZ = context.px(4).toFloat()
                postOnAnimation(tick)
            }
            MotionEvent.ACTION_MOVE -> if (from >= 0) update()
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> {
                removeCallbacks(tick)
                parent.requestDisallowInterceptTouchEvent(false)
                for (i in 0 until list.childCount) list.getChildAt(i).apply {
                    animate().cancel()
                    translationY = 0f
                    translationZ = 0f
                }
                val origin = from
                from = -1
                if (event.actionMasked == MotionEvent.ACTION_UP && origin >= 0) {
                    if (origin != to) move(origin,to) else performClick()
                }
            }
        }
        return true
    }

    override fun performClick() = super.performClick()
}
