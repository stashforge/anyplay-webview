package dev.anyplay.webview

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.text.TextUtils
import android.view.*
import android.widget.*
import android.widget.LinearLayout.LayoutParams
import kotlin.math.abs

/** Shared dock. The handle, heading and optional footer stay outside the scrolling body. */
internal open class AnyplayBottomSheet(private val owner: Activity, title: String, subtitle: String = "", artworkHeader: Boolean = false) :
    Dialog(owner,android.R.style.Theme_Material_NoActionBar) {
    private val colors = menuAppearance(owner)
    private fun dp(n: Int) = owner.px(n)
    private val root = FrameLayout(owner)
    private val scrim = View(owner)
    private val scroll = ScrollView(owner)
    val body = LinearLayout(owner)
    val header = LinearLayout(owner)
    private val panel = object : LinearLayout(owner) {
        private val radius = owner.px(28).toFloat()
        init {
            orientation = VERTICAL
            isClickable = true
            val stroke = if (colors.light) 0x14000000 else (colors.color(R.color.accent) and 0x00FFFFFF) or 0x18000000
            val sheet = owner.sheetShape(colors.panelColor(),0,stroke).apply {
                cornerRadii = floatArrayOf(radius,radius,radius,radius,0f,0f,0f,0f)
            }
            background = object : android.graphics.drawable.InsetDrawable(sheet, -owner.px(1), 0, -owner.px(1), -owner.px(2)) {
                override fun getPadding(padding: android.graphics.Rect): Boolean {
                    padding.set(0, 0, 0, 0)
                    return false
                }
            }
        }
        override fun onMeasure(widthMeasureSpec: Int,heightMeasureSpec: Int) {
            val w = minOf(MeasureSpec.getSize(widthMeasureSpec),owner.px(640))
            val h = (MeasureSpec.getSize(heightMeasureSpec)*.9f).toInt()
            super.onMeasure(MeasureSpec.makeMeasureSpec(w,MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(h,MeasureSpec.AT_MOST))
        }
    }
    private val motion = BottomSheetMotion(panel) { scrim.alpha = .58f*it }
    private val closing get() = motion.closing
    val showingOptions get() = isShowing && !closing

    @Suppress("DEPRECATION")
    private fun configureWindow() {
        val win = requireNotNull(window)
        win.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        win.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        win.setWindowAnimations(0)
        win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        win.navigationBarColor = Color.TRANSPARENT
        win.statusBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= 29) win.isNavigationBarContrastEnforced = false
        if (Build.VERSION.SDK_INT >= 30) {
            win.setDecorFitsSystemWindows(false)
            if (colors.light) win.insetsController?.setSystemBarsAppearance(
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS)
        } else {
            win.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                (if (colors.light) View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0)
        }
        root.setOnApplyWindowInsetsListener { view,insets ->
            val cut = insets.displayCutout
            if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                val ime = insets.getInsets(WindowInsets.Type.ime()).bottom
                view.setPadding(bars.left,bars.top,bars.right,ime)
                padBottom(if (ime > 0) 0 else bars.bottom)
            } else {
                val bottom = insets.systemWindowInsetBottom
                val ime = if (bottom > insets.stableInsetBottom) bottom else 0
                view.setPadding(maxOf(insets.systemWindowInsetLeft,cut?.safeInsetLeft ?: 0),
                    insets.systemWindowInsetTop,maxOf(insets.systemWindowInsetRight,cut?.safeInsetRight ?: 0),ime)
                padBottom(if (ime > 0) 0 else bottom)
            }
            insets
        }
    }

    private fun padBottom(inset: Int) = panel.setPadding(dp(20),dp(10),dp(20),dp(16)+inset)

    init {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        setContentView(root)
        configureWindow()
        window!!.setLayout(-1,-1)
        root.addView(scrim.apply {
            setBackgroundColor(Color.BLACK)
            alpha = 0f
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            setOnClickListener { closeSheet() }
        })
        padBottom(0)
        panel.addView(View(owner).apply {
            background = owner.sheetShape(colors.color(R.color.text_primary),4)
            alpha = .4f
        },LayoutParams(dp(36),dp(4)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        header.gravity = Gravity.CENTER_VERTICAL
        header.minimumHeight = dp(48)
        val labels = LinearLayout(owner).apply { orientation = LinearLayout.VERTICAL }
        labels.addView(SheetTitle(owner,title).apply {
            if (artworkHeader) textSize = 18f
            setTextColor(colors.color(R.color.text_primary))
        })
        if (subtitle.isNotBlank()) labels.addView(TextView(owner).apply {
            text = subtitle
            textSize = if (artworkHeader) 13f else Ui.secondary
            includeFontPadding = false
            setTextColor(colors.color(R.color.text_secondary))
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.MIDDLE
        },LayoutParams(-1,-2).apply { topMargin = dp(4) })
        header.addView(labels,LayoutParams(0,-2,1f))
        panel.addView(header,LayoutParams(-1,-2).apply { topMargin = dp(10) })
        body.orientation = LinearLayout.VERTICAL
        scroll.isVerticalScrollBarEnabled = false
        scroll.addView(body)
        panel.addView(scroll,LayoutParams(-1,-2,1f).apply { topMargin = dp(16) })
        root.addView(panel,FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
    }

    fun footer(view: View) {
        panel.addView(view,LayoutParams(-1,-2).apply { topMargin = dp(12) })
    }

    override fun onStart() {
        super.onStart()
        motion.open()
    }
    fun closeSheet(after: () -> Unit = {}) = motion.close {
        dismiss()
        if (!owner.isFinishing && !owner.isDestroyed) after()
    }
    override fun dismiss() {
        motion.stop()
        velocity?.recycle()
        velocity = null
        super.dismiss()
    }

    override fun cancel() = closeSheet()

    private val slop = ViewConfiguration.get(owner).scaledTouchSlop
    private var startY = 0f
    private var startX = 0f
    private var dragging = false
    private var velocity: VelocityTracker? = null
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (closing) return true
        val y = event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                velocity?.recycle()
                velocity = null
                dragging = false
                val origin = IntArray(2)
                root.getLocationInWindow(origin)
                val localX = event.x-origin[0]
                val localY = y-origin[1]
                if (localY in panel.y..(panel.y+panel.height) && localX in panel.x..(panel.x+panel.width) &&
                    (localY < panel.y+scroll.top || !scroll.canScrollVertically(-1))) {
                    startY = y
                    startX = event.x
                    velocity = VelocityTracker.obtain()
                }
            }
            MotionEvent.ACTION_MOVE -> if (!dragging && velocity != null) {
                val dy = y-startY
                if (dy < -slop || abs(event.x-startX) > maxOf(slop.toFloat(),dy)) {
                    velocity?.recycle()
                    velocity = null
                } else if (dy > slop) {
                    dragging = true
                    val cancel = MotionEvent.obtain(event)
                    cancel.action = MotionEvent.ACTION_CANCEL
                    super.dispatchTouchEvent(cancel)
                    cancel.recycle()
                    startY = y-panel.translationY
                }
            }
        }
        velocity?.addMovement(event)
        if (dragging) {
            motion.drag(y-startY)
        }
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            velocity?.computeCurrentVelocity(1000)
            val speed = velocity?.yVelocity ?: 0f
            velocity?.recycle()
            velocity = null
            if (dragging) {
                dragging = false
                if (event.actionMasked == MotionEvent.ACTION_UP && (speed > dp(900) ||
                    (panel.translationY > panel.height*.32f && speed > -dp(900)))) closeSheet()
                else motion.settle()
                return true
            }
        }
        return dragging || super.dispatchTouchEvent(event)
    }
}
