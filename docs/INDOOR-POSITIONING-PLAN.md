# Automatic room detection: hardware pilot

## Scope and accuracy boundary

Heatmark should eventually distinguish `House / Bedroom` from `House / Workroom` automatically. This is a planned capability, not implemented room detection. There is no manual room picker and no synthetic room history.

More decimal places do not improve GPS accuracy. Phone GPS cannot promise millimeter accuracy or a correct room every time. Android's reported horizontal accuracy is a statistical estimate, not a guaranteed boundary. The app retains actual coordinates and accuracy separately from its approximately 110m heat grid.

## Hardware candidates

| Candidate | Platform capability | Pilot implications |
|---|---|---|
| UWB | Android describes approximately 10cm device-to-device ranging on compatible hardware. Ranging is not an absolute indoor position. | Preferred candidate to evaluate for adjacent rooms. Confirm the actual phone, vendor anchor protocol, compatible Android SDK, session roles and background behavior before buying hardware. |
| Wi-Fi RTT | Android describes typical 1–2m positioning with ranges to three or more compatible access points whose positions are known. | Potential fallback for room-scale areas, but narrow rooms and shared walls can be ambiguous. Background ranging is throttled; it is not an always-on guarantee. |

Sources: [Android UWB](https://developer.android.com/develop/connectivity/uwb), [Android Wi-Fi RTT](https://developer.android.com/develop/connectivity/wifi/wifi-rtt), [GPS accuracy](https://www.gps.gov/gps-accuracy-0), [Android Location accuracy](https://developer.android.com/reference/android/location/Location#getAccuracy()).

## Proposed pipeline

1. Survey the floor plan and define a local meter-based coordinate frame per building and floor. Register room polygons, doorways and anchor coordinates. Keep this configuration local.
2. Collect time-stamped real ranges from calibrated anchors. A pilot should start with at least three non-collinear anchors for a constrained 2D floor, preferably four or more for redundancy; placement and geometry must be tested in the actual building. Multi-floor/3D positioning needs a separately validated arrangement.
3. Estimate position and uncertainty, rejecting stale, invalid or inconsistent ranges. Monitor line-of-sight, wall interference, anchor coverage and measurement quality. Do not substitute a fabricated position when a range fails.
4. Classify a room only when the validated confidence region fits inside that room. Apply calibrated dwell/hysteresis to avoid oscillation at doorways. Return `Room unknown` for ambiguous boundaries, missing hardware, weak geometry or stale data.
5. Store indoor fixes separately: building/floor ID, local x/y/z, uncertainty, timestamp, source and calibration version. Link them to the parent named place without converting local coordinates to fake GPS coordinates. Room visits use a separate migration and repository from outdoor heat cells.
6. Expose permission, connection, calibration and stale states. GPS remains an estimated outdoor/place fallback, never a room fallback. Stop and delete controls must also govern indoor recording.

## Work required before implementation

Device check on 2026-10-04: the user's HONOR 200 Lite (LLY-NX1) reports Android 16 / API 36. Android feature queries returned `false` for both `android.hardware.uwb` and `android.hardware.wifi.rtt`; neither built-in ranging path is exposed on this phone/firmware. Android version alone does not provide the missing hardware capability. A future pilot would need to evaluate a separate positioning tag/system that supplies real measurements to the phone, or a different compatible phone. No specific hardware kit has been selected or validated.

- Obtain the intended Android phone model and Android version; verify UWB/RTT support on the device and prospective anchors.
- Choose a vendor SDK/anchor kit only after proving Android interoperability and sustained foreground/background collection on that phone. Do not purchase hardware based solely on the quoted platform ranging accuracy.
- Pilot one building and two neighboring rooms. Record independent ground truth at room interiors, walls, doorways and during transitions, with the phone in a pocket and in different orientations.
- Measure position error distributions, room confusion, unknown-rate, transition latency, reconnect behavior and battery cost. Test overnight use, screen off, reboot/first unlock, permission revocation, missing anchors and multiple floors.
- Agree measurable acceptance thresholds from pilot results. A 100% correctness or millimeter-level promise is not an acceptance criterion the current consumer hardware can support.

## Current implementation

The app now supports persistent named outdoor places, raw GPS measurements and estimated accuracy. It has no indoor sensor SDK, calibrated anchors, floor plans, room classifier or room-level history yet. This plan deliberately does not request new hardware permissions or pretend those features already exist.
