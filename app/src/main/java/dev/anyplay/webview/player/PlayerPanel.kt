package dev.anyplay.webview.player

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.*
import android.widget.*
import dev.anyplay.webview.AnyplaySwitch
import dev.anyplay.webview.BottomSheetMotion
import dev.anyplay.webview.Ui
import dev.anyplay.webview.motionStyle
import dev.anyplay.webview.px
import kotlin.math.abs

/** One live content tree for both docks, including the queue's ListView. */
internal open class PlayerPanel(private val host: Activity, title: String, wideRows: Boolean,
                                surface: Int, ink: Int) : Dialog(host,android.R.style.Theme_Material_NoActionBar) {
    fun dp(value: Int) = host.px(value)
    private val inset = if (wideRows) 0 else dp(Ui.inset)
    private val panel = LinearLayout(host).apply {
        orientation = LinearLayout.VERTICAL
        isClickable = true
        isFocusableInTouchMode = true
    }
    private val handle = View(host).apply {
        background = GradientDrawable().apply { cornerRadius = dp(4).toFloat(); setColor(ink) }
        alpha = .4f
    }
    val pinned = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
    var onDock: ((Int,Int,Boolean) -> Unit)? = null
    var onClosing: ((Long) -> Unit)? = null
    var onDrag: ((Float) -> Unit)? = null
    var onSettle: (() -> Unit)? = null
    var onClosed: (() -> Unit)? = null
    val rows = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
    val scroll = dev.anyplay.webview.SettingsScroll(host).apply { isVerticalScrollBarEnabled = false; addView(rows) }
    private var side = false
    private val scrim: View = View(host).apply {
        setBackgroundColor(Color.BLACK)
        alpha = 0f
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        setOnClickListener { cancel() }
    }
    private val motion: BottomSheetMotion = BottomSheetMotion(panel,{ side }) { scrim.alpha = (if (side) .06f else .12f)*it }
    protected val heading = TextView(host)
    val header = LinearLayout(host).apply { gravity = Gravity.CENTER_VERTICAL }
    val previewArea = PlaybackTouchLayer(host).apply { visibility = View.GONE }
    private var headerTarget: View? = null

    protected fun extendHeaderTarget(button: View?) {
        headerTarget = button
        panel.touchDelegate = null
        button?.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateHeaderTarget() }
    }

    private fun updateHeaderTarget() {
        val button = headerTarget ?: return
        val bounds = android.graphics.Rect()
        button.getDrawingRect(bounds)
        panel.offsetDescendantRectToMyCoords(button, bounds)
        bounds.inset(-((dp(Ui.touch) - bounds.width()) / 2).coerceAtLeast(0),
            -((dp(Ui.touch) - bounds.height()) / 2).coerceAtLeast(0))
        panel.touchDelegate = android.view.TouchDelegate(bounds, button)
    }

    fun editing(active: Boolean) {
        previewArea.animate().cancel()
        if (active) {
            previewArea.alpha = 0f
            previewArea.visibility = View.VISIBLE
            val ms = if (context.motionStyle() == "Off") 0L else Ui.page
            if (ms <= 0L) previewArea.alpha = 1f
            else previewArea.animate().alpha(1f).setStartDelay(ms / 3).setDuration((ms * 2 / 3).coerceAtLeast(100L))
                .setInterpolator(Ui.ease).start()
        } else {
            val ms = if (context.motionStyle() == "Off") 0L else 120L
            if (ms <= 0L || previewArea.visibility != View.VISIBLE) {
                previewArea.visibility = View.GONE
            } else {
                previewArea.animate().alpha(0f).setDuration(ms).setInterpolator(Ui.ease)
                    .withEndAction { previewArea.visibility = View.GONE }.start()
            }
        }
        scrim.setBackgroundColor(if (active) Color.TRANSPARENT else Color.BLACK)
    }
    private val root = object : FrameLayout(host) {
        private var configured = false
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val w = MeasureSpec.getSize(widthMeasureSpec)
            val h = MeasureSpec.getSize(heightMeasureSpec)
            setMeasuredDimension(w,h)
            scrim.measure(widthMeasureSpec,heightMeasureSpec)
            val landscape = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
            if (!configured || side != landscape) {
                if (configured && !motion.closing) {
                    motion.drag(0f)
                    resetDrag()
                }
                configured = true
                side = landscape
                handle.visibility = if (side) GONE else VISIBLE
                val r = dp(28).toFloat()
                val rim = 0x18FFFFFF
                val sheet = GradientDrawable().apply {
                    setColor(surface)
                    if (side) alpha = 242 // Keep controls opaque over a 95% surface.
                    else {
                        setStroke(dp(1), rim)
                        cornerRadii = floatArrayOf(r,r,r,r,0f,0f,0f,0f)
                    }
                }
                val (il, it, ir, ib) = if (side) listOf(0, -dp(2), -dp(2), -dp(2)) else listOf(-dp(1), 0, -dp(1), -dp(2))
                panel.background = object : android.graphics.drawable.InsetDrawable(sheet, il, it, ir, ib) {
                    override fun getPadding(padding: Rect): Boolean {
                        padding.set(0, 0, 0, 0)
                        return false
                    }
                }
                (panel.layoutParams as LayoutParams).gravity = if (side) Gravity.END else Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            }
            val width = if (side) (w*.45f).toInt().coerceIn(dp(320),dp(460)).coerceAtMost(w) else minOf(w,dp(640))
            val available = (h-paddingBottom).coerceAtLeast(0)
            val maxPortrait = minOf(available,(h*(if (onDock==null) .9f else .66f)).toInt())
            val minPortrait = minOf(maxPortrait,maxOf(dp(312),(h*.39f).toInt()))
            panel.minimumHeight = if (side) 0 else minPortrait
            panel.measure(MeasureSpec.makeMeasureSpec(width,MeasureSpec.EXACTLY),
                if (side) MeasureSpec.makeMeasureSpec(available,MeasureSpec.EXACTLY)
                else MeasureSpec.makeMeasureSpec(maxPortrait,MeasureSpec.AT_MOST))
            previewArea.measure(MeasureSpec.makeMeasureSpec(if (side) w-panel.measuredWidth else w,MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(if (side) available else (available-panel.measuredHeight).coerceAtLeast(0),MeasureSpec.EXACTLY))
        }
    }

    init {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        root.addView(scrim)
        root.addView(previewArea)
        root.addView(panel)
        panel.addView(handle,LinearLayout.LayoutParams(dp(36),dp(4)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(12)
        })
        header.addView(heading.apply {
            text = title
            textSize = 17f
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            setTextColor(ink)
            alpha = 0.92f
            val extra = dp(Ui.inset)-inset
            setPadding(extra, dp(2), extra, dp(6))
            isAccessibilityHeading = true
        },LinearLayout.LayoutParams(0,-2,1f))
        panel.addView(header)
        panel.addView(pinned)
        panel.addOnLayoutChangeListener { view,_,_,_,_,_,_,_,_ ->
            updateHeaderTarget()
            onDock?.invoke(if (side) view.width else 0,if (side) 0 else view.height,view.layoutDirection==View.LAYOUT_DIRECTION_RTL)
        }
        panel.addView(scroll,LinearLayout.LayoutParams(-1,-2,1f))
        setContentView(root)
        configureWindow()
    }

    @Suppress("DEPRECATION")
    private fun configureWindow() {
        val win = requireNotNull(window)
        win.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        win.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        win.setLayout(-1,-1)
        win.setWindowAnimations(0)
        win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        win.attributes = win.attributes.apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        win.playerFullscreen()
        root.setOnApplyWindowInsetsListener { _, insets ->
            val cut = insets.displayCutout
            val landscape = host.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
            val ime = if (Build.VERSION.SDK_INT >= 30) insets.getInsets(WindowInsets.Type.ime()).bottom
                else if (insets.systemWindowInsetBottom > insets.stableInsetBottom) insets.systemWindowInsetBottom else 0
            root.setPadding(0,0,0,ime)
            val bottom = if (Build.VERSION.SDK_INT >= 29) insets.mandatorySystemGestureInsets.bottom else 0
            panel.setPadding(inset + if (landscape) 0 else cut?.safeInsetLeft ?: 0,
                if (landscape) dp(12)+(cut?.safeInsetTop ?: 0) else dp(10),
                inset+(cut?.safeInsetRight ?: 0),dp(12)+maxOf(bottom,cut?.safeInsetBottom ?: 0))
            insets
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) window?.playerFullscreen()
    }

    override fun onStart() { super.onStart(); motion.open() }
    override fun cancel() {
        val duration = if (context.motionStyle() == "Off") 0L else 200L
        previewArea.animate().cancel()
        if (previewArea.visibility == View.VISIBLE) {
            if (duration <= 0L) previewArea.visibility = View.GONE
            else previewArea.animate().alpha(0f).setDuration((duration * 0.6f).toLong().coerceAtLeast(80L)).start()
        }
        onClosing?.invoke(duration)
        motion.close { dismiss() }
    }
    override fun dismiss() {
        resetDrag()
        motion.stop()
        super.dismiss()
        onClosed?.invoke()
        onClosed = null
    }

    private var startX = 0f
    private var startY = 0f
    private var dragging = false
    private var tracker: VelocityTracker? = null
    private val slop = ViewConfiguration.get(host).scaledTouchSlop
    private fun resetDrag() {
        tracker?.recycle()
        tracker = null
        dragging = false
    }
    private fun blocked(view: View, x: Int, y: Int): Boolean {
        if (!view.getGlobalVisibleRect(bounds) || !bounds.contains(x,y)) return false
        if (view is SeekBar || view is EditText || view is AnyplaySwitch) return true
        if (!side && view.canScrollVertically(-1)) return true
        return view is ViewGroup && (0 until view.childCount).any { blocked(view.getChildAt(it),x,y) }
    }
    private val bounds = Rect()
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (motion.closing) return true
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN) {
            resetDrag()
            startX = event.x
            startY = event.y
            if (startX in panel.x..panel.x+panel.width && startY in panel.y..panel.y+panel.height &&
                !blocked(panel,startX.toInt(),startY.toInt())) tracker = VelocityTracker.obtain()
        }
        val velocity = tracker ?: return super.dispatchTouchEvent(event)
        velocity.addMovement(event)
        val distance = if (side) event.x-startX else event.y-startY
        val cross = if (side) event.y-startY else event.x-startX
        if (action == MotionEvent.ACTION_MOVE && !dragging) {
            if (distance < -slop || abs(cross) > maxOf(slop.toFloat(),distance)) resetDrag()
            else if (distance > slop) {
                dragging = true
                val cancel = MotionEvent.obtain(event)
                cancel.action = MotionEvent.ACTION_CANCEL
                super.dispatchTouchEvent(cancel)
                cancel.recycle()
            }
        }
        val end = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL
        if (!dragging) {
            if (end || event.pointerCount > 1) resetDrag()
            return super.dispatchTouchEvent(event)
        }
        val dragged = (distance-slop).coerceAtLeast(0f)
        motion.drag(distance-slop)
        val extent = if (side) panel.width else panel.height
        if (extent > 0) {
            val fraction = (dragged / extent).coerceIn(0f, 1f)
            if (previewArea.visibility == View.VISIBLE) {
                previewArea.animate().cancel()
                previewArea.alpha = (1f - fraction * 2f).coerceIn(0f, 1f)
            }
            onDrag?.invoke(fraction)
        }
        if (end) {
            velocity.computeCurrentVelocity(1000)
            val speed = if (side) velocity.xVelocity else velocity.yVelocity
            resetDrag()
            if (action == MotionEvent.ACTION_UP &&
                dismissPanel(distance-slop,if (side) panel.width else panel.height,speed,dp(900))) cancel()
            else {
                if (previewArea.visibility == View.VISIBLE) {
                    previewArea.animate().alpha(1f).setDuration(180L).setInterpolator(Ui.ease).start()
                }
                motion.settle()
                onSettle?.invoke()
            }
        }
        return true
    }
}

@Suppress("DEPRECATION")
internal fun Window.playerFullscreen() {
    if (Build.VERSION.SDK_INT >= 30) {
        this.setDecorFitsSystemWindows(false)
        this.insetsController?.apply {
            systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsets.Type.systemBars())
        }
    } else {
        this.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
    }
}
