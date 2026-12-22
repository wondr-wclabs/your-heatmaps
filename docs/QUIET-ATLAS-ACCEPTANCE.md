# Quiet Atlas Android component port

Date: 2026-10-05

## Implemented scope

Reference: existing Brilliant `Heatmark/02 Quiet Atlas`, including its light/dark recording
frames, dwell summary, range segments, layers and privacy/settings sheets. Local exports remain
in `design/heatmark-quiet-atlas-*.png`. The design canvas was inspected, not regenerated or edited.

- Shared geometry and semantic surfaces in `theme/AtlasTokens.kt`, `Color.kt`, `Theme.kt`.
- NType82 mixed-case wordmark; sans-serif interface and tabular live dwell readout.
- Round 48dp controls, semantic animated range segments, soft cards, grouped disclosure rows,
  single-action full-row toggles and scrolling native expanded sheets with explicit close actions.
- Map summary with real coordinates, recording/GPS freshness, direct place naming, and an
  expandable accuracy/motion explanation. No invented history or precision.
- Layers/settings, named-place listing, offline maps and sensor-sheet chrome use shared components.
  Offline progress, readiness, pause/resume, bounds, removal confirmation and network preference
  retain their existing repository behavior. Sensor experiments and permission checks are unchanged.
- Header and summary heights are bounded for short/large-text displays; map controls use a compact
  row when a column will not fit. Attribution remains outside the summary's scrolling content.
- Native Android system appearance, insets, permissions, back and sheet behavior are retained.
  Selection/disclosure transitions use Compose's system-controlled animation timing.

## Local verification

Command:

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease :app:lintDebug
```

- 103 local tests passed: the previous 100 behavior tests plus three foundation tests for
  body/secondary/action/button contrast (at least 4.5:1 for tested combinations), shared geometry
  and tabular typography. Lint has zero errors and 37 existing warnings.
- Debug APK and unsigned shrunk release APK build. Release signing is still a separate setup gate.
- Six new `AtlasComponentsTest` device tests compile: selected tabs, full-row switch semantics,
  48dp disabled controls, empty-state/detail actions, 1.5x text with actual-coordinate fixtures,
  and sheet scrolling/dismiss. Fixtures are confined to tests, never runtime data.

## Pending device acceptance

No Android device, AVD or installed system image was available for this port. The user chose to
connect the HONOR phone later. **The new UI was not installed, visually checked or device-tested.**
Previous map/offline device results do not validate the changed UI.

On reconnect, preserve all data and use `adb install -r` for the debug app and test APK. Run the
new component tests plus existing theme/native-map/offline tests. Manually inspect both appearances,
large text and landscape; check all range controls, map gestures, Location details, naming/editing,
sheet scrolling/back/close, and real offline-pack controls. Do not delete history or remove the
user's downloaded map just to test UI. Restore any temporary system appearance/text-scale changes.
The disconnected outdoor GPS walk remains a separate outstanding offline-tracking acceptance gate.
