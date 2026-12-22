# Tracking acceptance: device checks still required

## Map, appearance and icon verification on 2026-10-05

System-following light/dark appearance, original adaptive launcher artwork, circumferenced halftone visit areas and real-fix movement dots are implemented. **94 JVM tests and all 9 Android instrumentation tests passed** on the HONOR Android 16 phone; debug/release builds and lint completed (0 errors, 29 warnings). See [map feature acceptance](MAP-FEATURE-ACCEPTANCE.md) for native-pixel checks, history preservation and remaining physical walking/endurance gates. Earlier milestone results below are historical.

## Latest sensor implementation verification on 2026-10-04

- Native sensor/radio assistance, calibration/relative path controls, bounded diagnostics, ordered deletion and schema v3 are now implemented. Full scope and remaining gates: [sensor implementation status](SENSOR-IMPLEMENTATION-STATUS.md).
- Local verification: **80 JVM tests passed**, debug APK, unsigned release APK, Android-test APK compilation; lint **0 errors / 25 advisory warnings**. Warnings concern SDK/dependency updates and KTX style suggestions; checked synchronous preference commits are intentional.
- Reviewed generated v2→v3 migration: adds the sensor/radio tables and indices without dropping GPS visits, measurements or names. Both v1 and v2 migration instrumentation tests subsequently passed on isolated data.
- The expanded **five-test Android suite passed twice** on the connected HONOR 200 Lite (LLY-NX1, Android 16/API 36), including after the final unsupported-sensor/accessibility UI changes. Tests include migrations/table isolation, preference persistence and rapid sensor start/pause/drain/deletion, using disposable databases/preferences only.
- Updated the existing app with `adb install -r`, without uninstalling or clearing app data. Opened the real map, observed saved history and fresh GPS recording, and confirmed a foreground location service. An observed fix reported about 2.6m estimated accuracy; this is not a ground-truth error measurement.
- Enabled Sensor assistance and Activity & steps through the UI and granted Android activity permission. The sensor sheet showed recording and changing pose readings. Sustained rates, classification accuracy and compass quality are not accepted by this basic delivery check.
- Device inventory exposes acceleration, orientation/rotation, gravity/linear acceleration, magnetometer, light/proximity, step counter and a vendor-reported gyro stream (`vgyro_whitelist`); physical gyro quality is unverified. **No pressure sensor or timed-step detector is exposed**. Latest UI explains unsupported height/timed-step features and disables stride calibration/relative walks without a detector. Native UWB and Wi-Fi RTT queries again returned `false`.
- After owner unlock, reopened the final build and verified sensor/activity opt-ins persisted, recording/live pose resumed, the foreground location service remained active, and unsupported height/timed-step messages and disabled calibration/walk controls were present.
- Wi-Fi/BLE opt-ins remained off; no personal-history deletion, mock names/surveys, calibration, diagnostic export, survey/beacon acceptance, screen-off/battery run or reboot acceptance occurred. Automatic room detection is still not implemented without the selected external hardware and adapter.
- Initially no device or configured AVD was available; this connected-device follow-up supersedes that test gap. The older two-test result below is retained as historical pre-sensor evidence only.

## Earlier pre-sensor local verification on 2026-10-04

`./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease :app:assembleDebugAndroidTest`

- Passed: 48 JVM tests, debug APK, unsigned release APK, Android-test APK compilation.
- Lint: no errors; 17 advisory warnings for SDK/dependency updates and KTX style suggestions. No dependency/target upgrades were bundled into this feature change.
- Reviewed generated Room v1 → v2 migration: nullable measurement columns and new tables/indexes are added; existing visits are not dropped.
- At the initial build check, no connected Android device or configured AVD was available. Device verification subsequently completed as described below.

## Earlier pre-sensor physical-device smoke checks on 2026-10-04

- HONOR 200 Lite, model LLY-NX1; device-reported Android 16 / API 36, owner profile.
- Updated the existing app with `adb install -r`; no app-data clearing or uninstall was performed. Existing recorded history remained visible.
- Installed the instrumentation APK and ran `am instrument -w -r com.wondr.heatmark.test/androidx.test.runner.AndroidJUnitRunner`: **2 tests passed**. These verify v1 history migration/raw-fix storage/named-place persistence/cascading sample deletion, and tracking-preference persistence. Fixtures were isolated in disposable test databases/preferences, not the user's history.
- Cold launch succeeded. Android reported `LocationTrackingService` as foreground with location service type.
- Visually verified the real map, recorded heat dots, fresh recording state and reported accuracy ring. One observed fix reported approximately 4.8m estimated accuracy; this is not a guaranteed error bound or room-level result.
- Settings opened and showed reboot setup ready. These checks did not change the user's permission choices, restart preference or saved place names.
- Opened the place-naming dialog and verified the name/radius controls; cancelled without saving a test name. User-data naming/deletion acceptance remains separate from the isolated automated persistence test.
- Direct feature queries returned `false` for both `android.hardware.uwb` and `android.hardware.wifi.rtt`. The current phone/firmware does not expose those built-in ranging capabilities.
- Actual reboot recovery, overnight/screen-off endurance, room detection, full gesture coverage, deletion of personal data and all UI edge cases have **not** been accepted. The phone was not rebooted during these checks.

## Device setup

Use a test phone/profile rather than deleting personal history. Install the debug APK, open Heatmark once, grant precise location and notification access, then choose location **Allow all the time** in Android settings. Enable **Resume tracking after reboot** and start tracking. Run `./gradlew connectedDebugAndroidTest` with the device connected to execute migration and preference-persistence tests.

## Acceptance checklist

1. **First launch:** empty install contains no fake heat dots or names. Denied location keeps recording stopped and offers retry/settings. Approximate-only permission must not imply precise positioning.
2. **Screen off:** acquire a real fix outdoors, background the app and turn the screen off. Check new real fixes/visits continue, tracking notification remains, timestamps advance and reported accuracy is visible on reopening. Measure battery cost over several hours.
3. **Reboot while recording:** reboot, unlock once, do not tap Heatmark. Verify the tracking notification and subsequently recorded real samples begin without opening the activity. Verify the powered-off gap is not counted as a visit.
4. **Paused reboot:** pause, reboot and unlock. Recording must remain paused until explicitly started. Disabling reboot recovery must also prevent unattended startup.
5. **Platform limits:** revoke background access and reboot; automatic background start must be refused. Force-stop and battery restrictions may prevent recovery; the app must not claim uninterrupted coverage. Test the intended manufacturer's default and restricted battery modes.
6. **Places:** name actual visited locations; confirm labels appear immediately, persist after process restart and can be renamed/removed. Bad/empty names and radii outside 25–1000m must be rejected. Removing a name must retain visits.
7. **Ambiguity:** overlapping place boundaries, unknown accuracy or a large accuracy disk must not select a place. Historical fixes must be presented as historical/stale, not current proof of presence. No UI may infer a room from phone GPS.
8. **Pause/resume:** rapidly pause/start while fixes arrive. Pause must not generate a new GPS sample; restarting must not count the paused gap or reuse a pre-session cached fix as a fresh observation.
9. **History migration:** run the Android migration test and upgrade a test install with existing v1 history. Retain old durations; grid-only visits must still show unavailable original precision.
10. **Deletion:** on disposable test data, confirm history deletion removes visits, raw fixes and names together and leaves tracking paused after restart. Cancel must preserve them. Check concurrent location callbacks cannot restore deleted records.
11. **Map/UI:** test names, accuracy ring and controls on the intended phone at large text size, with the keyboard open and in portrait/landscape. Verify gestures still work, sheets scroll, attribution stays visible and source updates do not reset the camera.

Room-level acceptance belongs to the separate [indoor hardware pilot](INDOOR-POSITIONING-PLAN.md). Record phone model, Android version, permissions, battery mode, actual outcomes and failures before calling these features production-validated.
