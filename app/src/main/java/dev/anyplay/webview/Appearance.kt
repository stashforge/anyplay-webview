package dev.anyplay.webview

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface

internal const val COMPACT_TITLE_SP = Ui.compact
internal val compactTitleFace = Typeface.create(Typeface.DEFAULT, 500, false)
internal val largeHeaderFace = Typeface.create(Typeface.DEFAULT, 550, false)

private val cachedSettingsFonts = HashMap<Int, Typeface>()

/** Cached Google Sans Flex (SIL OFL 1.1) typeface for Settings screens. */
internal fun Context.settingsTypeface(weight: Int = 400): Typeface {
    val bucket = (weight / 100).coerceIn(4, 7) * 100
    cachedSettingsFonts[bucket]?.let { return it }
    val face = runCatching {
        val base = resources.getFont(R.font.google_sans_flex)
        Typeface.create(base, bucket, false)
    }.getOrElse {
        Typeface.create(Typeface.DEFAULT, bucket, false)
    }
    cachedSettingsFonts[bucket] = face
    return face
}

internal fun android.widget.TextView.useSettingsFont(weight: Int = 400) {
    typeface = context.settingsTypeface(weight)
}

internal class Appearance(private val context: Context, player: Boolean = false,
                          preview: ThemePalette? = null, previewLight: Boolean? = null) {
    private val draft = preview ?: ThemeTrial.current?.palette
    private val prefs = context.getSharedPreferences("appearance", Context.MODE_PRIVATE)
    val modes = listOf("Dark","Light","System")
    private val storedMode = prefs.getString("mode","Dark")
    val mode = storedMode?.takeIf { it in modes } ?: "Dark"
    val amoled = prefs.getBoolean("amoled",storedMode=="AMOLED black")
    val light = !player && (previewLight ?: ThemeTrial.current?.light ?: (mode == "Light" || (mode == "System" &&
        context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_NO)))
    val black = amoled && !light && (!player || mode!="Light")
    val badgeShapes = listOf("Squircle","Circle")
    val badgeShape = prefs.getString("badgeShape","Circle")?.takeIf { it in badgeShapes } ?: "Circle"

    private fun dynamicColor(resId: Int, fallback: Int): Int =
        if (android.os.Build.VERSION.SDK_INT >= 31) runCatching { context.getColor(resId) }.getOrDefault(fallback)
        else fallback

    val themePresets by lazy { loadPresets() }

    private fun loadPresets():List<ThemePalette> = listOf(
        ThemePalette(
            id = "Default", label = "Default",
            darkBg = 0xFF17171B.toInt(), darkCard = 0xFF101013.toInt(), darkSearch = 0xFF212026.toInt(), darkControl = 0xFF25242B.toInt(),
            lightBg = 0xFFF5F5F6.toInt(), lightCard = 0xFFFFFFFF.toInt(), lightSearch = 0xFFE8E8EC.toInt(), lightControl = 0xFFE5E5E7.toInt(),
            accent = context.getColor(R.color.accent), secondaryDot = 0xFFC8B6FF.toInt()
        ),
        ThemePalette(
            id = "Dynamic", label = "Dynamic",
            darkBg = dynamicColor(android.R.color.system_neutral1_900, 0xFF18171C.toInt()),
            darkCard = 0xFF121214.toInt(),
            darkSearch = dynamicColor(android.R.color.system_neutral2_800, 0xFF222129.toInt()),
            darkControl = dynamicColor(android.R.color.system_neutral2_700, 0xFF282633.toInt()),
            lightBg = dynamicColor(android.R.color.system_neutral1_50, 0xFFF6F4FA.toInt()),
            lightCard = 0xFFFFFFFF.toInt(),
            lightSearch = dynamicColor(android.R.color.system_neutral2_100, 0xFFECE9F2.toInt()),
            lightControl = dynamicColor(android.R.color.system_neutral2_200, 0xFFE5E1ED.toInt()),
            accent = dynamicColor(android.R.color.system_accent1_200, 0xFFB8A9DC.toInt()),
            secondaryDot = dynamicColor(android.R.color.system_accent3_200, 0xFFE7B8C5.toInt())
        ),
        ThemePalette(
            id = "Catppuccin", label = "Catppuccin",
            darkBg = 0xFF1E1E2E.toInt(), darkCard = 0xFF141420.toInt(), darkSearch = 0xFF29293D.toInt(), darkControl = 0xFF313244.toInt(),
            lightBg = 0xFFEFF1F5.toInt(), lightCard = 0xFFFFFFFF.toInt(), lightSearch = 0xFFE3E6EE.toInt(), lightControl = 0xFFCCD0DA.toInt(),
            accent = 0xFFCBA6F7.toInt(), secondaryDot = 0xFF94E2D5.toInt()
        ),
        ThemePalette(
            id = "Cloud", label = "Cloud",
            darkBg = 0xFF1B1714.toInt(), darkCard = 0xFF12100E.toInt(), darkSearch = 0xFF28221E.toInt(), darkControl = 0xFF302924.toInt(),
            lightBg = 0xFFF8F4F0.toInt(), lightCard = 0xFFFFFFFF.toInt(), lightSearch = 0xFFEEE8E2.toInt(), lightControl = 0xFFE4DDD5.toInt(),
            accent = 0xFFE9A87C.toInt(), secondaryDot = 0xFFF5C675.toInt()
        ),
        ThemePalette(
            id = "Nord", label = "Nord",
            darkBg = 0xFF212630.toInt(), darkCard = 0xFF171B22.toInt(), darkSearch = 0xFF2A313E.toInt(), darkControl = 0xFF323A4A.toInt(),
            lightBg = 0xFFECEFF4.toInt(), lightCard = 0xFFFFFFFF.toInt(), lightSearch = 0xFFE2E6EE.toInt(), lightControl = 0xFFD8DEE9.toInt(),
            accent = 0xFF88C0D0.toInt(), secondaryDot = 0xFFA3BE8C.toInt()
        ),
        ThemePalette(
            id = "Rose Pine", label = "Rose Pine",
            darkBg = 0xFF191724.toInt(), darkCard = 0xFF12101A.toInt(), darkSearch = 0xFF242134.toInt(), darkControl = 0xFF2A273F.toInt(),
            lightBg = 0xFFFAF4ED.toInt(), lightCard = 0xFFFFFFFF.toInt(), lightSearch = 0xFFF2E9E1.toInt(), lightControl = 0xFFEAE0D6.toInt(),
            accent = 0xFFEBBCBA.toInt(), secondaryDot = 0xFF9CCFD8.toInt()
        ),
        ThemePalette(
            id = "Monochrome", label = "Mono",
            darkBg = 0xFF161618.toInt(), darkCard = 0xFF0E0E10.toInt(), darkSearch = 0xFF212124.toInt(), darkControl = 0xFF2A2A2E.toInt(),
            lightBg = 0xFFF5F5F6.toInt(), lightCard = 0xFFFFFFFF.toInt(), lightSearch = 0xFFE7E7EA.toInt(), lightControl = 0xFFDDDDE1.toInt(),
            accent = 0xFFE4E4E4.toInt(), secondaryDot = 0xFFA0A0A8.toInt()
        ),
    ) + CustomThemes(context).list()

    val themePreset by lazy {
        prefs.getString("theme","Default")?.takeIf { id -> themePresets.any { it.id==id } } ?: "Default"
    }
    val activeTheme = draft ?: themePresets.first { it.id == themePreset }

    val accents = linkedMapOf(
        "Sage" to R.color.accent, "Lavender" to R.color.lavender, "Amber" to R.color.amber,
        "Coral" to R.color.coral, "Blue" to R.color.blue, "Monochrome" to R.color.monochrome
    )
    val accentChoices by lazy {
        linkedMapOf("Theme" to activeTheme.accent).apply {
            accents.forEach { (name, resource) ->
                val value = context.getColor(resource)
                if (value != activeTheme.accent) put(name,value)
            }
        }
    }
    val hasAccentOverride = draft == null && prefs.contains("accent")
    val choice = prefs.getString("accent","Sage") ?: "Sage"
    val custom = prefs.getInt("custom",context.getColor(R.color.accent))
    val raw = if (hasAccentOverride) accents[choice]?.let(context::getColor) ?: custom else activeTheme.accent
    private val effective = if(black) activeTheme.copy(darkBg=Color.BLACK,darkCard=0xff111113.toInt(),
        darkSearch=0xff1c1c1f.toInt(),darkControl=0xff1c1c1f.toInt(),
        darkStyle=ModeStyle(panel=0xff141416.toInt())) else activeTheme
    private val accent = effective.readableAccent(light,raw)
    private val primary = effective.style(light).primary?.let { ThemeContrast.readable(effective,light,it) }
    private val secondary = effective.style(light).secondary?.let { ThemeContrast.readable(effective,light,it) }
    fun surface(role:Role) = effective.value(light,role)

    private fun tint(alpha: Int) = (accent and 0xffffff) or (alpha shl 24)
    fun color(id: Int): Int = when (id) {
        R.color.accent, R.color.player_accent, R.color.player_play_button,
        R.color.player_selected_text, R.color.floating_surface -> accent
        R.color.on_accent, R.color.player_on_accent -> ThemeContrast.onColor(accent)
        R.color.navigation_selected, R.color.option_selected, R.color.player_selection -> tint(40)
        R.color.track_active -> tint(108)
        R.color.app_background, R.color.navigation_surface -> settingsBackground()
        R.color.library_surface, R.color.card_surface -> settingsCard()
        R.color.search_surface -> settingsSearch()
        R.color.option_surface, R.color.order_surface, R.color.player_feedback -> settingsControl()
        R.color.dialog_surface, R.color.player_menu -> panelColor()
        R.color.folder_icon -> blendColor(settingsControl(),color(R.color.text_secondary),.4f)
        R.color.player_panel -> (settingsControl() and 0xffffff) or (context.getColor(id) and -0x1000000)
        R.color.player_option_text -> color(R.color.text_primary)
        R.color.text_bright, R.color.text_primary -> primary ?: context.getColor(if(light) R.color.light_text else id)
        R.color.text_secondary, R.color.navigation_muted, R.color.text_status,
        R.color.text_badge, R.color.toolbar_icon -> secondary ?: context.getColor(if(light) R.color.light_secondary else id)
        R.color.track_inactive -> context.getColor(if(light) R.color.light_track else id)
        else -> context.getColor(id)
    }

    fun chooseTheme(value: String) {
        require(value in modes)
        prefs.edit().putString("mode",value).putBoolean("amoled",amoled).apply()
    }

    fun chooseThemePreset(id: String) {
        require(themePresets.any { it.id == id })
        prefs.edit().putString("theme",id).remove("accent").apply()
    }

    fun chooseBadgeShape(shape: String) {
        require(shape in badgeShapes)
        prefs.edit().putString("badgeShape",shape).apply()
    }

    fun chooseAmoled(enabled: Boolean) {
        prefs.edit().putBoolean("amoled",enabled).putString("mode",mode).apply()
    }

    fun chooseAccent(name: String, rgb: Int? = null) {
        if (name == "Theme") {
            prefs.edit().remove("accent").apply()
            return
        }
        require(name in accents || (name == "Custom" && rgb != null))
        prefs.edit().apply {
            putString("accent",name)
            if (rgb != null) putInt("custom",rgb)
        }.apply()
    }
}

internal class LibraryText(palette: Appearance) {
    val title = if(palette.activeTheme.style(palette.light).primary!=null) palette.color(R.color.text_primary) else if (palette.light) 0xff29292d.toInt() else 0xffdedee1.toInt()
    val path = if(palette.activeTheme.style(palette.light).secondary!=null) palette.color(R.color.text_secondary) else if (palette.light) 0xff57575e.toInt() else 0xffadadb3.toInt()
    val metadata = if(palette.activeTheme.style(palette.light).secondary!=null) palette.color(R.color.text_secondary) else if (palette.light) 0xff505057.toInt() else 0xffb5b5ba.toInt()
    val duration = 0xffe2e2e5.toInt()
}

internal fun Appearance.settingsBackground() = surface(Role.BACKGROUND)
internal fun Appearance.settingsCard() = surface(Role.CARD)
internal fun Appearance.settingsSearch() = surface(Role.SEARCH)
internal fun Appearance.settingsControl() = surface(Role.CONTROL)

internal fun menuAppearance(host: Context): Appearance {
    val dark = host is dev.anyplay.webview.player.PlayerActivity &&
        host.getSharedPreferences("library", Context.MODE_PRIVATE).getBoolean("darkPlayerMenus", false)
    return Appearance(host, player = dark)
}
