# Smart mapped places, road time and reports — 2026-10-05

## Implemented

- Full-screen MapLibre map, floating Quiet Atlas controls/cards, no full-width shading or Recording marker. Compact bottom card still expands/collapses, with accessible pause/start.
- One shared smart place state drives the map label, confirmed place timer, arrival decisions and ongoing notification. Three distinct accurate fixes over at least 10 seconds establish a boundary; repeated clearly outside fixes confirm exit. Uncertainty retains known identity but adds no unsupported time. Gaps over 30 seconds, session changes, deletions and geometry/name edits invalidate continuity. Stale labels say Last at.
- True boundary nesting selects the specific building with its enclosing campus/area names; unrelated overlapping venues do not invent a hierarchy. Building exit can fall back to campus until the campus itself is clearly exited. Saved places can be marked larger areas/campuses. Opted-in saved buildings use downloaded real geometry containing their center, otherwise their configured radius. Displayed and tracked boundaries agree.
- Explicit local OSM downloads of real names, building footprints, roads and areas; whole enclosing school/university boundaries are requested. A single named point in an unnamed building can supply its genuine map name; multiple businesses never choose one arbitrarily. Point-only features are proximity labels, not proof of a visit. Real mapped venue stays need no personal name.
- Downloaded geography is stored in Room and matched locally/offline. Requests are separate from street-tile downloads, bounded to 1/5 km, 10 coverage records, 8 MB and 10,000 features per response. Partial, timed-out, over-limit and malformed geometry is rejected/skipped safely. Successful geometry/coverage writes are transactional; existing data is retained on failures. Public geography removal does not clear personal history. Clear/re-download to replace stale geography.
- Durable measured movement pairs survive raw-fix retention. Reports prominently show Road & travel time, named-road time and unassigned time. Travel is a conservative GPS movement estimate, not guaranteed public-road usage. Actual venue stays, duplicate spans, missing fixes and invalid sessions are excluded. Campus context may overlap travel but never creates extra recorded time. Display groups never join across gaps, sessions or road-name changes.
- Configurable local report time, default 22:00, **Today so far**, as selected by the user. Previous completed day remains optional. Scheduled cutoffs are stable even if Android delivers late; notification taps open the clipped report, including when the activity is already open. Choosing another date/range returns to normal live history. Inexact alarms recover on launch/boot/update/clock/timezone changes; empty days do not generate made-up reports.
- Ongoing private notification shows current place and confirmed time today, not Recording; refreshes approximately every 15 seconds while the service is running. Public lock-screen content is generic. Stale/uncertain state uses last-confirmed wording; yesterday's time is never labelled today. Android still requires the foreground-service notification.

## Data and privacy

Room v6 auto-migrates v1–v5 without destructive fallback. New tables are `map_places`, `place_coverage` and `journey_legs`. Saved places add area/building preferences; durable stays snapshot map shape, context, source and venue/area classification. Personal-history deletion also clears journey legs, while public map/place downloads have separate removal controls. No personal history was deleted during this work.

Timing is confirmed observed interval union, not the entire heat grid or time guessed until wall-clock now. Current-place time is the day's confirmed total for that leaf identity and can pause during uncertainty. Retained older raw fixes can be matched to **current** downloaded/saved geometry and are explicitly marked Reconstructed; durable historical snapshots win over those matches. Reconstruction is capped at the latest 50,000 retained fixes per range (30-second midnight lookback). Place lists cap at 1,000 intervals and travel lists at 200 groups; totals include the full eligible durable range.

Explicit map-area requests expose that requested area to the public provider, not the user's recorded history. No Nominatim background reverse-geocoding is used. OSM data may omit names/buildings or contain errors. These features are estimates and cannot establish rooms, millimeter accuracy, uninterrupted tracking or 100% building identity.

## Verification

Local checks:

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:compileDebugAndroidTestKotlin :app:assembleDebug :app:assembleRelease
ruby scripts/check_context_migration.rb
```

- 174 JVM tests, zero failures/errors/skips; new coverage includes nested campus transitions, noisy boundaries, mapped building/name precedence, point-only ambiguity, historical snapshot precedence, holes, continuity, travel subtraction/deduplication, report cutoffs/DST and notification wording/day boundaries.
- Debug APK and minified unsigned release build successfully. Android lint: zero errors (51 warnings, chiefly existing KTX/annotation/version-catalog advice). No release-signing credentials were supplied; this is not a signed Play release.
- 23 native instrumentation test methods compile, including an isolated v5 migration/catalog/journey persistence test and updated real-Room history UI checks. They were **not executed** this request.
- Desktop SQLite executed Room's generated v5→v6 migration in memory: original place name/time snapshots retained, new defaults valid, three context tables created. This supplements rather than replaces Android Room acceptance.
- A bounded public OSM campus-area query returned HTTP 200 / 88,747 bytes. The actual app parser accepted 838 features: 110 named, 647 buildings and 165 roads, including Obafemi Awolowo University and ETF Hall Mosque. These were public map-data diagnostics only; no fixture visits were inserted into personal history. A dense-area response hit the 10,001 sentinel and was correctly rejected instead of claiming complete coverage.

## Remaining acceptance / release gates

Phone checks remain deferred by the user; no emulator/device installation or data reset was performed. On the HONOR 200 Lite, preserve existing data and verify:

1. Light/dark full-screen layout, large text, floating controls, map gestures and collapsed/expanded bottom card.
2. Download real place geography and separate detailed street coverage. Disconnect network access and verify names/boundaries/history without network calls. A genuinely disconnected outdoor tracking walk is still required; map-only offline operation is not that proof.
3. Walk into/out of saved and unnamed mapped venues with real GPS. Check stable building labels through jitter, campus context, timer pauses under uncertainty, and no unsupported building claim from a standalone POI point.
4. Compare a timed real journey with the day's travel/place totals; inspect named-road subsets and ensure venue stays/tracking gaps are not silently counted as road time. No interpolation or sensor dead-reckoning should populate geographic history.
5. Set a report time a few minutes ahead, keep Today so far selected, and test notification tap routing/cutoff when closed and already open. Repeat with previous-day mode, denied notifications, muted channels, reboot/Doze/timezone changes and battery restrictions. Do not promise exact delivery time.
6. Verify ongoing notification's private/public text, current place/time, freshness and day rollover; permissions should not crash recording. Validate actual v5→v6 migration on retained data, and separately run the isolated native tests.
7. Provision an appropriate provider or self-hosted Overpass before scalable automatic/wider-area lookup. Public Overpass is limited to explicit bounded downloads, not an always-on production mobile backend. GPS/OSM cannot promise complete indoor/building coverage; the separately planned indoor hardware pilot remains required for room detection.

Sources: [Android foreground services](https://developer.android.com/develop/background-work/services/fgs), [inexact alarms](https://developer.android.com/develop/background-work/services/alarms), [Overpass public-instance policy](https://dev.overpass-api.de/overpass-doc/en/preface/commons.html), [real OSM geometry](https://dev.overpass-api.de/overpass-doc/en/full_data/osm_types.html), [enclosing areas](https://dev.overpass-api.de/overpass-doc/en/full_data/area.html).
