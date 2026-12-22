# Heatmark: sensor-assisted tracking implementation plan

Date: 2026-10-04. This document is the original implementation roadmap. Phone/software implementation has since started; see [current implementation status and verification gates](SENSOR-IMPLEMENTATION-STATUS.md). Hardware pilot and production acceptance are not complete.

## 1. Outcome and scope

Use every **relevant, available and permission-approved** signal to improve movement awareness, tracking efficiency and, with calibrated indoor references, automatic room recognition. Do not run every sensor continuously merely because it exists.

Quality priorities, in order:

1. Truthful measurements and uncertainty: no guessed room presented as fact, no estimates passed off as provider fixes.
2. Reliable lifecycle and local-data protection: preserve pause intent, reboot rules and existing history.
3. Battery-aware collection and responsive UI: bounded work, adaptive sampling and visible degradation.

The intended device is a HONOR 200 Lite, LLY-NX1, previously verified on Android 16 / API 36. Previous device queries returned `false` for UWB and Wi-Fi RTT. The phone is disconnected at plan creation, so its motion/environment sensor inventory is **unverified**. Android version or marketing names must not substitute for runtime enumeration.

This plan covers accelerometer, gyroscope, gravity/linear acceleration, orientation/rotation vectors, step detection/counting, significant motion, magnetometer, pressure, light/proximity, existing fused location, optional Wi-Fi/BLE context, and an external indoor-positioning adapter. Cameras, microphones and biometrics are not continuous tracking inputs. Unrelated temperature/humidity sensors are inventoried but not collected without a validated positioning use.

Consumer motion sensors alone cannot provide a stable absolute room position. Automatic room recognition remains a calibrated hardware/reference pilot, not a millimeter or 100% guarantee. Configuration of room names/floor plans is allowed; there is no manual current-room picker.

## 2. Existing integration boundaries

Current implementation is a local-first Kotlin/Compose application, not a cloud service:

- `service/LocationTrackingService.kt`: location foreground service, requested 5s/2s location cadence and lifecycle ownership.
- `service/TrackingPreferences.kt` and `TrackingBootReceiver.kt`: persistent start/pause, first-unlock/background-permission restart checks.
- `data/LocationRepository.kt`: real provider measurements and geographic dwell visits, serialized writes and 30-day raw-fix pruning.
- `data/db/HeatmapDatabase.kt`: schema v2, actual fixes, visits and named places.
- `YourHeatmapsApplication.kt`: dependencies and application state.
- `ui/DwellViewModel.kt`, `MapScreen.kt`, `HeatmarkMap.kt`: UI state, real geographic map and accuracy presentation.

Keep these boundaries. No backend, accounts, sensor uploads, navigation redesign or new map provider is necessary. Existing approximately 110m heat cells remain geographic summaries; they are not room boundaries.

## 3. Signals, intended use and fallback

All rows are conditional on runtime availability. The collection cadences are **initial engineering proposals**, not platform delivery guarantees.

| Input | Planned use | Collection starting point | Missing/unreliable behavior |
|---|---|---|---|
| Accelerometer | Walking/stillness features; step fallback; motion intensity | 25–50Hz moving, 5–10Hz idle if no reliable low-power trigger | GPS-only tracking; motion unknown |
| Gyroscope | Relative turns and orientation stabilization | Up to 50Hz during active movement/calibration; avoid unnecessary duplicate raw listeners | Use supported orientation/geomagnetic fallback; increase uncertainty; disable gyro-dependent path estimation |
| Gravity / linear acceleration | Separate gravity from movement | Prefer an appropriate supported fused stream; otherwise derive an explicitly estimated signal from accelerometer | Mark derived source; never invent physical-sensor support |
| Rotation vector / game rotation vector / geomagnetic rotation vector | Device pose and orientation | Select one suitable orientation path, typically 10–25Hz moving | Relative yaw or heading unknown; no deprecated orientation API dependency |
| Step detector | Timed step events for a relative walking path | Event-driven | If hardware is missing and activity tracking is approved, use validated derived steps; permission denial disables step/path features |
| Step counter | Reconcile missed steps and motion windows | Event-driven, session-relative deltas | No backfill of pre-session steps; no fabricated per-step timestamps from a delayed aggregate |
| Significant motion | Low-power wake/transition hint where supported | One-shot, rearm deliberately | Periodic bounded checks; preserve GPS heartbeat |
| Magnetometer / compass | Magnetic heading and orientation correction | Approximately 5–10Hz while needed | Reject disturbed/unreliable readings; heading unknown; optional magnetic fingerprinting remains a later surveyed experiment |
| Pressure / barometer | Relative height and possible floor transitions | Approximately 1Hz when enabled | Floor unknown; no floor inference from noisy GPS altitude alone |
| Light and proximity | Covered/handheld context and algorithm weighting | On-change / low-rate | Context unknown; never use brightness or proximity as a room identifier |
| Fused geographic location | Absolute geographic fixes and existing history | Keep 5s request initially; trial 15–30s only for validated stationary periods | Stale/unknown state; retain the last actual fix as historical, not newly measured |
| BLE advertisements from configured beacons | Calibrated room proximity evidence | Filtered scans, short bursts or supported background delivery; tune to device results | Radio evidence expires; no nearest-beacon certainty or universal meter conversion from RSSI |
| Ordinary Wi-Fi scan results | Optional surveyed signal-pattern context | Prefer passive results; respect system scan budget | Supporting context only; no scan-dependent realtime guarantee |
| External indoor-positioning tag/anchors | Real indoor position in a building-local frame | Vendor-supported measured cadence, proposed >=1Hz pilot | Room unknown on disconnect, poor geometry or stale ranges |

Sensor definitions and optional hardware availability: [Android motion sensors](https://developer.android.com/develop/sensors-and-location/sensors/sensors_motion), [position sensors](https://developer.android.com/develop/sensors-and-location/sensors/sensors_position), [environment sensors](https://developer.android.com/develop/sensors-and-location/sensors/sensors_environment). Pressure-to-altitude conversion is available through [SensorManager](https://developer.android.com/reference/android/hardware/SensorManager#getAltitude(float,%20float)); floor identity still needs a calibrated building reference.

Do not treat software rotation/gravity streams and their underlying physical sensors as independent evidence in the estimator. Record dependencies and select a consistent fusion path. Phone orientation is not automatically body/walking heading, particularly in a pocket or bag.

## 4. Architecture and proposed file ownership

Use a modular native implementation with existing dependency injection and Kotlin Flow. Sensor callbacks must not write directly to Room or cause Compose to redraw at IMU frequency.

```mermaid
flowchart TD
    Cap[Capability and permission registry] --> Collect[Service-owned collectors]
    Collect --> Time[Timestamp alignment and validation]
    Time --> Features[Motion, pose and context features]
    Features --> Fusion[Bounded estimator with uncertainty]
    Indoor[Configured indoor references / hardware adapter] --> Fusion
    GPS[Actual fused-location fixes] --> Time
    GPS --> Existing[Existing geographic repository]
    Fusion --> Derived[Separate estimates and room repository]
    Existing --> UI[ViewModel and map / settings]
    Derived --> UI
    Policy[Pause, sampling and battery policy] --> Collect
    Policy --> GPS
```

Proposed ownership below describes implementation work packages, not a request to spawn agents:

Kotlin paths in this table are relative to `app/src/main/java/com/example/yourheatmaps/`; new test files belong to the matching `app/src/test/` or `app/src/androidTest/` package.

| Work package | New files/modules | Existing touch points |
|---|---|---|
| Capability/lifecycle | `sensors/SensorCapabilities.kt`, `SensorRegistry.kt`, `SensorCollector.kt`, `TrackingCoordinator.kt` | Application container, tracking service/preferences/boot receiver |
| Timing and feature extraction | `sensors/SensorObservation.kt`, `SensorClock.kt`, `MotionClassifier.kt`, `PoseEstimator.kt`, `ContextEstimator.kt`, `FloorEstimator.kt` | Location callback for monotonic measurement metadata |
| Relative positioning | `positioning/RelativePathEstimator.kt`, `PositionQuality.kt`, `PositionEstimate.kt`, `CalibrationRepository.kt` | No direct writes to existing geographic sample DAO |
| Optional radios/hardware | `positioning/BleReferenceCollector.kt`, `WifiContextCollector.kt`, `IndoorPositionProvider.kt`, `RoomClassifier.kt` | Conditional manifest permissions/service type; named-place linkage |
| Persistence | `data/SensorTrackingRepository.kt`, new session/summary/estimate/calibration/room entities and DAOs | Room schema migrations and full-history deletion |
| UI | Sensor status/settings and indoor setup sheets | Dwell ViewModel, MapScreen and separate estimated map layer |
| Verification | JVM algorithm/policy tests, instrumentation migrations/lifecycle tests, physical acceptance scripts and evidence | Existing Gradle checks and device acceptance document |

Keep algorithms platform-independent and deterministic. Platform collectors implement interfaces for testing. Prefer the Android sensor framework and current dependencies; add a vendor SDK only after a compatible hardware pilot. A cloud-dependent hardware system would require a separate privacy/architecture decision.

## 5. Measurement and estimator contracts

### Capability and signal health

- Enumerate `SensorManager.getSensorList(TYPE_ALL)` and individual defaults. Capture type, vendor, version, reporting mode, resolution, minimum delay, FIFO support, wake-up support and advertised power. Validate registration and actual delivery; an advertised sensor can still fail or be unreliable.
- Every collector exposes `unsupported`, `permission_required`, `disabled`, `starting`, `active`, `stale` or `error`. Denial of an optional signal must not disable ordinary permitted GPS tracking.
- Capability enumeration alone does not start sensor recording or radio scans. New sensor/radio assistance defaults off until the user enables it; upgrading an existing GPS user must not silently activate additional collection.
- Normalize units and coordinate frames. Preserve raw measurement provenance separately from derived values. Handle display rotation independently of physical sensor axes; distinguish magnetic heading from geographic north.

### Timing and lifecycle

- Order events by measurement time, not callback arrival. Sensor timestamps share the elapsed-realtime time base; use location elapsed-realtime metadata to align the streams. Keep wall-clock timestamps for calendar/UI purposes. References: [SensorEvent timestamp](https://developer.android.com/reference/android/hardware/SensorEvent#timestamp), [Location time](https://developer.android.com/reference/android/location/Location#getElapsedRealtimeNanos()).
- Give each tracking session a generation ID and boot reference. Never integrate across reboot, pause, permission failure or clock discontinuity. Discard pre-session cached observations and duplicate/out-of-order events.
- Use a dedicated callback thread and bounded queues. Copy sensor value arrays before asynchronous work. Queue overflow, sensor gaps and timestamp discontinuities reduce quality and reset relative integration; they do not imply zero movement.
- Start collectors only after the service is legally foreground and requested by the user. Stop/unregister them and cancel radio scans on pause/error. Old-generation callbacks cannot write to a new session or repopulate deleted data.
- Persist the same pause and restart intent already used by GPS. Boot cannot prompt for new permissions; unavailable optional modules remain disabled. Sleep/event-delivery gaps must not be hidden with invented readings.

### Motion and relative displacement

- First classify only `stationary`, `walking`, `moving_unknown`, `unknown`. Use temporal hysteresis and multiple signals. Smooth vehicle travel can resemble stillness to an accelerometer; geographic speed/displacement vetoes unsafe stationary assumptions.
- Begin in observation mode with existing GPS cadence unchanged. Enable adaptive GPS requests only after labeled physical testing. Motion detection must never permanently shut GPS off or extend dwell past the existing stale-data cap without fresh location evidence.
- Calibrate sensor bias during supported stillness, stride over a measured walk and phone-carry orientation. Store a versioned local calibration profile. An uncalibrated distance remains approximate, not a precise measurement.
- Implement pedestrian dead reckoning using supported step/pose inputs, not naive double integration of raw acceleration. Grow uncertainty with elapsed time/distance and poor heading. Initial prototype cutoff: 30s without a valid position reference, or earlier when validated quality limits are exceeded. Tune this from physical results, not from a claimed accuracy target.
- Keep relative east/north/up displacement in an explicitly anchored local coordinate frame. Without a valid origin/heading, show movement only, not invented absolute coordinates. Re-anchor only with quality-checked real references; reject jumps and handle reacquisition deliberately.
- A sensor-derived or filtered position is a `PositionEstimate`, never a `LocationSampleEntity` provider fix. It must not overwrite the reported GPS accuracy or silently create geographic dwell cells.

### Floor and room inference

- Pressure tracks relative height only after calibration. Weather/HVAC changes, elevators and baseline drift need rejection and independent confirmation. No pressure sensor or valid baseline means floor unknown.
- Light/proximity may influence carry-context confidence but do not detect a room or conclusively prove the phone is in a pocket.
- BLE/Wi-Fi patterns require surveyed references and held-out validation. Signal strength crosses walls and varies with phone placement; do not convert a single RSSI reading into a precise location.
- On this HONOR device, native UWB/RTT providers remain unavailable unless a future runtime check changes. Evaluate configured BLE references or an independent positioning tag/system. A generic Bluetooth tracker is not assumed to export live coordinates or a compatible SDK.
- Indoor fixes use building/floor-local coordinates, uncertainty, age and calibration version. The room classifier requires consistent validated evidence inside a configured room, a transition hold period and explicit stale timeouts. Doorways, overlapping evidence and disconnects return `Room unknown`. Last confirmed room remains historical.
- A proposed pilot target is room updates within 5s of a confirmed transition when reference hardware delivers timely data. This is a test target, not a platform or always-on guarantee. See [the indoor hardware pilot](INDOOR-POSITIONING-PLAN.md).

## 6. Permissions, background operation and consent

Add permissions only with the feature that needs them; do not request a blanket set at first launch.

| Feature | Android 16 plan | Denied/unavailable fallback |
|---|---|---|
| Existing GPS | Retain foreground/background location, notification and location foreground-service setup | Preserve current denial/error UI and reboot gates |
| Accelerometer/gyro/pose/light/pressure | Use supported standard sensor APIs at <=50Hz proposed rates; no high-rate permission | Missing signals disabled; GPS remains available |
| Step APIs | Add/request `ACTIVITY_RECOGNITION` when enabling motion assistance | Disable step, walking/path tracking; keep permitted GPS and independently approved pose/context features |
| BLE room references | Request `BLUETOOTH_SCAN` and location access for location-derived scans; `BLUETOOTH_CONNECT` only when needed for a real connection | Indoor BLE feature off; no room guess |
| Wi-Fi context | Use required Wi-Fi state permissions, fine location and enabled system location for relevant scan APIs; request additional nearby permission only for APIs that actually require it | Wi-Fi context off; no fake scan data |
| Persistent external tag connection | Review actual SDK and `connectedDevice` service requirements before adding that type/permission | Hardware provider unavailable; keep ordinary permitted tracking |

Step permission requirements: [Android step APIs](https://developer.android.com/develop/sensors-and-location/sensors/sensors_motion). Sensor delivery needs foreground operation or a foreground service; listener rate limits apply: [Android sensor restrictions](https://developer.android.com/develop/sensors-and-location/sensors/sensors_overview). Do not claim a health foreground-service purpose for geographic tracking.

Do not reconstruct step/walking histories from raw acceleration as a workaround for activity permission denial or motion-assistance opt-out. Hardware absence and user denial are different states and have different fallback behavior.

Location-derived BLE must **not** declare `neverForLocation`; that assertion would be false. Require explicit indoor-feature opt-in and permissions. See [Bluetooth permissions](https://developer.android.com/develop/connectivity/bluetooth/bt-permissions). Filtered PendingIntent/companion mechanisms may support an actual hardware integration, but do not bypass start limits: [BLE background guidance](https://developer.android.com/develop/connectivity/bluetooth/ble/background), [service types](https://developer.android.com/develop/background-work/services/fgs/service-types).

Wi-Fi scans are rate-limited; consume passive scan completions where permitted and never disable system throttling as a production requirement. Wi-Fi context cannot guarantee realtime room transitions. See [Wi-Fi scanning](https://developer.android.com/develop/connectivity/wifi/wifi-scan).

No permission dialogs on boot, no automatic settings changes, and no promise that force-stop or manufacturer restrictions can be defeated. Validate screen-off operation on the actual HONOR firmware.

## 7. Storage, privacy and battery

### Schema and retention

- Keep existing geographic samples/visits/named places intact. Plan explicit v2 -> v3 migration for tracking sessions, motion summaries, derived estimates and calibration, with nullable provenance additions to old records. Room/floor/anchor records belong to a subsequent migration when hardware scope is fixed.
- Do not fabricate historical sensor readings or enrich old grid-only visits with invented precision. Derived observations may link to a session/actual geographic fix when available; they must not require creating a fake GPS visit.
- Default high-rate raw IMU buffer: memory-only, approximately 60s bounded history. Store motion/context summaries at state changes or about 10s windows, and derived-position changes only at a bounded rate while valid.
- Proposed normal retention: summaries/derived estimates 30 days; existing visit summaries retain current behavior; calibration remains until reset/deletion. Diagnostic capture is explicitly opt-in, expires after a 10-minute recording, is capped at 50MB and purges within 24 hours unless the user explicitly exports it.
- At 150 raw callbacks/second, continuous storage would exceed 12 million events/day. Do not create one SQLite transaction per callback. Use batched serialized writes and a storage quota.
- Full location-data deletion stops/drains the coordinator before one ordered transaction removes GPS history, motion/estimate records, radio fingerprints, rooms, anchors and location-bearing calibration. Avoid lock-order inversions between repository mutexes and Room transactions. Keep recording paused afterward.

### Privacy

- All measurements, calibration and room maps remain on-device and excluded from backup. Do not record neighboring device names or SSIDs in logs. Store only required configured beacon IDs and local salted fingerprint identifiers; treat these as sensitive, not anonymous.
- Diagnostics contain no precise location or radio identifiers by default. Any sensitive QA export needs an explicit user action and redaction controls.
- No always-on camera/microphone, no biometrics for tracking, no hidden uploads and no provider cloud integration without a separate decision.

### Sampling policy

- Balance capability, motion state, screen state, battery/thermal state and user preference. Do not assume a virtual sensor is free; it may keep underlying hardware powered.
- Support standard and battery-saving profiles with visible trade-offs. Keep a geographic heartbeat, and restore moving cadence promptly on validated movement.
- Use batching only within the allowed latency budget. Never hold an unrestricted wake lock just to collect everything; prove sleep behavior before selecting a bounded power mechanism.
- Read existing platform battery/thermal state as operational context, not room evidence. User pause always overrides policy.
- Compare matched screen-off runs against current 5s GPS tracking before claiming savings. Initial regression ceiling proposal: no more than five additional battery percentage points over a matched 24-hour baseline; aim for lower overall drain. Revise profiles or disable an expensive optional module if the device fails the gate.

## 8. UI contract

- Settings gains `Sensors & tracking`: available sensor inventory, active/stale/permission/unsupported status, actual rate, last event age, motion assistance, battery profile and optional indoor setup.
- Main map retains existing layout and actual GPS marker/accuracy ring. Add concise movement status: `Walking`, `Still`, `Movement uncertain`; never show orientation as a measured geographic location.
- Valid relative/indoor estimates, if rendered, use a separate visibly estimated layer and uncertainty treatment. No new heat dots from motion estimates masquerading as recorded geographic visits.
- `House / Bedroom` is shown as an estimated room only after indoor calibration/reference acceptance. Show `Room unknown` or `Indoor reference disconnected` when needed; no automatic room labels before setup.
- UI receives bounded state updates, generally <=1Hz, not every raw sensor event. Handle unavailable sensors, denied permissions, reboot/setup failure, stale estimates, lost hardware and deletion progress.
- Maintain accessible touch targets, readable labels and existing map attribution. Sensor work does not require a full visual redesign or a bottom navigation bar.

## 9. Ordered implementation milestones

Each milestone ends with tests and an evidence note. These are implementation stages, not date/effort promises.

### M1 — Capability registry and truthful settings

Build sensor/radio inventory and health states, clock abstraction, testable collectors and diagnostics UI. Inspect the connected HONOR and record its actual gyroscope, pressure, step, orientation and wake-up capabilities. No tracking algorithm changes yet.

Acceptance: absent/denied sensors do not crash; capability statuses reflect actual API checks; virtual/derived signals are identified; no fake values; existing GPS behavior remains unchanged.

### M2 — Unified lifecycle, permissions and persistence

Add the service-owned coordinator, bounded queues, event validation, generation/session IDs, listener cleanup and v2 -> v3 storage migration. Add contextual motion permission setup and real summary persistence. Integrate pause, reboot and deletion without duplicate collectors.

Acceptance: no sensor writes after a completed pause/delete; restart cannot count paused time or pre-session steps; migrations retain existing v1/v2 data; missing optional permissions degrade safely. Boot permissions and physical reboot still require device testing.

### M3 — Motion, pose, floor and carry context

Implement actual feature extraction, step reconciliation, orientation fallback, disturbance detection, calibrated pressure trends and weak light/proximity context. Keep GPS cadence unchanged in observation mode. Collect explicitly consented physical validation traces.

Acceptance: held/pocket/bag, stationary, walking, running, stairs and vehicle scenarios are evaluated separately. Initial walking/stillness target: >=95% precision with >=90% classification coverage on held-out scripted trials; report unknown rate and all errors. Poor or unavailable heading/floor data becomes unknown. Targets are provisional, not current capability claims.

### M4 — Adaptive tracking and bounded relative paths

Implement calibrated pedestrian dead reckoning, uncertainty growth, reset/re-anchor policies and adaptive geographic heartbeat. Keep raw fixes and estimates separate. Enable per-device/profile only after validating motion and power results.

Acceptance: motion does not fabricate GPS samples, increase reported GPS accuracy or create room claims; tracking gaps remain bounded; constant-speed travel does not disable GPS; estimates stop at quality/time limits. Compare relative path error against independent measured routes.

### M5 — Optional BLE/Wi-Fi reference prototype

Add opt-in filtered radio collection, privacy-preserving local fingerprints, calibration UI and health/permission states. Pilot BLE references in two neighboring rooms; evaluate Wi-Fi only as supporting context. Feature stays experimental until surveyed and validated.

Acceptance: cold start, crossing a wall/doorway, changed phone placement, Bluetooth off, stale scans and missing beacons return appropriate uncertainty. Respect real system scan limits. Do not select a room merely because one radio signal is strongest.

### M6 — Hardware-backed automatic rooms

Select a compatible external system only after confirming its SDK, exported measurements, local operation and sustained Android integration. Add real indoor provider, building/floor calibration, room polygons, uncertainty-aware classification and room history migration. An external tag or a different compatible phone may be needed.

Acceptance: held-out room tests across different days and carry positions. Proposed pilot gates: >=95% precision on classified room observations, >=90% coverage in surveyed room interiors, and transitions within 5s when hardware data is timely. Report doorway/unknown rates separately; do not hide errors by excluding difficult cases. Disconnect/stale/ambiguous input must yield unknown. If the kit cannot meet the agreed gates, do not ship automatic room claims.

### M7 — Device endurance and release hardening

Run all regressions, lifecycle stress, sensor/radio failure, physical screen-off and reboot checks, power/storage profiling and privacy/deletion tests. Reconcile permission/service/store declarations for actual features, sign the release and stage rollout. Keep unsupported/experimental modules capability-gated with user-visible status and a safe GPS-only fallback.

Acceptance: reproducible measured results on the intended HONOR and at least one sensor-limited API-24-compatible test configuration plus API 36. No ANRs/listener leaks/unbounded queues, preserved data, successful pause/deletion, acceptable battery/storage and no misleading room/accuracy UI. Builds are not physical acceptance or store approval.

## 10. Test and release evidence

| Layer | Required evidence |
|---|---|
| JVM | Units/frames, monotonic timing, out-of-order/batched events, step reset/latency, drift cutoffs, disturbed heading, floor uncertainty, sampling hysteresis, queue overflow and missing-capability policies |
| Instrumentation | Registry/permission behavior, registration cleanup, v1/v2 migration preservation, estimate/source isolation, pause/restart, deletion transactions and concurrent callbacks |
| Physical phone | All supported sensors and delivered rates; carry styles; real movement, vehicle/stairs, screen off, thermal/battery modes, revoked permissions, process death, first-unlock reboot and paused reboot |
| Indoor pilot | Independent room/route ground truth, separate calibration/validation data, radio/anchor failures, neighboring rooms/doorways, reconnect and cross-floor conditions |
| Release | Unit tests, lint, debug/release/test APK builds, signed release, documented permissions, reproducible acceptance evidence and staged feature gates |

Synthetic/mock streams are allowed **only in isolated automated tests**. Never seed user history, replay test traces as live movement, or label a simulated device result as a physical acceptance result. Existing device checks are recorded in [tracking acceptance](TRACKING-ACCEPTANCE.md).

## 11. First implementation action and unresolved choices

Start with **M1 then M2**, before attempting room inference or changing GPS cadence. Reconnect the phone to enumerate actual sensors; this does not block writing collectors, pure algorithms and capability tests, but physical sensor availability cannot be asserted until checked.

Remaining choices: indoor building/floor layout, calibration participation, hardware budget/kit/protocol, and approved power/accuracy/unknown-rate trade-offs after pilot measurements. No hardware purchase, cloud service, manual room picker or always-on camera/microphone is authorized by this plan.
