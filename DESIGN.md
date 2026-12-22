# Heatmark Design System

Heatmark is a private, ambient record of where a person spends time. The interface should feel
like a quiet instrument: the live dwell duration and current-location state are the memorable
elements over a full-screen geographic map, with floating controls and no bottom navigation.

## Source of truth

- Visual reference: Figma file `rMMYj0CVxULPdPb1nFjFyS`, node `4:133`.
- Current map design: https://app.subframe.com/260b17d700ed/design/89220926-f0e9-430b-b38d-7540ed167a9e/edit
- Native mobile refinement: Brilliant canvas `Heatmark/01 Android Map`, empty and colored activity frames.
- Brilliant visual exports: `design/heatmark-brilliant-android.png` and `design/heatmark-brilliant-colored.png`.
- Apple-inspired dual-appearance reference: `design/heatmark-quiet-atlas-light-dark.png`. Android now follows the system appearance, including map styling and system-bar icons.
- Colored design activity is illustrative only; the Android app paints exclusively recorded visit cells.
- Map inspiration: user-supplied halftone/dot cartography; detailed geometry comes from OpenFreeMap, the bundled coarse overview from Natural Earth.
- Supporting-screen reference: `/Users/wondr/Downloads/Heatmap mobile app design 2`.
- Runtime token owners: `theme/Color.kt`, `Theme.kt`, `Type.kt` and `AtlasTokens.kt` under `app/src/main/java/com/example/yourheatmaps/`.
- Product behavior and privacy rules: `UX-CONTRACT.md`.

## Foundation

- Canvas: Obsidian `#09090B`.
- Quiet Atlas dark surface: `#222D35`; raised/group background `#253139`; selected segment `#435159`; sheet background `#18242D`.
- Primary text: Frost `#EEF0F4`.
- Secondary text: Mist `#DDE2EA`.
- Muted text: Slate `#64748B`.
- Dark secondary text: `#C0CAD0` (normal-text contrast also holds on selected segments).
- Map location accent: Signal blue `#3B82F6`; dark UI action blue `#78ACFF` with a dark filled-button label for legibility.
- Heat scale: `#4ABA48` to `#9EC644` to `#E4C232` to `#DA702E` to `#CE3426`.
- Dot spectrum: cyan `#6DBFA5`, blue `#4968AC`, violet `#9E4D91`, amber `#F2B544`, yellow `#F4ED62`; fixed dwell bands documented in README.
- Light canvas: `#F1F5F4`; white surface; raised surface `#EEF3F5`; text `#1D2B32`; secondary text `#52656F`; borders `#D7E0E4` / `#CBD6DC`; accent `#1766CC`.
- Typeface: NType82 Regular for the wordmark, Android sans-serif for content and controls, as selected by the user.

## Geometry

- Reference viewport: 393 x 852 dp including native system-bar insets; layouts remain adaptive on other Android viewports.
- Compact controls: 48 dp geometry and touch target, with 22 dp outlined glyphs.
- Pills and floating controls: full radius; cards: 28 dp; groups: 22 dp; native sheet top corners: 32 dp.
- Map inset: 16 dp; sheet inset/card padding: 20 dp; section gap: 16 dp.
- Borders use white at 5-10% opacity and never replace spacing as hierarchy.

## Signature

The primary dwell card is the visual anchor. The live duration uses a clear hour/minute/second
format, and the current location is shown as direct coordinates. The dark map uses fine stippling
on geographic land surfaces, quiet roads and labels, and truthful dwell dots. Floating controls
stay near the edges so map gestures remain unobstructed.

The Quiet Atlas port keeps NType82 for a 28sp mixed-case wordmark, a sans-serif 36sp dwell
duration with tabular numerals, outlined play/pause/navigation glyphs, and a soft five-color
legend pill. Components live in `ui/AtlasComponents.kt`: round controls, animated semantic
segments, cards, groups, full-row toggles, disclosure rows and a shared scrolling native sheet.
Settings, layers, named places, sensors and offline maps use the same sheet header and close action.
The dwell card keeps the timer, real coordinates and freshness state in focus. Accuracy and motion
remain available under Location details; Name this place remains a direct action. Expanding details
does not start/pause tracking. No design-only times, activity dots or coordinates enter runtime state.
Controls adapt to measured header/summary bounds; the summary scrolls on short/large-text screens.
Android system insets/back behavior remain native. The sheet is expanded by default, not trapped at
a half-height detent. Toggles expose one switch action for the entire row; tabs expose selected state.
Each recorded cell has a circumference and 49 geographically positioned glyph dots with radial
color/size falloff. The roughly 56m radius is a visualization of the heat-grid area, not the user's
building or GPS accuracy. Glyphs do not create additional measurements, cells or dwell time.
Dot size is capped relative to projected lattice spacing and recalculated after camera gestures.
Blue journey dots are a separate layer of actual GPS fixes with conservative displacement evidence;
pauses, new sessions, gaps and poor fixes break inference. No interpolated activity or preview
duration enters runtime data. The original launcher icon echoes this colored halftone footprint.

## Motion

- Screen changes: 220-300 ms restrained fade and vertical settle.
- Current location: slow 1.8 s pulse, disabled when system animation scale is zero.
- Data changes animate only when they remain geographically truthful.

## Content and states

- Never display sample people, places, visits, or statistics.
- Empty states explain how to create the first real result.
- Permission prompts explain foreground, background, and notification access inline.
- Coordinates are the immediate location fallback when reverse geocoding is unavailable.
- Destructive history removal always requires an explicit confirmation.
- Offline map coverage is separate from recording state. A quiet banner distinguishes downloaded detail from overview-only coverage; partial downloads never imply readiness. Personal names are device-rendered labels in both appearances, without a font-server dependency.
