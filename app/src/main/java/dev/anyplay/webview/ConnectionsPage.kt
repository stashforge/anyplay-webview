package dev.anyplay.webview

import android.app.Activity
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import dev.anyplay.webview.auth.PairedClient
import dev.anyplay.webview.auth.PlayerClients

internal data class ConnectionsState(
    val running: Boolean = false,
    val statusText: String = "Stopped",
    val ownerSummary: String? = null,
    val activePlayerOwnerId: String? = null,
    val activeWebOwnerId: String? = null,
    val pairingCode: String = "",
    val pairingScope: String = PlayerClients.SCOPE_FULL,
    val pairingSecondsLeft: Int = 0,
    val clients: List<PairedClient> = emptyList(),
    val autoStartServer: Boolean = false,
)

/** Unified Connections tab and dedicated Pairing & clients screen sharing SettingsScaffold/SettingsGroup. */
internal class ConnectionsPage(
    private val host: Activity,
    private val palette: Appearance,
    private val onStart: () -> Unit,
    private val onStop: () -> Unit,
    private val onOpenPlayer: () -> Unit,
    private val onOpenNetworkStream: () -> Unit = {},
    private val onReleaseControl: () -> Unit,
    private val onStartPairing: (scope: String) -> Unit,
    private val onCopyCode: (code: String) -> Unit,
    private val onCancelPairing: () -> Unit,
    private val onRevokeClient: (PairedClient) -> Unit,
    private val onToggleAutoStart: (Boolean) -> Unit = {},
) : LinearLayout(host) {

    private fun dp(n: Int) = host.px(n)
    private val ink = palette.color(R.color.text_primary)
    private val muted = palette.settingsMuted()
    private val accent = palette.color(R.color.accent)
    private val danger = if (palette.light) 0xffb83243.toInt() else 0xffef5350.toInt()

    private val mainPane = LinearLayout(host).apply { orientation = VERTICAL }
    private val clientsPane = LinearLayout(host).apply { orientation = VERTICAL }
    private val mainBody = LinearLayout(host).apply { orientation = VERTICAL }
    private val clientsBody = LinearLayout(host).apply { orientation = VERTICAL }
    private val mainRows = LinearLayout(host).apply { orientation = VERTICAL }
    private val clientsRows = LinearLayout(host).apply { orientation = VERTICAL }
    private val mainScroll = ScrollView(host).apply {
        isVerticalScrollBarEnabled = false
        clipToPadding = false
        addView(mainBody, LayoutParams(-1, -2))
    }
    private val clientsScroll = ScrollView(host).apply {
        isVerticalScrollBarEnabled = false
        clipToPadding = false
        addView(clientsBody, LayoutParams(-1, -2))
    }
    private val mainHeader: SettingsScaffold
    private val clientsHeader: SettingsScaffold
    private val flipper = android.widget.ViewFlipper(host)
    private var showingClients = false
    private var lastState: ConnectionsState? = null
    private var lastSignature = ""
    private var codeDialog: LibrarySheet? = null
    private var codeValueView: TextView? = null
    private var codeCopyButton: TextView? = null
    private var codeShown = ""
    private val statusDot: View
    private val statusLabel: TextView
    private val statusAction: TextView
    private val statusGroup: SettingsGroup
    private val releaseRow: LinearLayout
    private val autoStartSwitch: AnyplaySwitch
    private val pairingRow:LinearLayout
    private var ignoringAutoStart = false

    private fun spacer() = View(host).apply {
        layoutParams = LayoutParams(dp(48), dp(48))
        visibility = INVISIBLE
    }

    private fun backButton(click: () -> Unit) = ImageButton(host).apply {
        setImageResource(R.drawable.pref_back)
        contentDescription = "Back"
        setColorFilter(ink)
        background = android.graphics.drawable.InsetDrawable(box(palette.settingsControl(), 24), dp(5))
        pressFeedback(24, inset = dp(5))
        setOnClickListener { click() }
        layoutParams = LayoutParams(dp(48), dp(48))
    }

    private fun box(color: Int, radius: Int) = GradientDrawable().apply {
        cornerRadius = dp(radius).toFloat()
        setColor(color)
    }

    init {
        orientation = VERTICAL
        setBackgroundColor(palette.settingsBackground())
        setPadding(dp(16), 0, dp(16), 0)
        mainHeader = SettingsScaffold(mainPane, palette, spacer().apply { visibility = GONE }, spacer(), mainScroll, mainBody)
        mainRows.setPadding(0, 0, 0, dp(24))
        mainBody.addView(mainRows, LayoutParams(-1, -2))
        mainHeader.title("Connections")
        val networkGroup = SettingsGroup(mainRows, palette, "Network")
        networkGroup.entry(
            "Open network stream",
            icon = R.drawable.ic_material_play_arrow,
            detail = "Play HTTP/HTTPS, HLS, or DASH URL",
        ) {
            onOpenNetworkStream()
        }
        statusGroup = SettingsGroup(mainRows, palette, "Companion")
        statusDot = View(host)
        statusLabel = TextView(host).apply {
            textSize = SettingsUi.body
            useSettingsFont(400)
            setTextColor(ink)
            setLineSpacing(dp(2).toFloat(), 1f)
        }
        statusAction = actionPill(host.getString(R.string.start), filled = true) {
            if (lastState?.running == true) onStop() else onStart()
        }
        statusGroup.addView(LinearLayout(host).apply {
            isBaselineAligned = false
            gravity = Gravity.CENTER_VERTICAL
            setPaddingRelative(dp(Ui.gutter), dp(12), dp(12), dp(12))
            addView(android.widget.FrameLayout(host).apply {
                addView(statusDot, android.widget.FrameLayout.LayoutParams(dp(10), dp(10), Gravity.CENTER))
            }, LayoutParams(dp(SettingsUi.icon), dp(SettingsUi.icon)).apply { marginEnd = dp(14) })
            addView(statusLabel, LayoutParams(0, -2, 1f))
            addView(statusAction)
        })
        releaseRow = statusGroup.entry(
            "Release control",
            icon = R.drawable.ms_close,
            detail = "Free the active lock for another client",
            arrow = false,
        ) {
            onReleaseControl()
        }.apply { visibility = GONE }
        statusGroup.entry(
            "Open remote player",
            icon = R.drawable.ic_material_play_arrow,
            detail = "Launch playback surface on this device",
        ) {
            onOpenPlayer()
        }
        autoStartSwitch = statusGroup.option(
            "Auto-start server",
            "Start local server whenever the app opens",
            checked = false,
            icon = R.drawable.ic_refresh,
        ) { enabled ->
            if (!ignoringAutoStart) onToggleAutoStart(enabled)
        }
        pairingRow = statusGroup.entry(
            "Pairing & clients",
            value = "None",
            icon = R.drawable.ic_tab_link,
            detail = "Pair a client, view scopes, or revoke access",
        ) {
            showClients(true)
        }
        clientsHeader = SettingsScaffold(clientsPane, palette, backButton { showClients(false) }, spacer(), clientsScroll, clientsBody)
        clientsRows.setPadding(0, 0, 0, dp(24))
        clientsBody.addView(clientsRows, LayoutParams(-1, -2))
        clientsHeader.title("Pairing & clients")
        flipper.addView(mainPane)
        flipper.addView(clientsPane)
        addView(flipper, LayoutParams(-1, 0, 1f))
    }

    val isSubpageOpen get() = showingClients

    fun up(): Boolean {
        if (!showingClients) return false
        showClients(false)
        return true
    }

    fun showClients(open: Boolean) {
        if (showingClients == open) return
        val outgoing = if (flipper.isLaidOut) flipper.currentView?.outgoingPage() else null
        showingClients = open
        flipper.displayedChild = if (open) 1 else 0
        if (flipper.isLaidOut) flipper.getChildAt(flipper.displayedChild).enterPage(open, outgoing)
        if (open) clientsHeader.resetScroll() else mainHeader.resetScroll()
        lastState?.let { renderClients(it) }
    }

    fun showPairingModePicker() {
        val options = listOf(
            Triple(PlayerClients.SCOPE_FULL, "WebView + player", "Full"),
            Triple(PlayerClients.SCOPE_WEBVIEW, "WebView only", "No player"),
            Triple(PlayerClients.SCOPE_PLAYER, "Player only", "No WebView"),
        )
        val dialog = libraryDialog(host, "Pair new client", "Choose what this client can access")
        options.forEach { (scope, label, hint) ->
            dialog.choiceRow(label, selected = false, trailing = hint) { onStartPairing(scope) }
        }
        dialog.cancelAction()
        dialog.show()
    }

    fun openPairingCodeDialog() {
        val state = lastState ?: return
        if (state.pairingCode.isEmpty() || !state.running) return
        showPairingCodeDialog(state)
    }

    fun showPairingCodeDialog(state: ConnectionsState) {
        if (codeDialog?.isShowing == true) {
            codeDialog?.updateSubtitle("Expires in ${state.pairingSecondsLeft}s")
            codeValueView?.text = formatCode(state.pairingCode)
            codeShown = state.pairingCode
            return
        }
        codeShown = state.pairingCode
        val dialog = libraryDialog(host, PlayerClients.scopeLabel(state.pairingScope), "Expires in ${state.pairingSecondsLeft}s")
        val valueView = TextView(host).apply {
            text = formatCode(state.pairingCode)
            textSize = 26f
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER
            setTextColor(ink)
            setPadding(dp(DialogMetrics.padH), dp(12), dp(DialogMetrics.padH), dp(20))
        }
        dialog.content(valueView)
        val copyButton = dialog.actions(
            title = host.getString(R.string.copy_code),
            onCancel = {
                codeDialog = null
                onCancelPairing()
                dialog.closeSheet()
            },
            onPrimary = {
                val active = codeShown
                if (active.isNotEmpty()) {
                    onCopyCode(active)
                    codeCopyButton?.let { btn ->
                        btn.text = host.getString(R.string.pairing_copied)
                        btn.postDelayed({ if (codeDialog?.isShowing == true) btn.text = host.getString(R.string.copy_code) }, 1400L)
                    }
                }
            },
        ).apply { id = R.id.copy_code }
        dialog.onDismiss {
            if (codeDialog === dialog) {
                codeDialog = null
                codeValueView = null
                codeCopyButton = null
            }
        }
        codeDialog = dialog
        codeValueView = valueView
        codeCopyButton = copyButton
        dialog.show()
    }

    private fun actionPill(textLabel: String, filled: Boolean = false, tintColor: Int = accent, click: () -> Unit) = TextView(host).apply {
        text = textLabel
        textSize = 14f
        useSettingsFont(500)
        gravity = Gravity.CENTER
        minHeight = dp(38)
        val hPad = dp(if (filled) 16 else 10)
        setPadding(hPad, dp(8), hPad, dp(8))
        setTextColor(if (filled) palette.color(R.color.on_accent) else tintColor)
        background = if (filled) box(tintColor, 100) else null
        pressFeedback(100)
        setOnClickListener { click() }
    }

    private fun formatCode(raw: String): String =
        if (raw.length == 12) "${raw.substring(0, 4)}  ${raw.substring(4, 8)}  ${raw.substring(8, 12)}" else raw

    fun render(state: ConnectionsState) {
        lastState = state
        val sig = buildString {
            append(state.running).append('|').append(state.statusText).append('|')
            append(state.ownerSummary).append('|').append(state.pairingCode).append('|')
            append(state.pairingScope).append('|').append(state.pairingSecondsLeft).append('|')
            append(state.activePlayerOwnerId).append('|').append(state.activeWebOwnerId).append('|')
            append(state.autoStartServer).append('|')
            state.clients.forEach { append(it.id).append(':').append(it.name).append(':').append(it.scope).append(';') }
        }
        if (sig == lastSignature) return
        lastSignature = sig
        val activeDialog = codeDialog
        if (activeDialog?.isShowing == true) {
            if (state.pairingCode.isEmpty() || !state.running) {
                activeDialog.dismiss()
                codeDialog = null
            } else {
                codeShown = state.pairingCode
                activeDialog.updateSubtitle("Expires in ${state.pairingSecondsLeft}s")
                codeValueView?.text = formatCode(state.pairingCode)
            }
        }
        renderMain(state)
        renderClients(state)
    }

    private fun renderMain(state: ConnectionsState) {
        statusDot.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (state.running) accent else muted)
        }
        val subtitle = state.ownerSummary ?: if (state.running) "127.0.0.1:18765" else "Tap Start to listen locally"
        statusLabel.text = statusGroup.label(if (state.running) "Running" else "Stopped", subtitle)
        val stopFilled = !state.running
        statusAction.text = host.getString(if (state.running) R.string.pairing_stop else R.string.start)
        statusAction.setTextColor(if (stopFilled) palette.color(R.color.on_accent) else accent)
        statusAction.background = if (stopFilled) box(accent, 100) else null
        val hPad = dp(if (stopFilled) 16 else 10)
        statusAction.setPadding(hPad, dp(8), hPad, dp(8))
        releaseRow.visibility = if (state.ownerSummary != null) VISIBLE else GONE
        if (autoStartSwitch.isChecked != state.autoStartServer) {
            ignoringAutoStart = true
            autoStartSwitch.isChecked = state.autoStartServer
            ignoringAutoStart = false
        }
        val count = state.clients.size
        val hasActiveCode = state.pairingCode.isNotEmpty() && state.running
        val detail = if (hasActiveCode) "Pairing code active · ${state.pairingSecondsLeft}s"
            else "Pair a client, view scopes, or revoke access"
        statusGroup.updateEntry(pairingRow,"Pairing & clients",detail,if (count == 0) "None" else "$count paired")
    }

    private fun renderClients(state: ConnectionsState) {
        clientsRows.removeAllViews()
        val pairing = SettingsGroup(clientsRows, palette, "Pairing")
        val hasActiveCode = state.pairingCode.isNotEmpty() && state.running
        val pairRow = pairing.entry(
            "Pair new client",
            value = if (hasActiveCode) "${state.pairingSecondsLeft}s" else "",
            icon = R.drawable.ic_tab_link,
            detail = when {
                hasActiveCode -> "${PlayerClients.scopeLabel(state.pairingScope)} code active · tap to view"
                state.running -> "Choose WebView, player, or both"
                else -> "Start the server first"
            },
        ) {
            if (hasActiveCode) showPairingCodeDialog(state)
            else if (state.running) showPairingModePicker()
        }
        pairRow.isEnabled = state.running
        pairRow.alpha = if (state.running) 1f else 0.5f

        if (state.clients.isEmpty()) {
            clientsRows.addView(EmptyState(host, palette, R.drawable.ic_tab_link).apply {
                show(R.drawable.ic_tab_link, "No paired clients", "Start the server, then pair Anyplay CLI or another app")
            }, LayoutParams(-1, dp(240)))
            return
        }
        val group = SettingsGroup(clientsRows, palette, host.getString(R.string.paired_clients))
        for (client in state.clients) {
            val active = client.id == state.activePlayerOwnerId || client.id == state.activeWebOwnerId
            val statusPart = when {
                client.id == state.activePlayerOwnerId -> " · Controlling player"
                client.id == state.activeWebOwnerId -> " · Using WebView"
                else -> ""
            }
            group.addView(LinearLayout(host).apply {
                isBaselineAligned = false
                gravity = Gravity.CENTER_VERTICAL
                setPaddingRelative(dp(Ui.gutter), dp(12), dp(12), dp(12))
                addView(TextView(host).apply {
                    text = group.label(client.name, "${PlayerClients.scopeLabel(client.scope)}$statusPart · ${client.id.take(8)}")
                    textSize = SettingsUi.body
                    useSettingsFont(if (active) 500 else 400)
                    setTextColor(ink)
                    setLineSpacing(dp(2).toFloat(), 1f)
                }, LayoutParams(0, -2, 1f))
                addView(actionPill(host.getString(R.string.revoke), filled = false, tintColor = danger) {
                    libraryDialog(host, "Revoke ${client.name}?", "This removes ${PlayerClients.scopeLabel(client.scope).lowercase()} access for ${client.name}.").apply {
                        confirm(host.getString(R.string.revoke), danger = true) {
                            onRevokeClient(client)
                            true
                        }
                    }.show()
                })
            })
        }
    }
}
