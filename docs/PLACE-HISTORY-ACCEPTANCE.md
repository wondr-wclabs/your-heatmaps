# Place history, saved areas and alerts — 2026-10-05

This is the **v5 baseline evidence**. Current v6 geometry, smart presence, road time, configurable report scheduling and verification are documented in [Smart place/report acceptance](SMART-PLACE-REPORT-ACCEPTANCE.md); they supersede the radius-only and 00:05 behavior below.

## Implemented

1. Compact bottom summary by default; tap/swipe up to expand, tap/pull the header down to collapse. Status and pause/start stay accessible. Quiet Atlas spacing/surfaces and system light/dark are reused, with no bottom navigation.
2. Named-place arrival alerts from three distinct accurate session-backed fixes spanning at least 10 seconds. Unknown/overlapping fixes do not guess. Freshness and persistent same-place suppression prevent normal replay/restart spam; an observed clear exit or different confirmed place permits another alert.
3. Saved places use local name/radius cards and mint markers. Tap marker/card/outline for edit/history actions. Named places list includes Show on map.
4. Geographic dashed circumference and subtle fill use the configured 25–1000m saved radius, with blue selection/current estimated-presence emphasis. These are saved areas, not surveyed building boundaries or GPS uncertainty. Viewport caps at 1,000 named areas.
5. Local previous-day recap targeted around 00:05 with an inexact alarm, rescheduled after boot/update/clock/timezone changes and recovered on application launch. Notification permission and channel/battery restrictions apply; delivery cannot be guaranteed at that exact time. Empty days do not generate fake summaries.
6. Dedicated Place history page: Today / 7 days / All time, calendar day, previous/next day, time by place, filtering, recorded intervals and honest unassigned time. Notifications open the relevant day; native Back restores the map camera.

## Data and privacy decisions

- Room v5 auto-migrates v1–v4 without destructive fallback. `place_stays` keeps original name/location/radius/session snapshots and observed start/end timestamps. Name removal does not delete these snapshots.
- Named-place time ends at the last actual fix. Uncertainty, pauses, session changes and gaps over 30 seconds break capture. Grid-only history cannot identify a precise named place.
- Persisted stays win over older raw-fix reconstruction. Reconstructed rows use current boundaries and are labelled accordingly; retained session evidence is required. Raw fixes remain under the existing 30-day retention and latest-50,000 range cap. A 30-second query lookback supports midnight continuity. Durable stays are retained until explicit history deletion.
- Overlaps are deduplicated globally, ranges are clipped to local calendar boundaries, and totals do not extrapolate active stay time. Named totals cannot exceed the union of recorded grid and named intervals. Recorded interval count is not an exact physical arrival count.
- The timeline shows the latest 1,000 matching rows; totals include every durable row in the range. Selecting a day narrows the list. Reconstruction limits and missing/unassigned time are visible.
- Capture, labels, history and alerts are device-local and offline-capable. No server, geocoding or sensor-generated GPS fixes were added. Existing offline map coverage limits still apply.
- Private notification content can contain place names. A generic public version redacts names for the lock screen; explicit immutable PendingIntents open the summary page. Recap receiver is not exported and requests no exact-alarm permission.
- Confirmed history deletion includes place stays, alert deduplication state and existing place/recap notifications, while retaining downloaded maps.

## Local verification

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease :app:assembleDebugAndroidTest :app:lintDebug
```

- 133 JVM tests pass (30 added for confirmation, freshness, deduplication decisions, pauses, overlaps, midnight clipping, reconstruction, retention caps and DST recap scheduling).
- Debug APK and minified release APK build. Release remains unsigned without the existing signing environment secrets; this is not Play-release approval.
- Android test APK compiles with 22 device test methods, including five new panel/history/migration/native-map cases. Compilation is not execution.
- Lint: 0 errors, 46 warnings (dependency/target updates and Kotlin convenience suggestions, including existing warnings). No baseline or error suppression was introduced for notification permission.

## Device acceptance remains pending

The user deferred reconnecting the HONOR 200 Lite. This implementation was not installed or visually exercised on the phone. Earlier successful device results apply to earlier code, not these new features. No emulator was provisioned, no personal database was cleared and no radios were changed.

When the phone is available, retain its data and:

1. Install with update semantics and run the device tests (isolated databases/fixtures only). Confirm v4 → v5 keeps real visits, names, sensor/radio data and map downloads. Reopen Place history and verify captured snapshots after pause/restart/rename/removal.
2. Exercise panel tap, swipe-up/pull-down and pause/start, at normal and large font sizes, in both system themes. Confirm standard map gestures remain available around the panel.
3. Inspect and tap saved markers/cards/dashed boundaries at different zooms/bearing/tilt, offline and online. Check real saved radius against known landmarks without calling it surveyed accuracy. Back from history must preserve camera.
4. Walk out of and into a named area outdoors with tracking active and notifications allowed. Confirm no repeated stationary alert; verify uncertainty/overlap and paused tracking do not create arrivals. Repeat with denied notifications: tracking/history should still work.
5. Keep a real recording across midnight. Check the previous-day page's clipped totals and the eventual recap, including notification tap routing while history is already open. Validate Doze/reboot/timezone behavior and channel-disabled cases without promising exact 00:05 delivery.
6. Compare time-by-place totals with recorded intervals; unknown time must remain unassigned. Newly captured stays should be Recorded; old matched fixes should say Reconstructed. A day with no evidence must remain empty.
7. Verify a fully disconnected outdoor walk separately. Detailed offline maps still require a completed local-area download; app compilation or map-only offline tests do not prove disconnected GPS reception.

References: [Android notification permission](https://developer.android.com/develop/ui/compose/notifications/notification-permission), [Android inexact alarms](https://developer.android.com/develop/background-work/services/alarms).
