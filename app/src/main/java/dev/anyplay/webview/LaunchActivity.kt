package dev.anyplay.webview

import dev.anyplay.webview.player.PlayerLaunch
import android.Manifest
import android.app.Activity
import android.view.View
import android.view.Gravity
import android.graphics.drawable.GradientDrawable
import android.content.ComponentName
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PersistableBundle
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import dev.anyplay.webview.controller.ControllerService

open class LaunchActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private var service: ControllerService.LocalBinder? = null
    private var bound = false
    private lateinit var connectionsPage: ConnectionsPage
    private lateinit var library: VideoLibrary
    private var code = ""
    private var codeScope = dev.anyplay.webview.auth.PlayerClients.SCOPE_FULL
    private var codeExpires = 0L
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            service = binder as ControllerService.LocalBinder
            refresh()
        }
        override fun onServiceDisconnected(name: ComponentName) { service = null; refresh() }
    }
    private val refreshTask = object : Runnable {
        override fun run() { refresh(); handler.postDelayed(this, 500) }
    }

    private lateinit var palette: Appearance
    private lateinit var screen: android.widget.FrameLayout
    private val windowBg = android.graphics.drawable.ColorDrawable()
    private var appliedLightBars: Boolean? = null
    private var splash: LaunchSplash? = null
    private var transition: android.animation.Animator? = null
    private var deferredTabsHydrate: (() -> Unit)? = null
    private lateinit var settings: PreferencesPage
    private var selectedPage = 0

    /** Clips incoming theme content to an expanding circle on frame 0 (no RenderNodeAnimator flash). */
    private class RevealFrameLayout(context: android.content.Context) : android.widget.FrameLayout(context) {
        private val clipPath = android.graphics.Path()
        var revealActive = false
            private set
        var revealRadius = 0f
            private set
        private var cx = 0f
        private var cy = 0f

        fun setReveal(centerX: Float, centerY: Float, radius: Float) {
            cx = centerX
            cy = centerY
            revealRadius = radius
            revealActive = true
            clipPath.reset()
            clipPath.addCircle(cx, cy, radius, android.graphics.Path.Direction.CW)
            invalidate()
        }

        fun clearReveal() {
            if (!revealActive) return
            revealActive = false
            revealRadius = 0f
            clipPath.reset()
            invalidate()
        }

        override fun dispatchDraw(canvas: android.graphics.Canvas) {
            if (!revealActive) {
                super.dispatchDraw(canvas)
                return
            }
            if (revealRadius <= 0f) return
            val save = canvas.save()
            canvas.clipPath(clipPath)
            super.dispatchDraw(canvas)
            canvas.restoreToCount(save)
        }
    }

    private class RetainedState(val library: VideoLibrary.Snapshot?)

    override fun onRetainNonConfigurationInstance(): Any? =
        RetainedState(if (::library.isInitialized) library.snapshot() else null)

    internal var trialOwner=java.util.UUID.randomUUID().toString()
        private set

    internal fun tryTheme(draft:ThemePalette,light:Boolean,editor:Bundle) {
        if(ThemeTrial.current!=null) return
        getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            .hideSoftInputFromWindow(screen.windowToken,0)
        ThemeTrial.begin(ThemeTrial.Session(draft,light,editor,trialOwner))
        rebuild(true,Bundle().apply { putInt("page",0) })
    }

    internal fun returnFromTrial(editor:Bundle?) {
        if(editor==null) applyAppearance(true)
        else rebuild(true,Bundle(editor).apply {
            putInt("page",2)
            putString("preference","Appearance")
        })
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("trialOwner",trialOwner)
        if (::settings.isInitialized) settings.savePosition(outState)
        if (::settings.isInitialized) outState.putString("preference",settings.page)
        outState.putInt("page",selectedPage)
        if (::library.isInitialized) outState.putBoolean("sortSheet",library.optionsOpen)
        super.onSaveInstanceState(outState)
    }

    override fun onCreate(state: Bundle?) {
        trialOwner=state?.getString("trialOwner") ?: trialOwner
        if(state==null && this !is ShortsDestination && intent.action==Intent.ACTION_MAIN) ThemeTrial.end()
        palette = Appearance(this)
        if (palette.light) setTheme(android.R.style.Theme_Material_Light_NoActionBar)
        super.onCreate(state)
        // Only open an empty remote surface. Media and commands require signed HTTP.
        if (intent.action == "dev.anyplay.webview.PLAYER") {
            startForegroundService(Intent(this, ControllerService::class.java))
            if (dev.anyplay.webview.player.PlayerActivity.bridge.alive()) {
                startActivity(Intent(this, dev.anyplay.webview.player.PlayerActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
            } else {
                PlayerLaunch.open(this)
            }
            finish()
            return
        }
        screen = android.widget.FrameLayout(this)
        setContentView(screen)
        val retained = (lastNonConfigurationInstance as? RetainedState)?.library
        val initialHost = if (this is ShortsDestination && intent.getBooleanExtra("settings",false) && state == null) {
            buildScreen(Bundle().apply { putInt("page",2); putString("preference","Shorts") }, retained = retained)
        } else buildScreen(state, retained = retained)
        if (state != null) {
            // Apply saved scroll position synchronously before frame 0 after rotation.
            initialHost.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
                override fun onLayoutChange(v: View, l: Int, t: Int, r: Int, b: Int, ol: Int, ot: Int, or: Int, ob: Int) {
                    v.removeOnLayoutChangeListener(this)
                    if (selectedPage == 2) settings.applyPendingScroll()
                }
            })
        }
        val coldStart = state == null &&
            this !is ShortsDestination &&
            intent.action != "dev.anyplay.webview.CONNECTIONS" &&
            ThemeTrial.current == null
        if (coldStart) {
            val overlay = LaunchSplash(this, palette, initialHost) {
                splash = null
            }
            splash = overlay
            screen.addView(overlay, android.widget.FrameLayout.LayoutParams(-1, -1))
        }
        if (this is ShortsDestination && (state == null || retained == null)) intent.getStringExtra("folder")?.let {
            library.showShortFolder(it,intent.getStringExtra("clip"))
        }
        refresh()
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        // Launch intents do not consume extras, credentials, scripts or provider IDs.
    }

    // Keep the same window and render the new palette over the old screen.
    private fun applyAppearance(theme: Boolean) {
        val saved = Bundle().apply {
            putString("preference",settings.page)
            putInt("page",selectedPage)
            settings.savePosition(this)
        }
        rebuild(theme,saved,inherit=true)
    }

    private fun applySystemBarAppearance(light: Boolean) {
        if (appliedLightBars == light) return
        appliedLightBars = light
        if (Build.VERSION.SDK_INT >= 30) {
            val flag = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (light) flag else 0, flag)
        } else {
            @Suppress("DEPRECATION")
            val base = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = if (light) {
                base or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            } else {
                base
            }
        }
    }

    private fun applyBarColors(statusBg: Int, light: Boolean) {
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
        }
        applySystemBarAppearance(light)
        if (windowBg.color != statusBg) {
            windowBg.color = statusBg
        }
        if (window.decorView.background !== windowBg) {
            window.setBackgroundDrawable(windowBg)
        }
        if (Build.VERSION.SDK_INT < 35) {
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            @Suppress("DEPRECATION")
            window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS or WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION)
            if (Build.VERSION.SDK_INT >= 29) {
                @Suppress("DEPRECATION")
                window.isStatusBarContrastEnforced = false
                window.isNavigationBarContrastEnforced = false
            }
            @Suppress("DEPRECATION")
            if (window.statusBarColor != android.graphics.Color.TRANSPARENT) window.statusBarColor = android.graphics.Color.TRANSPARENT
            @Suppress("DEPRECATION")
            if (window.navigationBarColor != android.graphics.Color.TRANSPARENT) window.navigationBarColor = android.graphics.Color.TRANSPARENT
        }
    }

    private fun applyWindowColors(target: Appearance, rail: Boolean) {
        val bg = target.color(R.color.app_background)
        if (::screen.isInitialized) screen.setBackgroundColor(bg)
        applyBarColors(bg, target.light)
    }

    private fun rebuild(theme:Boolean,saved:Bundle,inherit:Boolean=false) {
        splash?.dispose()
        splash = null
        transition?.end()
        val old = screen.getChildAt(0)
        val oldReveal = old as? RevealFrameLayout
        val previous = library
        val oldPalette = palette
        val rail = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val nextPalette = Appearance(this)
        val newBg = nextPalette.color(R.color.app_background)
        // Telegram-style reveal:
        // - Dark -> Light: keep old Dark layer on top and shrink its circle back into the top-right corner.
        // - Light -> Dark (or same polarity): expand the new layer outward from the top-right corner.
        val animate = motionStyle() != "Off" && screen.isLaidOut
        val shrinkOld = theme && animate && !oldPalette.light && nextPalette.light && oldReveal != null
        // Defer rebuilding hidden Videos & Connections tabs until after the reveal ends so frame 0 starts immediately.
        val deferHiddenTabs = animate && saved.getInt("page") == 2 && ::library.isInitialized
        palette = nextPalette
        setTheme(if (nextPalette.light) android.R.style.Theme_Material_Light_NoActionBar else R.style.Companion)
        val incoming = buildScreen(
            saved,
            applyWindow = false,
            prepareReveal = theme && animate && !shrinkOld,
            insertAtBottom = shrinkOld,
            deferHiddenTabs = deferHiddenTabs,
            previousLibrary = if (deferHiddenTabs) previous else null,
            inheritLibrary = inherit,
        )
        if (!deferHiddenTabs) {
            if (inherit) library.inheritLibrary(previous)
            previous.dispose()
            refresh()
        }
        if (!animate) {
            incoming.clearReveal()
            oldReveal?.clearReveal()
            applyWindowColors(nextPalette, rail)
            if (selectedPage == 2) settings.applyPendingScroll()
            screen.removeView(old)
            return
        }
        old.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        if (!theme) incoming.alpha = 0f
        if (shrinkOld) {
            incoming.alpha = 1f
            screen.setBackgroundColor(newBg)
        }
        incoming.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
            override fun onLayoutChange(v: View,l: Int,t: Int,r: Int,b: Int,ol: Int,ot: Int,or: Int,ob: Int) {
                v.removeOnLayoutChangeListener(this)
                if (v.parent !== screen) return
                // Snap scroll position synchronously BEFORE frame 0 of the reveal so it never jumps to top.
                if (selectedPage == 2) settings.applyPendingScroll()
                val animation = if (theme) {
                    val cx = v.width.toFloat()
                    val cy = 0f
                    val radius = kotlin.math.hypot(v.width.toDouble(), v.height.toDouble()).toFloat()
                    if (shrinkOld && oldReveal != null) {
                        oldReveal.setReveal(cx, cy, radius)
                        android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
                            addUpdateListener { anim ->
                                val e = anim.animatedValue as Float
                                oldReveal.setReveal(cx, cy, radius * (1f - e))
                                if (e >= 0.62f) applySystemBarAppearance(nextPalette.light)
                            }
                        }
                    } else {
                        incoming.alpha = 1f
                        incoming.setReveal(cx, cy, 0f)
                        android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
                            addUpdateListener { anim ->
                                val e = anim.animatedValue as Float
                                incoming.setReveal(cx, cy, radius * e)
                                if (e >= 0.25f) applySystemBarAppearance(nextPalette.light)
                            }
                        }
                    }
                } else android.animation.ObjectAnimator.ofFloat(v, View.ALPHA, 0f, 1f)
                transition = animation
                animation.duration = if (theme) 340L else Ui.change
                animation.interpolator = android.view.animation.PathInterpolator(.22f, 0f, .18f, 1f)
                var finished = false
                animation.addListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        if (finished) return
                        finished = true
                        oldReveal?.clearReveal()
                        incoming.clearReveal()
                        incoming.alpha = 1f
                        applyWindowColors(nextPalette, rail)
                        screen.removeView(old)
                        transition = null
                        if (!isDestroyed && !isFinishing) {
                            deferredTabsHydrate?.invoke()
                        }
                    }
                })
                animation.start()
            }
        })
    }

    private fun buildScreen(
        state: Bundle?,
        applyWindow: Boolean = true,
        prepareReveal: Boolean = false,
        retained: VideoLibrary.Snapshot? = null,
        insertAtBottom: Boolean = false,
        deferHiddenTabs: Boolean = false,
        previousLibrary: VideoLibrary? = null,
        inheritLibrary: Boolean = false,
    ): RevealFrameLayout {
        val spacing = px(Ui.gutter)
        fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
        val dark = palette.color(R.color.app_background)
        val rail = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        if (rail && window.attributes.layoutInDisplayCutoutMode != WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        val root = LinearLayout(this).apply {
            orientation = if (rail) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            setBackgroundColor(dark)
            // Keep edge-to-edge on all supported APIs so theme circular reveals sweep across
            // the status bar, cutout/notch, and navigation bar in one unbroken wave.
            setOnApplyWindowInsetsListener { view, insets ->
                if (Build.VERSION.SDK_INT >= 30) {
                    val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout())
                    val ime = insets.getInsets(android.view.WindowInsets.Type.ime())
                    view.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
                } else {
                    @Suppress("DEPRECATION")
                    view.setPadding(
                        insets.systemWindowInsetLeft,
                        insets.systemWindowInsetTop,
                        insets.systemWindowInsetRight,
                        insets.systemWindowInsetBottom,
                    )
                }
                insets
            }
        }
        if (applyWindow) applyWindowColors(palette, rail)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(spacing,0,spacing,spacing)
        }
        fun heading(label: String) = layout.addView(TextView(this).apply {
            text = label
            textSize = Ui.title; typeface = largeHeaderFace
            minHeight = dp(Ui.header)
            gravity = Gravity.CENTER_VERTICAL
            setTextColor(palette.color(R.color.text_bright))
            setPadding(dp(4),dp(8),dp(4),dp(8))
        })
        fun tile(label: String, parent: LinearLayout = layout, action: () -> Unit): Button = Button(this).apply {
            text = label
            isAllCaps = false
            minHeight = dp(56)
            textSize = Ui.body
            gravity = android.view.Gravity.START or android.view.Gravity.CENTER_VERTICAL
            setPadding(spacing,dp(12),spacing,dp(12))
            setTextColor(palette.color(R.color.text_primary))
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(Ui.cardRadius).toFloat()
                setColor(palette.color(R.color.card_surface))
            }
            setOnClickListener { action() }
            parent.addView(this, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        }
        val screenPalette = palette
        fun createLibrary() = VideoLibrary(this, screenPalette) {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                type = "video/*"
                addCategory(Intent.CATEGORY_OPENABLE)
                if (getSharedPreferences("library", 0).getBoolean("pickerAtRoot", false)) {
                    putExtra(
                        android.provider.DocumentsContract.EXTRA_INITIAL_URI,
                        android.provider.DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:"),
                    )
                }
            }, 32)
        }
        fun createConnections() = ConnectionsPage(
            host = this,
            palette = screenPalette,
            onStart = { startAndBind() },
            onStop = {
                service?.stop()
                unbind()
                code = ""
                refresh()
            },
            onOpenPlayer = {
                startAndBind()
                PlayerLaunch.open(this)
            },
            onOpenNetworkStream = {
                openStream()
            },
            onReleaseControl = {
                service?.releaseControl()
                refresh()
            },
            onStartPairing = { scope ->
                try {
                    code = service?.pairingCode(scope).orEmpty()
                    codeScope = scope
                    codeExpires = android.os.SystemClock.elapsedRealtime() + 120000
                } catch (_: Exception) {
                    Toast.makeText(this, R.string.pairing_unavailable, Toast.LENGTH_SHORT).show()
                }
                refresh()
                if (code.isNotEmpty()) connectionsPage.openPairingCodeDialog()
            },
            onCopyCode = { value ->
                if (service?.active() == true && service?.pairing() == true
                    && android.os.SystemClock.elapsedRealtime() < codeExpires && value.matches(Regex("[0-9]{12}"))) {
                    val clip = ClipData.newPlainText(getString(R.string.pairing_code), value)
                    clip.description.extras = PersistableBundle().apply {
                        putBoolean("android.content.extra.IS_SENSITIVE", true)
                    }
                    getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
                    if (Build.VERSION.SDK_INT < 33) Toast.makeText(this, R.string.code_copied, Toast.LENGTH_SHORT).show()
                }
            },
            onCancelPairing = {
                service?.cancelPairing()
                code = ""
                refresh()
            },
            onRevokeClient = { client ->
                val activeService = service
                if (activeService != null) activeService.remove(client.id)
                else if (!ControllerService.revokeStoredClient(this, client.id)) {
                    Toast.makeText(this, R.string.revoke_failed, Toast.LENGTH_LONG).show()
                }
                if (client.id == "anyplay") code = ""
                refresh()
            },
            onToggleAutoStart = { enabled ->
                getSharedPreferences("library", 0).edit().putBoolean("auto_start_server", enabled).apply()
                if (enabled) startAndBind()
                refresh()
            },
        )
        var returnPage = 0
        lateinit var goHome: () -> Unit
        settings = PreferencesPage(this, screenPalette, state?.getString("preference"), ::applyAppearance) { goHome() }
        if (state != null) settings.restorePosition(state)
        val dock = HomeDock(this, screenPalette, rail)
        val nav = dock.nav
        val tabs = dock.tabs
        val pages = android.widget.ViewFlipper(this)
        fun wireLibrary(target: VideoLibrary) {
            target.onIndexed = {
                settings.indexed()
                splash?.markReady()
            }
            target.onSelecting = { active ->
                if (!rail) {
                    nav.visibility = if (active) View.GONE else View.VISIBLE
                    if (!active) nav.revealControls(fromBottom = true)
                }
            }
            settings.folderChoices = target::folderChoices
            settings.refreshSources = target::refresh
        }
        if (deferHiddenTabs) {
            pages.addView(View(this))
            pages.addView(View(this))
            pages.addView(settings)
            var hydrated = false
            deferredTabsHydrate = {
                if (!hydrated) {
                    hydrated = true
                    deferredTabsHydrate = null
                    val nextLib = createLibrary()
                    val nextConn = createConnections()
                    if (inheritLibrary && previousLibrary != null) nextLib.inheritLibrary(previousLibrary)
                    previousLibrary?.dispose()
                    library = nextLib
                    connectionsPage = nextConn
                    wireLibrary(nextLib)
                    pages.removeViewAt(0)
                    pages.addView(nextLib, 0)
                    pages.removeViewAt(1)
                    pages.addView(nextConn, 1)
                    refresh()
                }
            }
        } else {
            deferredTabsHydrate = null
            library = createLibrary()
            if (retained != null) library.restoreSnapshot(retained)
            connectionsPage = createConnections()
            wireLibrary(library)
            pages.addView(library)
            pages.addView(connectionsPage)
            pages.addView(settings)
        }
        dock.mount(root, pages, ThemeTrial.bar(this))
        settings.onLibraryChange = dock::syncShorts
        fun select(index: Int) {
            if (index != 2 && deferredTabsHydrate != null) deferredTabsHydrate?.invoke()
            if (index != 0) library.dismissPlayMenu()
            if (index == 1) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            if (index != 0 && library.selecting) library.clearSelection()
            val previous = selectedPage
            if (index == 2 && previous in 0..1) returnPage = previous
            selectedPage = index
            val child = if (index == 3) 0 else index

            val outgoing = if (previous != index && previous != 1 && pages.isLaidOut)
                pages.currentView?.outgoingPage() else null
            pages.displayedChild = child
            if (previous != index && pages.isLaidOut) {
                pages.getChildAt(child).enterPage(nav.indexOfChild(tabs[index]) > nav.indexOfChild(tabs[previous]),outgoing)
            }
            if (index != 1) window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            dock.select(index)
            if (index != 0 || previous == 3) {
                getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                    .hideSoftInputFromWindow(root.windowToken,0)
                if (index == 1) {
                    if (autoStartServer()) startAndBind() else bindIfRunning()
                    refresh()
                }
            }
            if (child == 0) library.refresh()
        }
        tabs.forEachIndexed { index, tab -> tab.setOnClickListener { if (index != 3) select(index) else if (this is ShortsDestination) finish() else library.openShorts() } }
        goHome = { select(returnPage) }
        val visibleBounds = android.graphics.Rect()
        val layoutListener = android.view.ViewTreeObserver.OnGlobalLayoutListener {
            val typing = if (Build.VERSION.SDK_INT >= 30) {
                root.rootWindowInsets?.isVisible(android.view.WindowInsets.Type.ime()) == true
            } else {
                root.getWindowVisibleDisplayFrame(visibleBounds)
                root.rootView.height - visibleBounds.bottom > dp(120)
            }
            val hideNav = (selectedPage==2 && settings.hideDock) || (selectedPage == 0 && library.searching) || (!rail && (typing || library.selecting))
            nav.visibility = if (hideNav) View.GONE else View.VISIBLE
            library.keyboardVisible(typing)
        }
        root.viewTreeObserver.addOnGlobalLayoutListener(layoutListener)
        root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) {
                v.viewTreeObserver.removeOnGlobalLayoutListener(layoutListener)
            }
        })
        val host = RevealFrameLayout(this).apply {
            if (prepareReveal) setReveal(0f, 0f, 0f)
            addView(root, android.widget.FrameLayout.LayoutParams(-1, -1))
        }
        if (insertAtBottom) screen.addView(host, 0, android.widget.FrameLayout.LayoutParams(-1, -1))
        else screen.addView(host, android.widget.FrameLayout.LayoutParams(-1, -1))
        root.requestApplyInsets()
        if (state?.getBoolean("sortSheet") == true) library.post { if (!isDestroyed && !isFinishing) library.options() }
        select(state?.getInt("page") ?: if (intent.action == "dev.anyplay.webview.CONNECTIONS") 1 else 0)
        return host
    }

    @Deprecated("Legacy activity back handling")
    override fun onBackPressed() {
        if (selectedPage == 1 && ::connectionsPage.isInitialized && connectionsPage.up()) return
        if (selectedPage == 2 && settings.up()) return
        if (::library.isInitialized && library.isShown && library.up()) return
        super.onBackPressed()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == LibrarySources.REQUEST && resultCode == RESULT_OK)
            data?.data?.let { settings.sourceAdded(it) }
        if (requestCode in 95..97) library.files.result(requestCode,resultCode == RESULT_OK,data?.data)
        if ((requestCode == FONT_REQUEST || requestCode == SIDECAR_REQUEST) && resultCode == RESULT_OK)
            data?.data?.let { settings.subtitleFile(requestCode,it) }
        if (resultCode == RESULT_OK) dev.anyplay.webview.player.MpvFolder.values().firstOrNull { it.request==requestCode }?.let { folder ->
            data?.data?.let { settings.linkFolder(folder,it) }
        }
        if (requestCode == 83 && resultCode == RESULT_OK) settings.editorClosed()
        if (requestCode == 82 && resultCode == RESULT_OK) data?.data?.let { settings.importMpvFile(it) }
        if (requestCode == 32 && resultCode == RESULT_OK) data?.data?.let {
            if ((data?.flags ?: 0) and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION != 0) {
                runCatching { contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            }
            library.openLocal(it)
        }
    }

    private fun autoStartServer(): Boolean =
        getSharedPreferences("library", 0).getBoolean("auto_start_server", false)

    private fun bindIfRunning() {
        if (bound) return
        try {
            bound = bindService(Intent(this, ControllerService::class.java), connection, 0)
        } catch (_: Exception) {}
    }

    private fun startAndBind() {
        if (bound && service?.active() == true) { return }
        unbind()
        try {
            startForegroundService(Intent(this, ControllerService::class.java))
            bound = bindService(Intent(this, ControllerService::class.java), connection, 0)
        } catch (_: Exception) { Toast.makeText(this, R.string.start_failed, Toast.LENGTH_SHORT).show() }
    }

    private fun refresh() {
        if (!::connectionsPage.isInitialized) return
        val now = android.os.SystemClock.elapsedRealtime()
        val active = service?.active() == true
        if (code.isNotEmpty() && (!active || service?.pairing() != true || now >= codeExpires)) code = ""
        val secondsLeft = if (code.isNotEmpty()) ((codeExpires - now) / 1000L).toInt().coerceAtLeast(0) else 0
        connectionsPage.render(
            ConnectionsState(
                running = active,
                statusText = ControllerService.lastStatus,
                ownerSummary = if (active) service?.activeOwnerSummary() else null,
                activePlayerOwnerId = if (active) service?.activePlayerOwnerId() else null,
                activeWebOwnerId = if (active) service?.activeWebOwnerId() else null,
                pairingCode = code,
                pairingScope = if (active) service?.pairingScope() ?: codeScope else codeScope,
                pairingSecondsLeft = secondsLeft,
                clients = service?.allClients() ?: ControllerService.loadStoredClients(this),
                autoStartServer = autoStartServer(),
            )
        )
    }

    private fun unbind() {
        if (bound) { unbindService(connection); bound = false }
        service = null
    }
    override fun onStart() {
        super.onStart()
        if (!isFinishing) {
            if (autoStartServer()) startAndBind() else bindIfRunning()
            handler.post(refreshTask)
        }
    }
    override fun onStop() {
        if (::library.isInitialized) library.cancelOpen()
        handler.removeCallbacks(refreshTask)
        unbind()
        super.onStop()
    }
    override fun onResume() {
        super.onResume()
        ThemeTrial.pending?.let { ThemeTrial.respond(this,it); return }
        if (::library.isInitialized) {
            library.refresh()
            settings.onLibraryChange()
        }
    }
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(requestCode,permissions,results)
        if (requestCode == 71 && ::library.isInitialized) library.refresh()
    }
    override fun onDestroy() {
        if(isFinishing && ThemeTrial.current?.owner==trialOwner) ThemeTrial.end()
        splash?.dispose()
        splash = null
        deferredTabsHydrate = null
        transition?.end()
        if (::library.isInitialized) library.dispose()
        unbind()
        super.onDestroy()
    }
}

/** Private entry into the main UI. Back restores the live Short and its decoder. */
class ShortsDestination : LaunchActivity()
