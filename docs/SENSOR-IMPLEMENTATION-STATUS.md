# Sensor implementation status

Date: 2026-10-04. Native Kotlin implementation; no production mock feeds, synthetic rooms, cloud services or vendor SDKs.

Update 2026-10-05: schema v4 adds nullable recording-session markers for actual-GPS movement dots while preserving the sensor tables and earlier history. Current map/theme/icon verification: [map feature acceptance](MAP-FEATURE-ACCEPTANCE.md). The v3 and five-test results below describe the earlier sensor milestone, not the latest test count.

## Delivered software

| Plan stage | Implementation | Verification boundary |
|---|---|---|
| M1 capabilities | Runtime sensor/default inventory, vendor metadata, registration/delivery/age, unsupported/denied states, independent default-off opt-ins | HONOR inventory checked; live changing pose observed; sustained delivery/rates not accepted |
| M2 lifecycle/data | Service-owned registrations, copied arrays, bounded 256-input queue, monotonic per-source/session gates, generation invalidation, ordered drain/delete, Room v3 auto-migrations from v1/v2 | All five instrumentation tests passed on HONOR, with isolated databases/preferences |
| M3 features | Conservative experimental motion, step counter/detector reconciliation, gravity separation, selected pose path, gyro turn-quality checks, magnetic rejection, relative pressure height, weak light/proximity hints | JVM policy/estimator tests pass; thresholds not physically accepted |
| M4 paths/power | Explicit calibrated local walking experiment, 30s cutoff, uncertainty growth, no geographic output; saver/thermal/battery sensor rate limits | GPS stays at 5s observation cadence; adaptive GPS and derived step fallback deliberately withheld pending labeled validation |
| M5 radios | Optional passive Wi-Fi results, explicit throttled scan request, salted local surveys/ambiguous matching; configured service-UUID BLE scan bursts and expiring RSSI evidence | No real survey/beacon was available for acceptance; RSSI never supplies coordinates or an asserted room |
| M6 indoor hardware | Vendor-provider contract and independently tested surveyed-polygon/uncertainty/hysteresis classifier | **No hardware adapter, anchor survey, floorplan setup or automatic room feed implemented**; HONOR feature queries again returned no native UWB/RTT |
| M7 validation | JVM tests, isolated Android migration/preferences/lifecycle tests, debug/release/test APK builds, lint; explicit consented bounded diagnostic export | Physical rates, carry styles, vehicle/stairs, screen-off/endurance, reboot and hardware accuracy still require acceptance |

The registry/collector/coordinator live in `sensors/`; pure positioning contracts/estimators plus real optional radio collection live in `positioning/`. Room stores estimates separately from `location_samples`. UI lives in `ui/SensorsUi.kt` and `ui/RadioUi.kt`, reached from map Settings. The existing service/boot permission rules still control unattended tracking; no new permission is requested during boot.

### Calibration and degraded modes

- Optional motion/step tracking requires its own opt-in plus Android activity permission. Denial does not cause accelerometer walking inference as a workaround. GPS-derived `moving unknown` can still be shown.
- Session counters discard their first aggregate value as a baseline. Delayed totals reconcile counts but never produce timestamped steps. Stride calibration uses actual detector events, requires at least ten steps over an independently measured route and a fixed phone-to-walk orientation. A missing detector disables the path; an unvalidated software step detector was not substituted.
- One rotation-vector implementation is chosen. Gravity/linear streams are not counted as independent confidence votes alongside their physical dependencies. Magnetic heading is not geographic north. Game rotation supplies pose, not absolute heading. Rapid rotation and lost compass quality stop a path.
- Pressure zeroing needs fresh pressure and sustained stationary evidence. The zero remains session-local; weather/HVAC drift can change relative height. No floor is inferred.
- Relative paths are displayed as local E/N distances in the sensor sheet, not map coordinates. There is no guessed geographic origin or estimated map-dot layer. Uncertainty is a provisional model estimate, not an experimentally proven bound.
- All continuous listeners/scans stop on pause; producer drains precede deletion. Deletion also invalidates queued named-place saves and blocks starts while deletion runs. Reopening settings without changed preferences/permissions does not unnecessarily reset the sensor session.
- Wi-Fi surveys require three distinct fresh signals. Results older than 30s and close/ambiguous fingerprint scores are unknown. BLE requires a beacon actually advertising the configured service UUID; standard manufacturer-data-only iBeacon packets are not supported by this initial filter. It is context only, not indoor positioning.
- Sensor summaries/estimates persist at bounded rates and prune beyond 30 days. Raw diagnostic clips exist only in bounded memory; exporting makes a separate user-owned file that history deletion cannot erase.

## Local verification

Latest local run: **80 JVM tests passed**; debug, unsigned release and Android-test APK builds passed; lint **0 errors / 25 advisory warnings** (SDK/dependency updates and KTX suggestions). The generated v2→v3 migration adds tables/indexes without dropping existing GPS/name tables. Separate physical-device results are below; build success alone is not sensor-delivery evidence.

Run:

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease :app:assembleDebugAndroidTest
```

JVM coverage includes old GPS/place/grid behavior, session timestamps, denied activity, counter reset/reconciliation, smooth vehicle veto, stillness/walking hysteresis, pressure/carry/magnetic quality, local path cutoff/drift, surveyed-room ambiguity/staleness/repeated fixes, salted radio matching, diagnostic limits and queued place-save deletion races. Synthetic fixtures exist only under test sources.

## Physical-device follow-up on 2026-10-04

- Reconnected HONOR 200 Lite, LLY-NX1, device-reported Android 16/API 36. Updated the existing app with `adb install -r`; installed the test APK with `-r -t`. No uninstall or app-data clearing was performed.
- **All five Android tests passed twice**, including after the final UI changes: v1 migration, v2→v3 preservation/table isolation/cascades, tracking preferences, sensor/radio opt-in persistence, and rapid sensor start/pause/drain/deletion. Fixtures use disposable databases/preferences, not personal history. These lifecycle tests do not establish sustained sensor delivery or full live GPS deletion acceptance.
- The app opened with saved history visible and real GPS recording. Android reported the tracking service as a foreground location service. One fix reported about 2.6m estimated accuracy, not a measured error bound.
- Enabled Sensor assistance and Activity & steps through the app; granted Android physical-activity permission using the native dialog. The sensor sheet showed recording and changing phone-pose values. This is a basic delivery smoke check, not a measured motion/compass accuracy test. Wi-Fi/BLE collection remained off; no surveys, beacon configuration, calibration or diagnostic exports were created.
- Inventory exposes acceleration, gravity/linear acceleration, rotation, magnetometer, light/proximity, a step counter and a vendor-reported gyro stream (`vgyro_whitelist`). This does not independently establish a physical gyro or its quality. **No pressure sensor or timed-step detector is exposed**. The UI now explains those limitations and disables detector-dependent stride calibration/relative walks. Aggregate step counts cannot replace timed events.
- Feature queries again returned `false` for native UWB and Wi-Fi RTT. Automatic rooms still require a selected external hardware kit, surveyed boundaries and an implemented adapter.
- After owner unlock, reopened the final build and verified both sensor/activity opt-ins remained enabled, recording/live pose resumed, and the unsupported pressure/detector messages and disabled calibration/walk controls appeared. The foreground location service remained active. No personal history deletion, reboot, labeled walking/vehicle/stairs trial or screen-off endurance test was performed. Release signing remains external; the local release APK is unsigned.

The initial implementation run had no connected device or configured AVD; the physical follow-up above supersedes that installation/test gap. Neither passing tests nor this smoke check establishes battery, ground-truth accuracy or production readiness.

## Remaining acceptance and hardware decisions

1. Installation, the five automated device tests, persisted opt-ins and unsupported-sensor UI inspection are complete. Complete Settings → Sensors & tracking enable/disable, deny/revoke activity access, actual rates/age, pause, and diagnostic export/discard acceptance. Measured stride calibration requires a different device exposing timed step events; it is unavailable on this HONOR.
2. Use disposable test data to validate full deletion under live GPS/sensor callbacks and immediate restart attempts. Do not delete personal history to run this check.
3. Independently label held/pocket/bag movement, vehicle travel and stairs; measure unknown coverage and classification errors. Screen off for several hours, compare battery with GPS-only, test low battery/thermal/saver profiles. Device restrictions can interrupt callbacks; no universal background delivery is claimed.
4. Confirm reboot after first unlock resumes only enabled/granted modules and paused reboot stays paused. Rebooting a personal device requires the owner's explicit agreement. Revalidate package updates, permission revocation and process death.
5. Choose an actual indoor-positioning kit with a proven local coordinate SDK/protocol, survey anchors/floorplans and calibrate room boundaries. Only then implement its adapter/setup and validate independent room ground truth. Neither the pure provider interface nor a BLE fingerprint is a working hardware room feature.
6. Only after the labeled validation gates from the original plan pass should automatic GPS interval reduction, accelerometer-derived step fallback or stronger room/context claims be added. Sign and accept the release separately.

Android contracts rechecked during implementation: [sensor availability/lifecycle](https://developer.android.com/develop/sensors-and-location/sensors/sensors_overview), [motion sensors and step permissions](https://developer.android.com/develop/sensors-and-location/sensors/sensors_motion), [sensor timestamps](https://developer.android.com/reference/android/hardware/SensorEvent#timestamp), [Wi-Fi scan rules](https://developer.android.com/develop/connectivity/wifi/wifi-scan), [Bluetooth permissions](https://developer.android.com/develop/connectivity/bluetooth/bt-permissions). BLE location-derived scans intentionally do not declare `neverForLocation`.
