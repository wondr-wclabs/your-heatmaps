# Heatmark UX Contract

## Screen

- Map-first app with floating controls and a compact dwell summary, expanded by tap/swipe up and collapsed by tap/pull down. Pause/start and recording freshness remain accessible while collapsed.
- No bottom navigation, profile, accounts or fake activity. A dedicated Place history screen opens from the clock control, Settings, or a notification; native Back returns to the map and preserves its camera.
- Settings and Layers open native sheets; tapping a visit area opens details. Named-place markers, label cards and dashed boundary outlines open place actions.
- Device light/dark mode updates all UI surfaces, the map style and system-bar icons without resetting the map camera or tracking.
- Distinct accessible controls with at least 48dp touch targets.
- Quiet Atlas shared components keep native Android behavior: selected range tabs, full-row switch targets, scrolling expanded sheets with explicit close actions, and large-text wrapping. The live dwell card's Location details disclosure shows accuracy and motion without changing recording state.
- Standard map gestures remain enabled. Data updates do not reset the camera after its initial location is established.

## Tracking and data

- Start requests foreground location inline; granted permission may start tracking on launch unless explicitly paused. Pause/start intent persists across process death and reboot.
- Background location is managed in Android settings. Notifications can be requested inline on Android 13+, with channel/permission management available from Settings.
- Reboot recovery is optional and requires background location on Android 10+, first unlock, and prior permission setup. Explicit pause overrides reboot recovery. Force-stop and device restrictions remain outside the app's guarantee.
- Service state, GPS freshness and map loading are distinct.
- Visit areas represent recorded dwell time in three-decimal geographic cells (approximately 110m latitude). A circumference and 49 halftone glyph dots visualize one recorded cell, not 49 measurements or a measured building boundary.
- Movement-path dots represent actual usable GPS fixes, never interpolated locations or sensor dead reckoning. Motion requires displacement beyond the two reported accuracies plus a margin; jitter alone is not a journey. New session markers, gaps over 30 seconds, poor fixes and implausible jumps break inference. Legacy fixes without session markers do not imply reconstructed routes.
- Path range uses the latest 50,000 raw fixes within 30-day retention; the viewport caps 1,000 areas and 10,000 movement dots. Layers and explanatory copy expose these distinctions and limits.
- Today and 7 days use local calendar boundaries; All time uses stored history.
- Future, negative and overlapping intervals do not inflate totals.
- Live time is capped at five minutes without a GPS update.
- Pause retains the last location and saves the final interval. Resuming does not count the paused gap.
- Full raw coordinates and reported accuracy are stored separately from the heat grid. Raw fixes older than 30 days are pruned when new fixes arrive; summaries and last real fixes remain until deleted. Legacy grid-only history must not imply precision it never recorded.
- Users can name visited places and edit/delete their boundaries. Live place identification is an estimate only when the reported accuracy disk fits inside one unambiguous boundary; unknown or overlapping fixes must not guess.
- Saved places use local name/radius label cards, mint markers, real geographic-radius dashed outlines and subtle fills; selection/current estimated presence highlights blue. Boundaries are user-configured areas, not surveyed buildings or GPS accuracy. The viewport limits named areas to 1,000.
- Named-place arrival and capture require three distinct session-backed fixes spanning at least 10 seconds, with no gap over 30 seconds. A clear exit also requires repeated accurate fixes; uncertainty is not an exit. Arrival alerts suppress repeated same-place confirmations across pauses/restarts until an observed exit or another confirmed place. No arrival is inferred while tracking is paused, the device is off, or fixes are unavailable.
- Room v6 preserves earlier history and adds real OSM geography/coverage, durable moving pairs and boundary/context snapshots. Time ends at the last supported fix. Boundary jitter retains identity but pauses unsupported time; gaps/sessions break continuity. Renaming/removal retains snapshots.
- Place history exposes Today, 7 days, All time, individual dates, time by place, a place filter and visit intervals. Totals deduplicate overlaps and clip at local day edges. Unassigned recorded time remains visible; record intervals are not guaranteed physical arrival counts.
- Older retained session-backed fixes can be reconstructed against current boundaries, separately labelled. Only the latest 50,000 retained fixes per range are considered, with a 30-second lookback for midnight continuity; legacy grid-only/sessionless data cannot become precise named-place history. Durable stays are not subject to raw retention. The timeline shows up to 1,000 rows while totals include the full durable range.
- Report time is configurable (default 22:00, Today so far); previous completed day is optional. Inexact delivery retains the chosen cutoff and opens its clipped report. Android permissions/channels/battery restrictions may delay/prevent delivery. Empty days do not generate fake reports. The ongoing private notification shows place + confirmed time, never Recording.
- Smart presence chooses a truly enclosed specific place and adds enclosing area names. Boundary noise does not rename Gym to Near Gym or add time. Opted-in mapped buildings replace saved radii; map/timer share geometry. Point-only POIs never establish building stays.
- Offline names/boundaries are bounded explicit real-OSM downloads, separate from street tiles; matching stays on-device. Missing data/overlapping businesses remain unidentified. Public Overpass is not an always-on app backend; personal history is never uploaded.
- Reports show measured travel, a named-road subset and unassigned time. Venue stays/gaps are excluded; campus context may overlap travel without increasing recorded time. Travel is not proof of public-road usage. Lists show at most 200 travel groups/1,000 place intervals while totals include all eligible stored data.
- The map fills the entire screen behind floating controls/cards, without full-width shading or a recording marker.
- Phone GPS does not identify rooms. Automatic indoor positioning is a hardware pilot plan, not a shipped room detector or a manual picker.
- Confirmed history deletion pauses tracking, waits for the final write and removes local visits, raw fixes, named places and durable place stays, plus notification history/deduplication state. Removing a name alone retains visits and recorded snapshots.

## Async and failure states

- The displayed duration updates every second; GPS requests target 5-second intervals with a 2-second minimum. Delivered rates and accuracy depend on the device and environment; battery cost requires physical-device validation.
- Permission denial offers retry or Android settings.
- Map errors expose Retry; storage failures expose an error.
- Android may limit service lifetime or background access; uninterrupted tracking is not guaranteed.

## Privacy

- Room history stays on the device and is excluded from Android backup.
- OpenFreeMap can observe tile requests for the viewed area.
- Recorded visits are not sent to the provider or any backend.
- Arrival/recap notifications use a generic public lock-screen version; private expanded notification content can include place names. Notification taps open the relevant day rather than exporting history.
- OpenFreeMap, OpenMapTiles and OpenStreetMap credits remain visible and linked.

## Offline contract

- Room tracking/history, named-place editing, sensor assistance and map controls must not require internet. GPS freshness and reception remain explicit, not guaranteed.
- Ship real coarse world geography and local styles for a cold offline launch. Do not substitute fake visit/path data or claim street detail before downloading it.
- Local areas around the map center or named places are explicit downloads, with resumable progress, bounds, zoom limits, readiness and storage/error states. A precise full native resource count is required before marking a pack ready.
- Choose a covering complete pack when offline; use the bundled overview when the map center is outside saved coverage. Higher camera zoom magnifies saved tiles; it does not add detail. Viewport edges may be outside pack bounds. No silent claim of worldwide street coverage.
- The downloaded-maps-only preference affects MapLibre networking, never phone radios, GPS or sensor collection. Personal labels render using local fonts.
- Pin downloaded styles to their tile edition. Protect region resources from ambient cache eviction. Removing maps requires confirmation and retains tracking history; deleting history does not delete map packs.
- Downloads may pause when the app process exits; users keep the app open until ready and manually resume interruptions. No unattended download-worker promise.
- External attribution links open a browser and need connectivity. Legal credits and world-map provenance are bundled locally.
