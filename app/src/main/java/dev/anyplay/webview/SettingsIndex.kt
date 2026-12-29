package dev.anyplay.webview

import dev.anyplay.webview.player.PlayerLayout
import dev.anyplay.webview.player.DEFAULT_PRECISE_SEEKING

internal data class SettingsCategory(val group: String, val title: String, val detail: String,
                                     val icon: Int, val badge: Int)

internal val settingsCategories = listOf(
    SettingsCategory("UI & Appearance","Appearance","Theme, accent colour and transitions",R.drawable.ms_palette,R.color.lavender),
    SettingsCategory("Playback & Controls","Player","Resume, autoplay and seeking",R.drawable.pref_play_badge,R.color.blue),
    SettingsCategory("Playback & Controls","Player Layout","Choose which controls appear during playback",R.drawable.pref_layout_badge,R.color.accent),
    SettingsCategory("Playback & Controls","Gestures","Double tap, press and hold, and swipe",R.drawable.pref_gesture_badge,R.color.coral),
    SettingsCategory("Media & Library","Media & Library","Folders, filters and video details",R.drawable.ic_tab_video_library,R.color.amber),
    SettingsCategory("Media & Library","Shorts","Feed order, playback and folder filters",R.drawable.pref_shorts_badge,R.color.coral),
    SettingsCategory("Media Settings","Decoder","Hardware and software video decoding",R.drawable.ms_memory,R.color.blue),
    SettingsCategory("Media Settings","Subtitles","Tracks, appearance, timing and language",R.drawable.ms_subtitles,R.color.lavender),
    SettingsCategory("Media Settings","Audio","Volume boost, output and preferred language",R.drawable.ms_music_note,R.color.accent),
    SettingsCategory("Advanced & About","Advanced","mpv configuration, Lua scripts and chapter skipping",R.drawable.pref_code,R.color.amber),
    SettingsCategory("Advanced & About","About","Version and open source licenses",R.drawable.ms_info,R.color.blue)
)

internal data class SettingSpec(
    val page: String, val section: String, val key: String, val title: String,
    val hint: String = "", val toggle: Boolean? = null, val choices: List<String> = emptyList(),
    val range: IntRange? = null, val initial: Int = 0, val unit: String = "",
    val dependency: String? = null
) {
    val description get() = when (key) {
        "toolOrder" -> "Arrange the left and right controls"
        "pauseMenus" -> "Choose when opening a panel pauses playback"
        "limit" -> "Longest video to include in Shorts"
        "orientationFilter" -> "Choose which video shapes appear in Shorts"
        "feedOrder" -> "Choose how the feed is sorted"
        "feedPlayback" -> "Choose what happens when a clip ends"
        "feedFit" -> "How clips fit the screen"
        "feedControls" -> "Choose when the controls appear"
        "minLength" -> "Hide videos shorter than this duration"
        "minSize" -> "Hide files smaller than this size"
        "alang" -> "Select matching audio languages in priority order"
        else -> ""
    }
    val icon get() = when (key) {
        "shorts" -> R.drawable.pref_short
        "feedOrder" -> R.drawable.ms_shuffle
        "feedPlayback", "autoplay" -> R.drawable.ms_repeat
        "autoRefresh" -> R.drawable.pref_reset
        "recent", "hideSeen" -> R.drawable.ms_history
        "continue" -> R.drawable.pref_player
        "haptics" -> R.drawable.ms_gesture
        "badges" -> R.drawable.ms_info
        "automatic" -> R.drawable.pref_search
        "hidden","nomedia","pickerAtRoot" -> R.drawable.pref_folder
        "timestampPosition" -> R.drawable.ms_history
        "toolOrder" -> R.drawable.ic_material_view_list
        "toolSize" -> R.drawable.pref_size
        "toolAlignment" -> R.drawable.pref_layout_badge
        "pip" -> R.drawable.ms_fit_screen
        "orientationFilter", "squares" -> R.drawable.ms_aspect_ratio
        "feedFit" -> R.drawable.ms_fit_screen
        "feedControls", "double", "hold", "pinch", "swipe", "feedHold" -> R.drawable.ms_gesture
        "feedMute", "boost", "rememberBoost", "pitch", "stereo", "lowLatencyAudio", "alang", "background" -> R.drawable.ms_music_note
        "limit", "minLength", "minSize", "remaining", "pauseMenus" -> R.drawable.pref_presets
        "resume", "manualSkip", "preciseSeeking", "rememberShort" -> R.drawable.pref_player
        "size", "extensions", "librarySummary" -> R.drawable.pref_style
        else -> 0
    }
    private fun normalized(value: String) = value.lowercase().replace("colour","color").replace('-',' ')
    fun score(query: String, current: String): Int {
        val q = normalized(query.trim())
        val name = normalized(title)
        val aliases = when(key) {
            "swipe" -> "volume brightness seek"
            "autoplay" -> "next video"
            "external" -> "srt vtt ass ssa external subtitles"
            "hwdec" -> "hw hw+ sw ffmpeg mediacodec"
            "accent" -> "palette custom swatches"
            "motion" -> "animation reduce motion"
            "boostLimit" -> "boost 125 150 175 200"
            "embedded" -> "captions"
            else -> ""
        }
        val synonyms = if (page=="Subtitles") "subs captions" else ""
        val all = normalized("$synonyms $title $section $page $hint $description $aliases $current ${choices.joinToString(" ")}")
        if (!q.split(' ').all { it in all }) return -1
        return when { name==q -> 0; name.startsWith(q) -> 1; q in name -> 2; q in normalized(current) -> 3; else -> 4 }
    }
}

internal fun settingsIndex(): List<SettingSpec> = buildList {
    var page = ""
    var section = ""
    fun setting(key: String,title: String,hint: String="",default: Boolean=true) {
        add(SettingSpec(page,section,key,title,hint,default,dependency=if (key=="rememberBoost") "Volume boost" else null))
    }
    fun choice(key: String,title: String,values: List<String>) {
        add(SettingSpec(page,section,key,title,choices=values,dependency=if(key=="boostLimit") "Volume boost" else null))
    }
    fun number(key: String,title: String,unit: String,initial: Int,range: IntRange) {
        add(SettingSpec(page,section,key,title,range=range,initial=initial,unit=unit))
    }
    fun custom(key: String,title: String,keywords: String="",dependency: String?=null) {
        add(SettingSpec(page,section,key,title,keywords,dependency=dependency))
    }
    page = "Shorts"
    section = "Feed"
    setting("shorts","Shorts tab","Swipe through local clips")
    number("limit","Maximum duration","seconds",180,1..86_400)
    choice("orientationFilter","Orientation",listOf("Portrait","Landscape","All"))
    setting("squares","Also include square videos","All orientations always includes squares",false)
    choice("feedOrder","Order",listOf("Newest first","Shuffle"))
    setting("hideSeen","Hide watched videos","Filter on the next visit",false)
    section = "Playback"
    choice("feedPlayback","At the end",listOf("Loop","Next video"))
    choice("feedFit","Video size",shortFitModes)
    choice("feedControls","Controls",shortControlModes)
    setting("feedMute","Start muted","Tap Sound to mute or unmute",false)
    setting("rememberShort","Remember last Short","Resume the feed separately from the player")
    setting("feedHold","Hold for 2×","Release to return to normal speed")
    section = "Folders"
    custom("shortIncluded","Included folders","show videos from selected folders only")
    custom("shortExcluded","Excluded folders")
    page = "Player"
    section = "Local playback"
    choice("pauseMenus","Pause when opening menus",dev.anyplay.webview.player.menuPauseOptions)
    setting("resume","Resume videos","Continue from where you left off")
    setting("darkPlayerMenus","Always use dark player menus","Keep playback menus dark even in light mode",false)
    setting("autoplay","Autoplay","Play the next video in the queue")
    section = "Timeline"
    setting("preciseSeeking","Always seek precisely","Land at the selected time, even between keyframes", DEFAULT_PRECISE_SEEKING)
    setting("remaining","Time remaining","Show time left instead of total duration",false)
    page = "Player Layout"
    section = "Timeline and controls"
    choice("timestampPosition","Timestamp position",PlayerLayout.timestamps)
    choice("toolAlignment","Bottom controls",PlayerLayout.alignments)
    choice("toolSize","Control size",PlayerLayout.sizes)
    custom("toolOrder","Control order","Reorder left and right player buttons")
    section = "Visible controls"
    setting("manualSkip","Skip button","Show during openings and endings when auto-skip is off")
    setting("pip","Picture in picture","Open the video in a floating window")
    setting("background","Background audio","Keep listening outside the player")
    page = "Gestures"
    section = "Touch controls"
    setting("double","Double tap","Seek on either side or pause in the center")
    setting("hold","Press and hold","Play at 2× until you lift your finger")
    setting("pinch","Pinch to zoom","Zoom and pan the video with two fingers")
    setting("swipe","Swipe","Seek horizontally or adjust brightness and volume vertically")
    page = "Media & Library"
    section = "Video sources"
    setting("automatic","Automatic discovery","Find videos in device storage")
    custom("videoSources","Additional folders","add folder storage Termux")
    setting("autoRefresh","Automatic refresh","Watch device storage and supported added folders")
    setting("pickerAtRoot","Open picker at storage root","Hint the system picker to start at Internal storage instead of the last folder",false)
    section = "Folders"
    custom("included","Included folders","show videos from selected folders only")
    custom("excluded","Excluded folders")
    section = "Filters"
    setting("hidden","Show hidden files","Include files and folders starting with a dot",false)
    setting("nomedia","Ignore .nomedia","Scan folders marked by .nomedia and their subfolders. If access is limited, add the folder in Additional folders.",false)
    number("minLength","Minimum duration","seconds",0,0..86_400)
    number("minSize","Minimum size","MB",0,0..Int.MAX_VALUE)
    section = "Browsing"
    setting("recent","Recently added","Show a shortcut to the newest 50 videos",false)
    setting("continue","Continue watching","Show a shortcut to unfinished videos",false)
    setting("haptics","Selection feedback","Subtle vibration on supported devices",false)
    setting("badges","Unwatched badges","Show new videos and folder counts")
    setting("librarySummary","Library summary","Show the item count and sort order",false)
    section = "File details"
    setting("extensions","File extensions","Keep suffixes like .mp4 and .mkv",false)
    setting("size","File size","Show the size beside each video")
    page = "Audio"
    section = "Volume boost"
    setting("boost","Volume boost","Allow player volume above 100%. High levels can distort sound or damage hearing.",false)
    choice("boostLimit","Maximum volume",dev.anyplay.webview.player.boostLimits)
    setting("rememberBoost","Remember boost","Restore only when system volume is already at maximum",false)
    section = "Playback"
    setting("pitch","Preserve pitch","Keep voices natural when speed changes")
    section = "Output"
    setting("lowLatencyAudio","Low latency","Prefer AAudio for audio output",false)
    setting("stereo","Stereo downmix","Mix surround sound into two channels",false)
    custom("alang","Preferred audio languages","language audio priority order")
    page = "Appearance"
    section = "Personalize"
    custom("customThemes","Custom themes","create edit save palette")
    custom("theme","Theme","light dark system mode")
    custom("appTheme","App Theme","default dynamic material you catppuccin cloud nord rose pine monochrome")
    custom("badgeShape","Settings badge shape","circle squircle icon")
    custom("amoled","AMOLED black","pure black background in dark mode")
    custom("accent","Accent colour","sage lavender amber coral blue monochrome")
    custom("motion","Screen transitions","slide fade off")
    page = "Decoder"
    section = "Video decoding"
    custom("hwdec","Decoder","automatic hardware copy software")
    page = "Subtitles"
    section = "Appearance"
    custom("presets","Presets","default cinema high contrast custom")
    custom("font","Font","typeface import ttf otf")
    custom("style","Bold and italic")
    for (n in CaptionNumber.values()) custom(n.name,n.label,dependency=when(n) {
        CaptionNumber.Outline -> "Outline"
        CaptionNumber.Shadow -> "Shadow"
        CaptionNumber.Opacity -> "Subtitle background"
        else -> null
    })
    for (c in CaptionColor.values()) custom(c.name,c.label,dependency=when(c) {
        CaptionColor.Edge -> "Outline"
        CaptionColor.Shade -> "Shadow"
        CaptionColor.Box -> "Subtitle background"
        else -> null
    })
    custom("outlineEnabled","Outline")
    custom("shadowEnabled","Shadow")
    custom("boxEnabled","Subtitle background")
    custom("lift","Move subtitles above controls")
    custom("respect","Respect ASS/SSA styling")
    custom("resetStyle","Reset appearance")
    custom("sample","Preview text","sample image")
    section = "Playback"
    custom("language","Preferred subtitle languages","language subtitle priority order")
    setting("embedded","Embedded subtitles","Select a track when available")
    setting("external","Auto-load matching files","SRT, ASS, SSA and WebVTT beside local videos")
    custom("access","Allow folder access")
    section = "Remember per video"
    setting("rememberTrack","Subtitle track","Includes Disable and accessible local files")
    setting("rememberDelay","Subtitle delay")
    setting("rememberSpeed","Subtitle speed","",false)
    page = "Advanced"
    section = "Linked folders"
    custom("Config","Configuration folder","sync refresh disconnect")
    custom("Lua","Lua folder","scripts script-opts sync refresh disconnect")
    section = "Chapter skipping"
    custom("skip","Auto-skip openings and endings","chapters")
    section = "Configuration"
    custom("mpv.conf","mpv.conf","player options")
    custom("input.conf","input.conf","key bindings")
    section = "Lua scripts"
    custom("scripts","New script","import file")
    page = "About"
    section = "Application"
    custom("version","Anyplay","version")
    custom("licenses","Open source licenses","licences")
}
