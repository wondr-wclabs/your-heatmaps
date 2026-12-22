# Heatmark

Heatmark is a native Android app that maps the time you spend at different locations. Its full-screen map follows device light/dark mode and uses MapLibre Native with real OpenFreeMap vector tiles, a halftone geographic texture, and visit areas from local Room history. It has no accounts, backend, analytics, or history-upload service.

## Map experience

- Pan, pinch zoom, double-tap zoom, quick zoom, rotation, tilt, and momentum are enabled.
- Floating controls provide zoom, recenter on the last location, reset north/tilt, layers, and settings.
- Today, 7 days, and All time filter recorded visits by the device's local calendar.
- Each recorded geographic cell is a 49-dot halftone area with a circumference (about 56m radius). This is the heat grid's visual footprint, not a measured building boundary, GPS uncertainty or room detection. All 49 glyph dots represent one cell and do not add observations or time. Fixed dwell bands: under 15 minutes, 15–60 minutes, 1–2 hours, 2–4 hours, and over 4 hours.
- Tap a visit area to inspect duration, grid center and the latest actual coordinates/accuracy when available.
- Blue movement-path dots are actual recorded GPS fixes with conservative displacement evidence. Stationary jitter, poor accuracy, pauses, session changes and gaps must not invent a journey. Layers can independently hide visit areas, movement dots or the halftone texture.
- Name a visited place (for example House, School, Work or Gym), edit its 25–1000m boundary, or remove its name from Settings → Named places. These are user-saved places, not sample data.
- Saved places have mint markers, locally rendered name/radius cards, dashed geographic boundaries and subtle area fills; selected/current estimated places highlight blue. Tap a marker, label or outline to inspect/edit it. These saved radii are not surveyed buildings or location accuracy.
- The bottom card starts compact; tap/swipe up to expand or pull down to collapse. It shows current place, confirmed time and pause/start. The full-screen map has floating cards, without full-width shading or a Recording marker.
- Open **Place history** with the top clock control or from Settings: Today, 7 days, All time, a calendar date, time by place, filterable visit intervals and unassigned recorded time. Native Back returns to the same map camera; no bottom navigation is added.
- Position is blue while fresh and gray when stale. A new install has no heat dots.
- Start/pause requests location permission inline. Permission settings and confirmed history deletion are available from Settings.
- OpenFreeMap, OpenMapTiles, and OpenStreetMap attribution remains visible.

The screen was designed in Subframe and refined in Brilliant, then translated into Jetpack Compose. Design exports are in `design/`. NType82 is bundled for the wordmark; controls and content use Android's sans-serif. There is no bottom navigation. The original colored-dot Heatmark launcher icon includes adaptive, monochrome and legacy assets; regenerate them and `design/heatmark-icon.png` with `python3 scripts/generate_launcher_icon.py`.

## Tracking

A foreground service requests high-accuracy fused locations every 5 seconds, with a 2-second minimum interval. These are requested intervals, not guarantees; high-accuracy tracking increases battery usage. Coordinates are grouped into a three-decimal geographic grid for heat summaries. Same-cell samples extend visits; movement closes one and opens the next. Gaps over five minutes start new visits. Live time is capped at now and at five minutes without a location update. Pausing retains the last location and saves the final interval without inventing a new GPS measurement; restarting never counts the paused gap. Visits are clipped to local calendar boundaries.

Full coordinates, accuracy and timestamps are stored separately from the heat grid. Raw fixes are pruned after 30 days; summaries remain until deletion. Room v6 preserves v1–v5 history and adds real downloaded OSM geography, measured travel pairs and place-boundary/context snapshots. Sessionless fixes cannot become routes or stays. GPS/boundary identification remains an estimate, not certainty or room detection.

### Place history and notifications

A named-place stay requires three distinct actual fixes spanning at least 10 seconds inside one unambiguous saved boundary, no more than 30 seconds apart. Durable stays preserve the name and boundary snapshot at capture, even after renaming or removing the saved place. Only observed time is counted; unknown fixes, pauses, session changes and long gaps break a stay. Overlaps are deduplicated and day edges use the local calendar. The heat grid's last coordinate is never applied to an entire grid visit to invent a precise place stay.

Retained session-backed raw fixes can reconstruct older named-place intervals against **current** boundaries. These rows are visibly labelled **Reconstructed**, separate from saved historical snapshots. Reconstruction considers at most the latest 50,000 fixes in the selected range (plus a 30-second lookback); durable stays are not limited to 30 days. The screen displays up to 1,000 timeline rows while totals include all durable rows in the selected range. Counts are recorded intervals, not exact physical arrival counts.

Settings → **Notifications** controls **Named-place arrivals** and **End-of-day recap**. Arrivals require the same confirmation evidence and suppress repeated same-place alerts until an observed clear exit or another confirmed place. Permission changes and stale GPS replays do not create arrivals. Tracking must be active; the app cannot detect an arrival during a pause or without usable fixes.

The daily report defaults to **22:00, Today so far** in device local time. Settings → Notifications lets users choose any time or the previous completed day. Inexact delivery preserves the scheduled cutoff, and the notification opens that clipped report. Launch/boot/update/time changes recover scheduling; empty days are omitted. Android permissions, channels and battery/force-stop restrictions can delay or prevent delivery. The required ongoing location notification shows current place and confirmed time there, never Recording, with generic public lock-screen content. See [foreground-service requirements](https://developer.android.com/develop/background-work/services/fgs) and [inexact alarms](https://developer.android.com/develop/background-work/services/alarms).

### Smart mapped places and road time (v6)

**Road & travel time** is prominent in the report: deduplicated actual movement intervals, excluding venue stays and gaps. A separate named-road subset uses downloaded OSM lines. Campus context can overlap travel without adding recorded time. Travel is a GPS estimate, not proof that every journey was on a public road. Unknown stationary time is not travel; durable movement survives raw-fix pruning.

Settings → **Offline place names & boundaries** explicitly downloads real OSM names, buildings, roads and areas (1 or 5 km around the map center), including whole enclosing university/school boundaries. Matching works locally/offline afterward; street tiles are separate downloads. A uniquely named POI within an unnamed building may name it; multiple businesses are not guessed. Standalone points show Near but cannot establish building stays. Missing coverage stays unidentified. Downloads are capped at 10 areas, 8 MB and 10,000 features per response; partial/error responses are rejected. Clear/re-download to refresh outdated geography. Personal history is never uploaded.

Saved places can be larger areas/campuses. **Use mapped building** replaces an opted-in saved radius with the downloaded building containing its center, with identical map/timer geometry. Actual outlines remain OSM estimates, not surveyed footprints. Smart presence selects a truly enclosed specific place and adds enclosing area names. Boundary jitter retains Gym rather than Near Gym but pauses unsupported time; repeated clear outside fixes confirm exit and can fall back to campus context. Stale labels say Last at. Captured names, boundaries and context survive renaming/removal.

Public Overpass is used only for explicit bounded downloads, not background reverse-geocoding or an always-on mobile backend. Wider automatic coverage needs a provisioned/self-hosted provider under the [public-instance policy](https://dev.overpass-api.de/overpass-doc/en/preface/commons.html). Public place downloads and street maps survive personal-history deletion; journey legs are deleted with history. See [smart-place/report acceptance](docs/SMART-PLACE-REPORT-ACCEPTANCE.md).

Movement detection requires usable fixes with reported accuracy at most 50m, within the same recording session, at most 30 seconds apart. In a 20-second window, displacement must exceed both 8m and the two reported accuracies plus 3m. Implausible jumps break the window. No interpolated line, sensor estimate or guessed fix is painted as a GPS path. The selected range uses at most the latest 50,000 fixes within raw retention, and the viewport renders at most 1,000 visit areas and 10,000 movement dots. The current motion label distinguishes sensor context from GPS displacement. A physical walk and battery/endurance acceptance remain necessary.

### Automatic restart setup

Open Heatmark once and grant location access. On Android 13+, notification access is requested alongside it. For unattended reboot recovery on Android 10+, select **Allow all the time** for location in Android settings. Settings shows whether this setup is ready and provides a **Resume tracking after reboot** switch (on by default).

Tracking intent survives process death and reboot. Boot/package-update recovery starts the location foreground service after the device's first unlock only if tracking was requested, reboot recovery is enabled and the required permissions are granted. An explicit pause remains paused across restart. There is no tracking while the phone is powered off, before first-time permission setup, or before first unlock. Force-stop, revoked permissions and Android/manufacturer battery restrictions can prevent recovery; uninterrupted tracking cannot be guaranteed. See [Android location foreground-service requirements](https://developer.android.com/develop/background-work/services/fgs/service-types#location) and [Direct Boot](https://developer.android.com/privacy-and-security/direct-boot).

### Automatic indoor positioning

GPS cannot distinguish adjacent rooms reliably, and storing extra decimals does not produce millimeter accuracy. Automatic room detection is planned with compatible, calibrated indoor-positioning hardware; see [the hardware pilot plan](docs/INDOOR-POSITIONING-PLAN.md). No room detection is currently claimed or simulated.

### Sensor assistance

Settings → **Sensors & tracking** now provides explicit, default-off sensor assistance and separate activity/radio opt-ins. Available accelerometer, linear acceleration, gravity, gyroscope, one selected rotation-vector stream, magnetometer, steps, significant motion, pressure, light and proximity are collected by the existing foreground service. Unsupported sensors are not simulated. Inventory lists vendor metadata, registration/delivery health, requested rates and measurement age.

The app shows experimental movement context, magnetic heading, device pose, session-relative steps, weak carry hints and calibrated relative pressure height (not a floor number). Activity denial disables walking/step/path inference; it does not disable GPS. Saver, low battery and thermal limits reduce sensor rates. GPS cadence remains unchanged pending physical validation.

A measured stride calibration allows an explicitly started **30-second local relative walk** with growing model uncertainty. It requires real timed steps and a fresh usable compass. Gaps, stale/disturbed heading, rapid rotations, permission loss and session changes stop it. Estimates live in separate tables and never create geographic heat dots or improve provider-reported GPS accuracy. Calibration assumes a fixed phone-to-walk orientation and expires after 24 hours; this is an experiment, not navigation or room detection.

Optional Wi-Fi context uses fresh passive system results, with an explicit survey-scan request that respects Android throttling. Surveys store locally salted hashes, not SSIDs or raw BSSIDs. BLE uses a configured advertised service UUID, filtered low-power bursts and RSSI-only context—not assumed distance or rooms. A generic Bluetooth tag may be incompatible. Radio evidence expires and ambiguous matches remain unknown.

Optional diagnostic capture is explicitly consented, bounded to 10 minutes/50MB in memory, expires within 24 hours and disappears on process exit. It contains no GPS coordinates/radio identifiers; JSON export occurs only through a user-selected Android document destination. Normal raw sensor streams are never persisted.

Room schema v3 introduced independent sensor sessions, summaries, estimates, calibrations and radio fingerprints; v4 retains them and all earlier history. Summaries/estimates are pruned at 30 days during active collection. See [implementation status and remaining gates](docs/SENSOR-IMPLEMENTATION-STATUS.md) and the [original rollout plan](docs/SENSOR-FUSION-IMPLEMENTATION-PLAN.md).

Confirmed history deletion pauses recording, drains producers and removes visits, raw measurements, named places, durable named-place stays, sensor summaries/estimates, calibrations, radio fingerprints/configuration and in-memory diagnostics, plus arrival/recap notifications and deduplication state. Queued pre-deletion writes cannot restore the data. Removing just a place name retains recorded visits and named-place snapshots.

## Local setup

No map API key is required. Tracking, history, named places and opted-in sensor assistance are device-local and do not require internet. The bundled Natural Earth world overview opens on a first offline launch; it is not a detailed street map.

Settings → **Offline maps** downloads 1, 5 or 10 km-radius local areas around the map center or a saved place. An area must say **Ready offline** before disconnecting. Downloads include vector street detail and font resources through zoom 16; progress survives process exit and can be resumed manually. Keep the app open until downloads complete. Maps are limited to 10 areas, 250 MB per area and 1 GB total, with at least 350 MB free before starting another. These bounds are square geographic coverage around the chosen radius, not a surveyed circle.

When internet is unavailable, Heatmark automatically chooses a completed pack covering the map center, otherwise the coarse overview. **Use downloaded maps only** restricts map networking without changing phone radios or GPS. Detail is available only within saved bounds; viewport edges may extend outside an area. Zooms above 16 magnify the same saved source data rather than requesting finer tiles. Place labels use locally rendered device fonts, not remote glyph requests. Removing map coverage has its own confirmation and does not remove history or names.

Internet is needed for detailed-map/place-data downloads, online browsing and external attribution links. Satellite GPS can work offline but is not guaranteed indoors; offline operation does not improve accuracy or identify rooms. Requests expose the downloaded/viewed area, not recorded history. See [offline-map acceptance](docs/OFFLINE-MAPS-ACCEPTANCE.md). Regenerate bundled geography/styles with `python3 scripts/prepare_offline_assets.py`; provenance is in `app/src/main/assets/heatmark/SOURCES.txt`.

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug assembleRelease
```

## Release signing

Provide these secrets through the build environment or CI:

```text
HEATMARK_STORE_FILE=/absolute/path/to/release.keystore
HEATMARK_STORE_PASSWORD=...
HEATMARK_KEY_ALIAS=...
HEATMARK_KEY_PASSWORD=...
```

Without all four, release artifacts are unsigned and cannot be uploaded to Play. Release builds shrink code and resources.

## Architecture

| Layer | Implementation |
|---|---|
| UI | Compose map, floating sheets and real place-history summary |
| Map | MapLibre Native 13.6.1 + local themed atlas styles, real OpenFreeMap tiles, bundled Natural Earth overview, protected offline regions |
| Tracking | Lifecycle foreground service + Fused Location Provider |
| Storage | Room with schema export, excluded from Android backup |
| State | ViewModel, Kotlin Flow, application dependency container |
| Tests | JVM tests for grid, visits, raw measurements, place matching, reboot policy, accuracy geometry, pause/resume and ranges; Android migration and preference-persistence tests |

## Verification boundary

JVM tests, debug/release compilation, lint and Android-test APK compilation can run without a device. Run `./gradlew connectedDebugAndroidTest` with a connected device for the database migration and persistent-preference tests. Native rendering, touch gestures, real GPS, process restart and reboot/background behavior require Android device acceptance. Building the Android-test APK is not running those tests. The repository does not provision an emulator system image or release signing secrets.

Earlier map/theme/icon evidence is in [map feature acceptance](docs/MAP-FEATURE-ACCEPTANCE.md), offline-map evidence in [offline-map acceptance](docs/OFFLINE-MAPS-ACCEPTANCE.md), and the v5 baseline in [place-history acceptance](docs/PLACE-HISTORY-ACCEPTANCE.md). Current v6 smart-place/report verification and remaining phone/provider gates are in [smart-place/report acceptance](docs/SMART-PLACE-REPORT-ACCEPTANCE.md).
