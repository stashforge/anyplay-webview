package dev.anyplay.webview

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.roundToInt

/** One title morphs smoothly from the expanded header into the action bar and snaps to either end. */
internal class SettingsScaffold(
    private val pane: LinearLayout, palette: Appearance, private val left: View, private val right: View,
    private val scroll: ScrollView, content: LinearLayout, pinned: View? = null
) {
    private val ctx = pane.context
    private val accent = palette.color(R.color.accent)
    private val expandedTop = ctx.px(26)
    private val expandedBottom = ctx.px(22)
    private val expandedStart = ctx.px(4)
    private val collapsedGap = ctx.px(8)
    private val targetScale = SettingsUi.title / SettingsUi.expandedTitle

    private val titleView = TextView(ctx).apply {
        textSize = SettingsUi.expandedTitle
        useSettingsFont(400)
        setTextColor(accent)
        isAccessibilityHeading = true
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        pivotX = 0f
        pivotY = 0f
        isClickable = false
        isFocusable = false
        translationZ = 4f
    }
    private val spacer = View(ctx).apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val bar = LinearLayout(ctx).apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = ctx.px(SettingsUi.header)
        setBackgroundColor(palette.settingsBackground())
        translationZ = 2f
        addView(this@SettingsScaffold.left)
        addView(View(ctx), LinearLayout.LayoutParams(0, 1, 1f))
        addView(this@SettingsScaffold.right)
    }
    private val stage = FrameLayout(ctx).apply {
        clipChildren = false
        clipToPadding = false
    }

    private var collapseRange = ctx.px(64)
    private var touching = false
    private var snapAnimator: ValueAnimator? = null
    private var updateTransform: () -> Unit = {}
    private val idleSnap = Runnable {
        if (!touching) settleScroll()
    }

    fun title(name: String) {
        titleView.text = name
        titleView.post {
            recomputeMetrics()
            updateTransform()
        }
    }

    fun sync() {
        recomputeMetrics()
        updateTransform()
    }

    fun resetScroll() {
        cancelSnap()
        scroll.scrollTo(0,0)
    }

    /** Scroll distance where the title finishes collapsing into the top bar. */
    fun collapseDistance(): Int = collapseRange

    private fun cancelSnap() {
        scroll.removeCallbacks(idleSnap)
        snapAnimator?.cancel()
        snapAnimator = null
    }

    private fun recomputeMetrics() {
        val textHeight = titleView.height.takeIf { it > 0 } ?: run {
            val fm = titleView.paint.fontMetricsInt
            (fm.bottom - fm.top).coerceAtLeast(ctx.px(32))
        }
        val barHeight = bar.height.takeIf { it > 0 } ?: ctx.px(SettingsUi.header)
        val totalSpacer = expandedTop + textHeight + expandedBottom
        if (spacer.layoutParams?.height != totalSpacer) {
            spacer.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, totalSpacer)
        }
        val expandedY = (barHeight + expandedTop).toFloat()
        val collapsedY = (barHeight - textHeight * targetScale) / 2f
        collapseRange = (expandedY - collapsedY).roundToInt().coerceAtLeast(ctx.px(1))
        val stageWidth = stage.width
        if (stageWidth > 0) {
            val collapsedX = if (left.visibility == View.GONE || left.width == 0) {
                expandedStart.toFloat()
            } else {
                (left.right + collapsedGap).toFloat()
            }
            val rightReserve = if (right.visibility == View.GONE || right.width == 0) 0 else right.width + collapsedGap
            val maxCollapsed = (stageWidth - collapsedX - rightReserve).coerceAtLeast(ctx.px(64).toFloat())
            val maxUnscaled = (maxCollapsed / targetScale).roundToInt()
            if (titleView.maxWidth != maxUnscaled) titleView.maxWidth = maxUnscaled
        }
    }

    private fun settleScroll() {
        if (bar.visibility != View.VISIBLE || !scroll.isAttachedToWindow) return
        val contentChild = scroll.getChildAt(0) ?: return
        val maxScroll = (contentChild.height - scroll.height).coerceAtLeast(0)
        if (maxScroll <= 0) return
        val range = minOf(collapseRange, maxScroll)
        val current = scroll.scrollY.coerceIn(0, maxScroll)
        if (current <= 0 || current >= range) return
        val target = if (range < collapseRange / 2) 0 else if (current < range / 2) 0 else range
        if (target == current) return
        if (ctx.motionStyle() == "Off") {
            scroll.scrollTo(0, target)
            return
        }
        snapAnimator?.cancel()
        snapAnimator = ValueAnimator.ofInt(current, target).apply {
            duration = Ui.change
            interpolator = Ui.ease
            addUpdateListener { anim ->
                if (scroll.isAttachedToWindow) scroll.scrollTo(0, anim.animatedValue as Int)
                else anim.cancel()
            }
            start()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun installSnap() {
        scroll.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    touching = true
                    cancelSnap()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    touching = false
                    scroll.removeCallbacks(idleSnap)
                    scroll.postDelayed(idleSnap, 110L)
                }
            }
            false
        }
    }

    init {
        val background = palette.settingsBackground()
        val fade = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(background, background and 0x00FFFFFF)
        ).apply { setSize(1, ctx.px(14)) }
        scroll.foreground = fade
        scroll.foregroundGravity = Gravity.TOP or Gravity.FILL_HORIZONTAL

        content.addView(spacer, 0, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ctx.px(92)))
        stage.addView(
            scroll,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT).apply {
                topMargin = ctx.px(SettingsUi.header)
            }
        )
        stage.addView(
            bar,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP)
        )
        stage.addView(
            titleView,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START)
        )
        pane.addView(stage, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        pinned?.apply {
            setBackgroundColor(background)
            translationZ = 1f
        }

        val update: () -> Unit = {
            val y = scroll.scrollY
            val barHeight = bar.height.takeIf { it > 0 } ?: ctx.px(SettingsUi.header)
            val textHeight = titleView.height.takeIf { it > 0 } ?: ctx.px(40)
            val range = collapseRange.coerceAtLeast(1)
            val progress = (y.toFloat() / range).coerceIn(0f, 1f)

            val scale = 1f + (targetScale - 1f) * progress
            val expandedY = (barHeight + expandedTop).toFloat()
            val collapsedY = (barHeight - textHeight * targetScale) / 2f
            val collapsedX = if (left.visibility == View.GONE || left.width == 0) {
                expandedStart.toFloat()
            } else {
                (left.right + collapsedGap).toFloat()
            }

            titleView.scaleX = scale
            titleView.scaleY = scale
            titleView.translationX = expandedStart + (collapsedX - expandedStart) * progress
            titleView.translationY = expandedY + (collapsedY - expandedY) * progress

            val fadeProgress = ((progress - 0.55f) / 0.45f).coerceIn(0f, 1f)
            fade.alpha = (fadeProgress * 255).toInt()
            if (pinned != null) pinned.translationY = (y - pinned.top).coerceAtLeast(0).toFloat()
        }
        updateTransform = update

        scroll.setOnScrollChangeListener { _, _, _, _, _ ->
            update()
            if (!touching && snapAnimator?.isRunning != true && scroll.isAttachedToWindow && scroll.height > 0) {
                scroll.removeCallbacks(idleSnap)
                scroll.postDelayed(idleSnap, 110L)
            }
        }
        stage.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            recomputeMetrics()
            val barHeight = bar.height.takeIf { it > 0 } ?: ctx.px(SettingsUi.header)
            val lp = scroll.layoutParams as FrameLayout.LayoutParams
            if (lp.topMargin != barHeight) {
                lp.topMargin = barHeight
                scroll.layoutParams = lp
            }
            update()
        }
        titleView.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            recomputeMetrics()
            update()
        }
        stage.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) = cancelSnap()
        })
        installSnap()
        update()
    }
}
