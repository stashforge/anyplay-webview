# Settings layout and behaviour

## Adding a setting

1. Register its stable key, section, title, searchable hints and any dependency in
   `SettingsIndex.kt`. Keep the visible order in the catalogue. Use the existing
   preference owner for defaults and persistence.
2. Let `PreferencesPage` render ordinary entries and switches. For a specialised
   editor, tag its root with the same key so a search result can reveal it.
   Check the result with its parent switch both on and off.
3. Reuse `SettingsGroup.entry`, `option`, `radioChoices`, `colorRow` or
   `settingsSlider`. Keep live caption controls in `SubtitleControls` so the
   player and Settings stay in sync. Apply intermediate values to the preview
   and commit a single undo step when dragging ends.

## Shared layout

- `SettingsScaffold` moves a 32 sp title into a 22 sp toolbar label as
  the pane scrolls. The overview search prompt opens Home’s LibrarySearch.
  Preserve the preview above the subtitle controls when scrolling.
- Register each page once in `settingsCategories` with its group, searchable
  description, icon and badge colour. Use the same metadata in search results.
- `SettingsUi.kt` owns the type scale and trailing column. Use 16 sp labels,
  14 sp section headings and 13 sp descriptions. Keep the app palette and
  use 40 dp coloured badges on the overview.
- Keep 16 dp gutters, 24 dp before section labels and 3 dp between rows.
  `SettingsGroup` rounds the outside corners of visible groups and updates
  them when dependent controls expand. Use 72 dp minimum for described rows.
- `adaptiveRow` aligns the controls in a 192 dp column. Below 328 dp of
  available card width or above 1.3× font scale, place controls below labels.
  Check the actual panel width in split view.
- The slider draws its thumb and drag marker from the same progress value.
  Reserve the same trailing width for every editable number. The palette keeps four
  quick choices including the active preset and reserves the final circle
  for the full editor. Preserve a visible check on light and dark swatches.

- Use `ExpandableSettings` for dependent rows in a `SettingsGroup` and
  `SettingsScroll` for the viewport. Keep the switch in place during a
  change. Reveal only clipped content and interrupt scrolling on touch.
  Background and shadow share this mechanism with volume boost.
- Keep navigation feedback on entries. Switches, swatches and numeric
  controls provide their own visual response. Retain keyboard focus.

Follow Android’s [touch target guidance](https://developer.android.com/guide/topics/ui/accessibility/apps)
and [layout units](https://developer.android.com/design/ui/mobile/guides/layout-and-content/grids-and-units).
Check dark, AMOLED, light and system themes, custom accents, large text, RTL,
keyboard focus, reduced motion, and rotation while searching.
