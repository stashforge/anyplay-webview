# Anyplay 0.2.0-nightly.80

The development APK keeps the WebView application ID and pairing. Build with
Android platform 37, build tools 35.0.0 and JDK 17. The current Gradle plugin
warns about SDK 37. Older SDK readers may need the platform's source.properties
ApiLevel formatted as integer 37 instead of 37.0. Runtime minimum is API 28.
This is a local debug build. Before distribution, complete the native dependency
license notices and corresponding source package.

## Player and settings · nightly.80

The player retains its starting orientation while waiting for video dimensions.
The settings preview uses the playback window's short edge and the selected
font's metrics. Player tabs follow layout direction. Mirror groups expand
independently and keep their state during a refresh.

## Companion playback · nightly.79

Player API 6 adds optional variant details and sends the autoplay selection
back to the CLI. Tap the title to open the episode queue. The quality label
opens a single panel grouped by mirror. Player options includes playback
information, autoplay and automatic opening and ending skips where available.

## Companion playback · nightly.78

Player API 5 remains compatible. The Mirrors menu groups the available sources. Quality
lists the active source’s resolutions and Auto when supplied. The companion
keeps original source indexes when switching. Thumbnail-only subtitle lists
are filtered before proxy packaging. The player skips explicitly unknown
embedded tracks with no language on remote load. Manual selection remains available.

Check the stacked Chapters icon and inline resume labels in Now playing.
The grid shows the current episode’s fraction when duration is available.

## Companion playback · nightly.77

Signed health advertises player_api 5. The optional episodes_artwork array
matches the episode label window. Visible List rows load small HTTPS images
with a bounded memory cache. Missing or unsupported images leave the standard
row intact. Selecting List or Grid saves the choice. Grid adapts to the panel
width and system font size.

Playback information, the timeline and inspected CLI status read one native
snapshot on demand. With anyplay-nightly --debug, verify the route reason,
buffered seconds, cache_bytes and A/V sync during playback. Restricted providers
still use the proxy. The skip prompt appears for four seconds and returns with
the controls while the current opening or ending is active.

## Companion playback · nightly.76

Signed health advertises player_api 4. A single HTTPS origin can travel
with a direct request. Restricted providers, per-track headers and cookies
still use the bridge. Separate subtitle files keep their original cue times.
For a timing check, start a fresh stream at zero delay and speed 1×.
Compare the same dialogue near the beginning and end. A/V sync measures
audio against video and cannot determine whether the captions match speech.

Now playing uses Grid above 12 episodes and List otherwise. Switch in the
panel. Optional episodes_titles aligns with episodes and episodes_details.
Playback information and inspected status use one mpv snapshot for cache
size, decoding and sync. Missing ranges fall back to buffered seconds.

## Companion playback · nightly.75

Signed health advertises player_api 3. The CLI sends mirrors and mirrors_index
on play and appends new choices via status. Indexes stay stable for that source.
A mirror choice requests a replacement at the saved position. Quality selects
a native mpv video track in place. Older CLI qualities are accepted as mirror
choices with their original action. episodes_details provides watch and resume
text. Use More to see the route and buffered time. The timeline uses reported
ranges when accessible and otherwise draws the forward buffer from mpv.
Test Quality after opening More in landscape and verify system bars stay hidden.

## Companion playback · nightly.74

Use the matching CLI with --player companion. Signed health advertises
`player_api` 2. Older servers keep the legacy transport. Public HTTPS
streams can go straight to mpv. Local files, protected providers, complex
headers and split DASH still use the CLI bridge. An explicit direct open
failure triggers one proxy retry. Slow startup alone never triggers it.

Signed POST /v1/player play accepts an optional tracks array. Each item has
kind (audio or sub), url, optional title, lang and boolean default. Optional
osd displays after load. Send action osd with text and optional duration_ms
on the same session to show a live message. The player accepts plain text.
The CLI retains stream URLs and sends labels in episodes and qualities with
zero-based episodes_index and qualities_index. A status choice contains kind
(episode or quality) and index. The CLI validates the choice against that
play request, saves progress and resolves the next source. Keep Termux alive.

For standalone playback, use ACTION_VIEW with an HTTPS data URI and video/*
MIME type. The explicit component also accepts an HTTPS playlist without MIME.
Use position as a long in milliseconds, title as a string, audio_urls and
subtitle_urls as string arrays, or tracks as a JSON array string for labels.
The intent cannot issue remote commands or set provider headers.

```sh
am start -a android.intent.action.VIEW -n dev.anyplay.webview/.player.OpenMediaActivity \
  -d "$VIDEO_URL" --esa audio_urls "$AUDIO_URL" --esa subtitle_urls "$SUB_URL"
```

Device checks pending. Use playable HTTPS URLs and check both track menus.
During paired playback, open Now playing and choose another episode. Confirm
Previous and Next follow the provider order. Switch resolution through More
and check that the same episode continues at its prior position. Check
background polling and an OSD message, then test a proxy-only source.

## Settings and player checks · nightly.65

- Scroll the overview and inner pages, open global search, and return from
  a result. Test the split view and a narrow window with large text.
- Upgrade from AMOLED black, switch between System, Light and Dark, and
  check the separate AMOLED preference, reset and custom accent selection.
- Open Tracks while subtitles are visible. Check that the video stays clear
  of the drawer, both tabs retain scroll position and the sizing controls
  align. Close the panel and verify video size and playback are restored.
- Check preset selection, the custom colour editor and the pinned subtitle
  preview. Test radio selection and Cancel with a keyboard open.

## Settings adjustments · nightly.64

- Check the four quick colours and spectrum button in Appearance, Subtitles
  and the player. Cancel a custom edit and verify that the selection stays.
- Compare one-digit values with 100% and 300%. Drag each slider and tap
  the number to enter a value. Check compact widths and large text.
- Toggle Outline and Volume boost with plenty of space and near the bottom.
  Reverse midway, start scrolling manually, and try motion Off. Toggle the
  subtitle background and check that the previous shadow values return.
  Check undo and redo in the player sidebar.

## Settings and subtitle editing · nightly.63

- Open Settings from Videos and Connections. Verify that Back returns to
  the previous tab. Check the centered title and search on a narrow phone.
- Compare the [shared layout](SETTINGS.md) across all eleven categories.
  Watch the slider thumb, value and marker while dragging to both ends.
  Repeat inside the player sidebar, then try a large system font.
- Pick a colour outside the quick choices. Reopen the page and verify the
  selection check and custom editor in both light and dark themes.

- Search Settings for “subs outline color”, “volume” or a preferred language.
  Tap a result to reveal its row. Try changing a switch directly, then check
  Back, rotation and Clear history. The last five selected queries stay local.
  Wide landscape windows show categories and details together.
- Compare a compact window with a regular phone. Adjust text size by dragging
  or tapping the number beside the slider. Try the multicolour circle, a saved
  preset, and the background opacity and shadow switches.
- In the subtitle menu, scroll Tracks and Appearance independently. Check
  undo and redo after a long drag. Tap the preview to pause or resume, swipe
  horizontally to seek, and try previous and next dialogue on a seekable file.
  Close with Back or swipe the panel away.
- Check short and long cues with the controls visible. Plain dialogue should
  fit above the seek bar between the clock and speed controls when space allows.
  Check styled tracks and explicit mpv.conf overrides separately.

## Player menus, subtitle preview, folders and audio · nightly.61

- Settings → Player → Pause when opening menus defaults to Subtitles only.
  Also try Never and Always. Check already paused playback, rapid dismissal,
  manual play/pause, navigating the queue and switching tabs while paused.
- The subtitle menu pins Tracks, Appearance and dialogue navigation. When
  paused in a gap, Appearance temporarily tries a previous cue then the next
  one if available. Leaving restores the original time unless you explicitly
  navigate or toggle playback. Embedded tracks may lack decoded future cues.
  The existing video surface scales into the available space during editing.
- Settings → Subtitles uses the same controls. Tap the photo to change
  scenes or hold to edit the preview text. Presets replace the current
  styling. Check moving text on show/hide, movement disabled, authored ASS,
  contrasting swatches, background opacity and restoration of shadow settings.
- Settings → mpv configuration links a configuration folder and/or a Lua
  folder. Tap a linked folder to refresh, replace or disconnect it. The app
  takes a private snapshot and never writes to the originals. Local edits
  take precedence over Lua folder files, then configuration folder files.
  Review and enable each file separately. New and modified files are off.
  Refresh before reopening the player to apply external changes.
- Recognized files include mpv.conf and input.conf in the configuration root,
  Lua files in either root or scripts/, and script-opts/*.conf. Use simple
  filenames with letters, numbers, underscores or hyphens. The limit is
  128 files per folder, 512 KiB per file and 8 MiB total per snapshot.
- Settings → Audio → Volume boost is opt-in. The normal player applies mpv
  gain beyond full system volume. Limits range from 125% to 200%, default
  150%. Remember boost is off by default and only restores at maximum system
  volume. Test with a quiet source. Verify external system volume changes
  clear boost and that ordinary volume and brightness gestures still work.

## Subtitle customization and library polish · nightly.60

- Settings → Subtitles and the player appearance panel share style defaults.
  Tap the pinned preview to cycle backgrounds. Android draws the sample, so
  verify the result in mpv. One imported TTF or OTF up to 32 MiB can be
  replaced. A background box takes the place of the shadow. Set opacity to
  zero to restore the saved shadow. Authored ASS styling is respected by
  default. Explicit subtitle options in enabled mpv.conf take priority.
- Quick text size lasts for the current playback unless saved as the default.
  Track and delay memory are on by default for local videos. Speed memory
  is optional. Try switching videos, reopening one and rotating with controls
  visible to check plain text placement.
- Test matching files such as Movie.en.srt next to Movie.mp4. Android must
  expose them through MediaStore or grant access to the containing folder
  through the external storage provider. The manual picker remains available.
- Check the shared transport icons on light and dark footage in both players.
  Verify active chips precede inactive chips at different screen widths and
  compare title, path and metadata contrast in list and grid views.

## Playback, sort motion and dialogs · nightly.59

Transport icons have transparent backgrounds and rounded play/pause shapes.
The player draws an animated 4 dp buffering arc within a fixed 72 dp view.
Brightness reaches 0% on the player slider. Below 2% an extra video-only
shade reaches 55% opacity at minimum, leaving the controls visible.

Sort labels roll against the end edge. View, layout and sort indicators
stretch for 340 ms. Centered dialogs share an elevated surface, inset and
border. Numeric prompts show fixed units and separate size/duration limits.
Check low brightness, high-contrast footage, rapid tab reversals and the
keyboard in landscape on a phone.

## Player feedback and dialogs · nightly.58

The buffering ring uses a 3.5 dp stroke. Tapping the player time switches
the label immediately using the existing timeline clock, including while paused.
Confirmation buttons share a footer with equal widths and an 8 dp gap.
Numeric settings and Rename use centered prompts with automatic keyboard
focus, inline validation and a Done action. File extensions stay fixed.
Sort labels roll inside the border as the pill resizes over 360 ms.
Check keyboard resizing in landscape and long filenames on a device.

## Queue spacing and Sort & view · nightly.57

Now playing separates row backgrounds by 8 dp in both orientations.
Sort direction rolls forward or backward with the selected sort option
and resizes to its label. Detail chips measure the check only when enabled
and wrap in display order across the sheet's available width.

Subtitle text size adjusts the live player session. The next player launch
uses the configured default.

## Selection controls · nightly.56

Decoder tabs center the check and label together. Switching tabs animates
the label position, selection tint and check. Sort & view chips share the
check animation. Test rapid Video / Audio changes and motion set to Off.

## Player and Shorts · nightly.55

The regular player keeps the existing layout. Both overlays share edge
gradients and the rounded transport glyph. Plain-text subtitles scale with
the displayed video. Decoder tabs use connected segments and two-level rows.

Shorts keeps the active clip and adjacent previews in a bounded window.
Auto fits by default and crops portrait videos when at least 80% of the
image remains. Explicit Fit and Fill settings take precedence. The preview
waits for mpv playback restart, with a 1.5 second fallback after load starts
if playback time is available and seeking has finished.

Device checks pending for cutouts on both sides, subtitle size after rotation,
rapid play/pause, held and reversed swipes, and the transition from the preview
to the first decoded frame on slower storage.

## Regular player · nightly.54

The player uses separate top and bottom shade gradients and updates the
transport glyph on mpv pause events. The badge reports HW+ for direct
MediaCodec, HW for copied frames and SW for software decoding.

PlayerPanel docks at the side in landscape and at the bottom in portrait.
Swipe toward the dock to dismiss, or use Back or an outside tap. Numeric
buttons support press and hold. Track names fall back to numbered labels.
Device checks pending for rotation during editing, scrolling, rapid play/pause,
decoder fallback and panel dismissal with the keyboard visible.

## Shorts controls after swiping · nightly.53

Each clip reveals the overlay. The normal three-second auto-hide starts once
playback time is available. Pause keeps controls visible. Visibility fades
are independent of cue scale animation and ignore stale completion callbacks.
Check swiping forward and back, pausing immediately, and revealing the
timeline with an edge tap after auto-hide on the Redmi. Device test pending.

## Shorts input and lint cleanup · nightly.52

The Shorts timeline accepts taps and drags throughout its 48 dp target.
Scrubbing pauses the decoder until release and keeps the original pause state.
Horizontal swipes preview the destination and duration. Top and bottom taps
handle visibility on release, including taps as the next page settles.
The tab indicator moves before switching media. Both playback screens share
a play/pause crossfade. Fit and Fill remain in More.

Android 14 and later can grant access to selected videos. Manage video access
reopens selection when access is partial. Profile and message support are
checked where the WebView APIs are used. The active worker owns the WebView
and the verification window registry keeps only a weak reference.

## Shorts · nightly.51

Tap the middle to pause or resume. Tapping the top or bottom fifth toggles
the overlay independently. Immersive mode hides controls after two seconds
on entry and three seconds after interaction. Minimal keeps the rail and
timeline while playing. Always visible keeps the full overlay.

Swipe horizontally to preview a time and release to seek. Swipe vertically
to change clips. Hold the middle for 2×, or double-tap to save a favourite.
All and Favourites switch by tap and retain independent playback positions.
Hide watched videos filters All on entry. Favourites still shows saved clips
that meet the Shorts duration, orientation and folder rules.

The folder chip opens Videos at the clip. Back returns to Shorts. Main library
exclusions still apply. More contains queue, watched state, restart, fit,
properties, player and settings actions. Automatic watched status starts
when playback reaches 90 percent. Shorts leaves normal player resume data
alone. Both players share PlaybackTimeline and TimelineClock.

## Library controls · nightly.50

Fresh installs and Reset use Folders, list layout and ascending names.
Saved choices remain in effect. Sort labels use the available cell width.
Selected segments use the accent and checked chips use a softer tint.

The five toolbar actions and More share rounded icons. The toolbar and
Organize highlight the icon while keeping the entire action tappable.
Mixed selections offer Watched and Unwatched directly. More uses larger
artwork, equal playback tiles and switch feedback without a row flash.

## Switches and selection actions · nightly.49

Binary settings share an animated switch. Docked sheets have no top border.
More shows file type, duration and size for a video, and count, total time
and size for folders. Shuffle appears only for multiple videos. Watch status
offers both actions for mixed selections. Folder checks sit at the top left.

## Docked sheets · nightly.48

Sort & view, selection actions, Shorts and Settings share a docked surface,
pinned heading, internal scrolling and swipe dismissal. The sheet is centered
up to 640 dp wide. View mode labels use text only. Shorts cleans up display
titles and keeps both ends of long names visible without renaming files.

## Shorts and selection actions · nightly.47

Shorts keeps the header and controls stationary during swipes. The timeline
supports seeking. Speed carries between clips in the current session and a
temporary hold returns to that speed. Queue toggles membership in the library
Play button's pending list. Watched can be cleared for the current clip
without the automatic timer immediately setting it again.

The selection dock holds Cut, Copy, Share, Delete and More. More opens a
bottom sheet with playback and organization actions. Folder visibility changes
apply together on dismissal and can be undone. Parent exclusions still apply.

## Shared bottom sheet motion · nightly.46

Sort & view, Settings and Shorts use the same bottom sheet animation. In Slide
mode the surface rises over 260 ms, the background dims over 180 ms and the
content fades in together from 110 to 240 ms. Dismissal takes 200 ms. Fade
and Off follow the screen transition preference. Centered dialogs and player
sidebars retain their own transitions.

## Sort & view refinements · nightly.45

The sheet follows the current theme and accent. View icons and labels are
centered together. Sort direction reserves space for its longest label.
Unchecked fields move to the end in the order they were disabled. Rechecking
a field restores its usual position among enabled fields. Reset restores all
fields and their default order.

## Live Sort & view · nightly.44

The dashboard icon opens a bottom sheet. Changes are saved immediately.
Done, Back, a downward swipe or tapping outside all close the sheet.
Reset selects Videos, List and Name ascending with every detail enabled.
Folder duration and count badges use 11 sp medium figures.

## Compact library controls · nightly.43

Sort & view uses a compact layout with a reversible order button and wrapping
detail tags. A rotating arrow follows the pull gesture and changes to a
spinner during refresh. Folder counts are bold, folder times are light and
NEW uses a smaller label with gently rounded corners.

## Home dialogs and refresh · nightly.42

Pull down at the top of the library to rescan. The ring follows the drag
with increasing resistance. Releasing past the threshold starts the spinner.
The dashboard button opens a centered Sort & view dialog. Done applies the
draft together, while Cancel, Back and tapping outside discard it. Folder
and video durations can be toggled independently. Search Back restores the
saved grid state. Home file actions use centered dialogs.

## Search and library controls · nightly.41

Search starts empty and matches folder and video names across the indexed
library. Clear returns to the prompt. Back restores the browsing position.
The rounded dashboard button opens Sort & view. Changes apply immediately.
Use the header refresh icon to rescan and Visible details to edit metadata
visibility. The dashed icons select everything and invert selection.

## ARM64 development builds · nightly.40

The default debug APK targets arm64-v8a. Native libraries are compressed
in the APK and extracted at install time. The release build has no ABI filter.
Before stable distribution, review device support. For a universal debug
compatibility check, pass `-PanyplayUniversal=true` to the build script and
keep that artifact separate from the ARM64 nightly.

## Library selection · nightly.39

Long-press an item to see the selected count out of all items in the current
view. The two header buttons select everything or invert the selection.
Swipe the bottom actions sideways for more shortcuts. More opens the complete
menu. In search, the X clears the query and closes search if already empty.

## Layout and motion · nightly.38

Library browsing, search and selection share a 64 dp header. Larger folder
art keeps the unwatched count and duration together. Selection actions use
the navigation bar's space. Confirmation buttons stay outside scrolling lists.

Settings, Connections, the configuration editor and player sheets use more
consistent spacing. Compact layouts wrap accent colors and speed presets.
Shorts keeps the video full screen while positioning controls around cutouts.

## Library and Shorts · nightly.37

Long-press to bring up a selection toolbar and labeled file actions.
More opens playback and library actions, including Open with for one video.
Undo is available briefly after hiding folders or unpinning. Search groups
folders and videos separately. Marking watched or unwatched leaves the resume
position unchanged. Existing videos initially use their playback record.

Settings → Media & Library has optional Recently added (latest 50) and
Continue watching shortcuts, minimum size and duration, live library updates,
selection haptics and indexed hidden items. Android can withhold hidden or
.nomedia content from MediaStore. Manual refresh and reloading on return to
the app still work when live updates are disabled.

Shorts opens a full-screen local mpv feed. Swipe vertically, tap to pause,
double-tap for sound or hold for 2× speed. The overflow menu opens the current
clip in the regular player. Shorts remembers the last clip independently
and only the regular player updates the home Play target. Settings → Shorts
controls duration in seconds, orientation, squares, order, loop or advance,
size, starting mute, watched filtering and folder rules. Shorts uses its own
folder lists, so configure exclusions separately for each view. The feed takes
a snapshot on entry. Clips watched for one second or half their length,
whichever comes first, count as seen on the next visit.

Manual checks for this build include repeated lock and unlock before and after
auto-hide, selection while searching, keyboard dismissal, history after changing
folders, Shorts navigation during loading, and pausing on app switches.

## Library and files · nightly.36

Long-press a video or folder to select it, then tap other rows or Select all.
More includes pinning, properties, playback, watched status and folder filters.
Add to queue builds a temporary queue for the library Play button. Folder
sharing sends the indexed videos. Settings → Media & Library controls badges
and folder filters. Pull down at the top of the library to refresh.

File actions use Android Files on device, SD and USB volumes. Select the
requested source or its parent when prompted. Android may restrict access
to storage roots, Downloads or private directories. Folder operations include
non-video files. Trash is available for eligible video selections on Android 11+.
Deleting a folder is permanent. Excluding it only filters the library.

For transfers, select a destination or create a folder in Files, then confirm
Paste. Keep both is the default. Replace merges directories and replaces
conflicting files. A provider move may relocate items on the same volume.
Otherwise the app verifies copies before removing originals and may leave
empty source directories. Cancellation leaves completed work in place.
Use notifications or the library options to stop a running transfer.

## Navigation, Shorts and player · nightly.24

Folders and Tree show the open directory name and a Back arrow. The root
keeps its optional summary. Internal storage retains its label and distinct
removable volumes use their Android descriptions when available.

Shorts lists local portrait videos up to three minutes long, including rotation
metadata when available. It uses the existing video player and its queue.
Videos still includes these files. Hide the tab under Settings → Media & Library.

Choose Slide, Fade or Off in Settings → Appearance. The setting applies to
folders, main tabs and Settings navigation. The Settings heading fades into
the toolbar as the list moves without resizing the viewport.

When the bundled auto-skip script is off, a manual action appears during
recognized opening and ending segments with known boundaries. Disable it in
Settings → Player Layout. The subtitle sidebar percentage scales a larger
default text size. Embedded artwork and burned-in text cannot be resized.

## Navigation and queue · nightly.23

Now playing uses an 8 dp list inset, larger previews and more space for titles.
Scroll indicators are hidden while touch scrolling remains available. Settings
pages slide and fade in when system animations are enabled. Going back restores
the previous position in the settings list.

## Player customization · nightly.22

Settings → mpv configuration lets you create, import, review, enable, disable
and delete mpv.conf, input.conf and individual Lua scripts. Changes apply when
you close the player and open it again. Imports are private UTF-8 copies up
to 512 KiB. Saving a file turns it off until you explicitly enable it.
Only enable files you trust. Lua and mpv commands can use the app's permissions,
including access to private data and the network. No script import is exposed
through the paired API.

For example, set `sub-scale=1.1` in mpv.conf or `x cycle pause` in input.conf
for a physical keyboard. Player initialization options can override mpv.conf.
Volume, Android system keys and touch gestures retain their native behavior.
If a custom file breaks playback, disable it from Settings.

The optional bundled script uses the combined CLI and embedded chapter list.
It skips exact OP, Opening, ED or Ending labels once per video, only when
the following chapter starts before the end of the file and the interval
lasts 1 to 240 seconds. The script does not contact external services.
The timeline shows chapter ticks and the current chapter name while scrubbing.

Use the subtitle sidebar to adjust text scale for the session. Image-based
subtitles may be unaffected. Long-press a queue row or its handle to drag
the full row over another entry and release to reorder.

## Notification artwork · nightly.21

Local notifications prefer embedded cover art, then the frame near 33% of duration.
If it is nearly black or white, the player tries 15% and 65% before using
the system thumbnail or current surface. Notification Previous restarts
the current video after three seconds or when no earlier item exists.

## Artwork and gesture edges · nightly.20

Local playback loads a square notification thumbnail in the background.
Streams and unavailable thumbnails use a centered video frame when available.
Vertical brightness and volume swipes respond at two thirds of the previous
rate. Swipes starting within 40 dp of either horizontal edge, or within a
larger mandatory system gesture inset, leave the levels unchanged.

## Playback notification and chapters · nightly.19

Android renders a private MediaStyle notification with a frame from the current
video when available. Previous and Next follow the local queue. The app name
is Anyplay and the package and signed protocol remain unchanged.

The signed play request accepts an optional `chapters` array of objects with
`start` in seconds and `title` as text. Each play replaces the previous list.
The player reads up to 256 supplied entries, merges embedded chapters first
at coincident millisecond boundaries, and ignores points at or beyond known
duration. Tap the list icon beside speed to jump. No icon appears without
chapters. The Termux nightly can supply custom, local, provider or AniSkip
timings. These marks do not trigger automatic skipping.

## Home

Videos starts in Library. Tap Sort and view options for Folders (every folder with
videos) or Tree (storage volumes and nested directories). Both views use
Android's video index, so empty directories and unindexed files are omitted.
Tap the path or press Back to go up.
The count and sort summary is hidden by default. Enable it in Settings →
Media & Library → Show item count and sort order. Search matches names and paths.
The folder button opens the system picker for individual files.

Sort by date added, name, duration or size. Folder duration and size are
totals for matching videos and the date is the newest matching addition.
The centered panel also controls duration, folder labels and progress bars.
The play button opens the last successfully loaded local video using the
local resume preference. Remote streams never replace this shortcut.
Playback menus appear at the side of the video.
The app remembers the mode, sort direction and list or grid layout.
Settings controls filename extensions, automatic local resume and the
default time counter. Connections manages the server and paired clients.

## Fullscreen playback

Tap the video to reveal or hide controls. The overlay hides after 3.2 seconds
during playback. Android's edge swipe temporarily reveals system bars. The
video fills the available surface while preserving its aspect ratio, so black
bars can remain on very wide screens. Each video opens in its display orientation, accounting
for pixel aspect and rotation metadata. Square videos follow Android.
Tap Rotate to override orientation for this video. Hold it to reset. The next episode
starts in Auto. The highlighted button indicates a manual override.

Double-tap the outer 35% on either side to seek ten seconds. Double-tap
the center to toggle playback. Hold the playing video for 2× until release.
Drag horizontally or scrub the timeline to seek live. A horizontal swipe
moves 50 ms per pixel. The offset and target time appear in the center.
Drag previews use keyframes. See Nightly 28 for release behavior. Swipe up or down on the left for player-only
brightness and on the right for Android media volume. The gesture locks to the
initial direction and starting half. Brightness resets on exit. The right-side swipe and player volume keys adjust one percentage point at a time. Android keeps its nearest upper media step after exit. The player applies the finer attenuation for this session.
Use the music note and subtitle buttons to switch tracks or disable subtitles.
Tap the clock to toggle remaining time. Tap video size to cycle best fit,
stretch, crop and 100%. Hold it to choose from a panel. Tap the speed
number to cycle 1×, 1.25×, 1.5×, 1.75×, 2×, 2.5× and 3×. Hold for presets,
0.05 steps and reset. Away from 1×, tap the × beside the rate to restore 1×. When locked, tap the upper-left lock to unlock. Skip silence uses an extra Android
decoder for the selected embedded local audio track. It seeks through quiet
intervals of at least 800 ms, preserving the edges of speech. Very quiet
audio may be skipped. External audio and remote streams do not use this option.

Local playback follows the visible video list. Now playing allows selecting
a video, dragging a handle after a hold, or removing an item from this session.
Repeat cycles off, one, all. Shuffle changes the order. A single document
opened from Files has no siblings. A remote client manages its own queue.
Picture in picture requires device support. During playback Android shows
a media notification with play/pause and stop. Tap the headphones button
to keep audio running in the background. Tap the notification body to
return to the same video. Stop closes playback and removes the media
notification. The Connections server has a separate notification.
The session ends if Android reclaims the player process. Volume and
brightness gestures hide the controls so the full meter fits.
Settings supports search. In landscape the tabs move to the left rail.

The optional play request field
`title` sets the heading. Local documents use their display name.

## Anyplay on Termux

Use the existing full Anyplay pairing. For a fresh installation, choose
**Pair Anyplay with WebView access** and run `anyplay companion pair`.
The separate player-only credential below is for other integrations.

With the updated CLI, run `anyplay --player companion search --binge "Title"`.
The side-by-side phone launcher already supplies the player argument, so
`anyplay-nightly search --binge "Title"` is enough. It uses the regular
Anyplay Python environment, history, preferences and pairing.

Keep Termux in the foreground until the player opens. Anyplay uses the
PLAYER launch action to open an empty remote surface. URLs and playback
commands go only through the signed channel. The optional session field
separates concurrent controllers using the same credential. The owner may
send close to finish the remote Activity. The media field distinguishes
idle, loading, loaded and failed. During binge playback the CLI releases
control at EOF and reuses the open player for the next resolved episode.
Returning to Termux manually can detach the surface and end playback.

## Other Termux clients

Use the updated Anyplay source checkout. Open Companion, tap **Pair a player
client**, and enter the one-use code in Termux within two minutes. Five wrong
attempts end pairing. Use a different client name for each integration.

```sh
player() { python -m media_cli.services.android_webview.player --client demo "$@"; }
player pair
player watch --start 15 "$VIDEO_URL" "$NEXT_URL"
```

Switch to Companion and tap **Open remote player** within 60 seconds while the
server is running. Keep the player visible. Watch polls every second and advances
at EOF. Use direct HTTPS media URLs or HTTP on 127.0.0.1. The example variables
must already contain playable URLs. For interactive control use split screen.
One-shot commands include play, pause, resume, seek, status, sub-add, audio-add,
stop and release. Only play can claim a free player. A busy response means another
client owns playback. Commands including status renew ownership for 30 seconds.
Release ends control and leaves playback running. Closing the surface pauses
playback and clears control. The local picker opens a separate, local-only player.

To disconnect one integration, tap its Revoke button and confirm. Remove the
matching obsolete token at ~/.local/state/anyplay-player/NAME/token before
pairing that name again. Client names are self-reported. The displayed suffix
is the first eight hex digits of SHA-256 of the ASCII token. Programs sharing
Termux's Linux UID can read each other's credentials. Pair only trusted clients.

## Protocol

The server listens at 127.0.0.1:18765. POST /v1/pair with code and name for
player-only access. The original code-only route requires a separately initiated
Anyplay pairing. Send X-Anyplay-Client with the first 32 hex digits of SHA-256
of the ASCII token on /v1/prove and authenticated requests. Each client has
its own server challenge. Follow the existing signed v1 transport in
media_cli/services/android_webview/client.py. Player clients cannot use WebView
routes or wake the service. POST /v1/player with JSON action and options.

- play takes url and optional start in seconds. A new play replaces the stream.
- seek takes absolute seconds. sub-add and audio-add take url.
- status, pause, resume, stop and release take no arguments.

Check state before reading position, duration, paused, eof, audio and subtitle.
States include open_player, unclaimed, busy, ready and released. Command replies
are snapshots. Loading is asynchronous. Check media for a failed load. The standalone watch helper does not recover automatically. Stop a stalled watch with Ctrl+C.

## Validation

Android 10 arm64 and a temporary Termux checkout with isolated test history
passed automatic foreground launch, generated HLS and MP4 playback, position
checkpoints, exit and resume, EOF episode transitions, history updates, invalid
media reporting and return to Termux. Test episodes used controlled metadata
and media URLs. Live provider behavior, standalone local picker resume and
background process survival remain unverified.

## Home and player appearance

Keep the charcoal surfaces and gray folders neutral. Both screens use the
same sage accent (#B4D6AD) for Play, progress and active controls. Change
`accent` and its contrasting foreground `on_accent` in `res/values/colors.xml`.
The selection and switch tints in `res/color/` derive from that same accent.
The launcher artwork uses a separate palette.

Use AndroidX Material Icons Filled for library actions and folders, and
Material Symbols Outlined for tabs with fill enabled on the selected tab.
Sort and view changes save immediately. Tap outside or use Back to dismiss.

## Palette and opening videos · nightly.11

Edit app/src/main/res/values/colors.xml to change the app palette. Home,
player and launcher colors have separate roles. New resource variants can
override those roles without editing the views. White vector paths are icon
masks that receive their tint at the point of use.

The library, last-video shortcut and file picker inspect local video dimensions
and rotation on a worker before opening a portrait or landscape player window.
All entry points use Android's fade-in transition. Square videos, unreadable
metadata and probes taking over 400 ms use the default window. mpv checks the
display aspect after loading and honors a manual rotation for that video.
Remote playback opens before the CLI supplies the URL, so its orientation
is determined after load as before.

## Themes and chapters · nightly.14

Settings → Appearance keeps the theme and accent independent. Dark and
Sage are the defaults. System follows Android's night mode. AMOLED uses
black for the main surfaces. Custom accepts a six-digit RGB value. The
app adjusts the displayed shade for contrast. Playback overlays remain
dark in all modes.

Audio, subtitles, speed, chapters and options slide in from the right.
Use Back or the dimmed area to dismiss. Videos with
embedded chapters get a chapter list beside the speed control. Tap a chapter
to seek. Interior chapter boundaries appear on the timeline when duration
is available. The list reads up to 1,024 mpv chapter entries per video.

## Nightly 25

Double-tap either outer 35% of the video to seek ten seconds. Repeated
double-taps within 750 ms accumulate in the side indicator. Double-tap
the center for play or pause. A centered spinner appears after 160 ms
of loading, seeking or cache buffering. Settings keeps space below the
toolbar when the large heading collapses.

## Nightly 26

The side highlight and arrows remain without the expanding inner circle.
The 2 dp loading ring follows the play button perimeter and keeps the
transport controls available when visible.

## Nightly 27

Opened folders and compact Settings titles share 20 sp text at weight 450.
The top-level library titles retain their 26 sp size. The playback loading
ring has a 2.5 dp stroke.

## Nightly 28

Timeline drags and swipes preview keyframes. On release, double-tap or
notification seek, videos of at least two minutes use fast keyframe jumps
by default. The result can be earlier than the requested time. Jumps of
three seconds or less, shorter videos and jumps to the end use exact seeks.
Settings → Player → Always seek precisely forces exact final positioning.
Chapter selection, skip actions and CLI seek commands retain their own timing.

## Nightly 29

Settings → Audio → Low-latency audio output prefers AAudio in low-latency
mode, with normal mpv output probing if the device cannot open it. Turn
it off and reopen playback for the previous automatic output selection.
Check seek recovery, pause/resume, and Bluetooth route changes on hardware.
Compact folder and Settings headers use weight 500 and large headers use
550. List item weights are unchanged.

## Nightly 30

Direct MediaCodec is the default, with MediaCodec copy as fallback.
Explicit decoder preferences remain in effect. Audio output returns to
mpv's normal Android driver order (AudioTrack first). AAudio remains
opt-in under Audio. On the Redmi, AAudio waited for pending starts on
rapid seeks. mpv also waits for the first video timestamp before starting
synchronized audio. Measure audible output separately from mpv log events.

## Nightly 31

For MP4 seek recovery this build pairs the mpvRex-libmpv v0.1.0 native
runtime (mpv afd386480, FFmpeg 8.1.2) with jdtech 1.0.0 classes and
libplayer.so. Both use libavcodec 62. The per-instance bridge keeps
overlapping activity lifetimes separate. File failure detection now uses
END_FILE and idle-active because this bridge lacks the reason callback.
The first build needs network access for the two checksum-pinned AARs.
Subsequent offline builds reuse .gradle/mpv.

Regression check with desktop mpv 0.42.0 and FFmpeg 9.0.2: make an MP4
with an AAC edit list by muxing a video and its audio offset by -0.96 s
using -itsoffset before the second input and -avoid_negative_ts disabled.
For 47104 samples of padding at 48 kHz the old stack logged delays of
965–979 ms on keyframe seeks. FFmpeg 9.1 did not reproduce this in the
desktop comparison. Verify actual Android audio recovery on the affected
file by comparing the first video frame and starting audio playback logs.

## Nightly 32

Dragging still previews keyframes. Timeline release, swipes, double-taps
and notification seeks now request exact positioning by default. Decoding
from a distant keyframe can delay the final restart. Disable Settings →
Player → Always seek precisely for the earlier fast jump behavior.
Explicitly saved choices are preserved.

## Nightly 33

Settings subpages group related options and show inline descriptions. The shared switches use check and cross indicators. Preference keys and defaults are unchanged.

## Nightly 34

Appearance shows theme previews, accent swatches, custom hex entry and motion samples.
Tap a configuration file or Lua script to open the full-screen editor. Find wraps
around the document. The bottom toolbar scrolls horizontally for extra shortcuts
and Delete. Editing a file disables it until you explicitly enable it again.

## Nightly 35

Appearance changes stay in the same window. Theme changes reveal from the top
right and accent changes crossfade. Custom colors support visual selection
and hex entry. Tap the transition preview to replay the selected style.

The pinned engine's Go Noto font ships as assets/subfont.ttf. mpv searches
a separate private font-only directory when mpv.conf is disabled, so previously
enabled options cannot be loaded accidentally.

The timeline predicts motion between position samples at the playback rate. Scrubbing uses the requested time directly.

Video searches show playable matches first, with matching folders listed separately.
Tree searches include descendants. The library listens for Android media updates.
The refresh icon reloads the index and requests a storage scan. Android controls
when new videos are published and which files are visible to the app.
