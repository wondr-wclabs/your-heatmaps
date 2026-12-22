package com.example.yourheatmaps.data

import com.example.yourheatmaps.data.db.LocationSampleEntity

enum class GpsMovement { UNKNOWN, NO_CLEAR_DISPLACEMENT, MOVING }

data class MovementTrail(
  // Dots are actual measurements, never interpolated routes or sensor dead reckoning.
  val dots: List<LocationSampleEntity> = emptyList(),
  val latestMovement: GpsMovement = GpsMovement.UNKNOWN,
  val latestFixAtMs: Long? = null,
  val reachedDisplayLimit: Boolean = false,
  val movingPairs: List<Pair<LocationSampleEntity,LocationSampleEntity>> = emptyList(),
)

const val TRAIL_SAMPLE_LIMIT = 50_000
private const val MAX_FIX_GAP_MS = 30_000L
private const val MOTION_WINDOW_MS = 20_000L
private const val MAX_ACCURACY_METERS = 50f

/** Conservative displacement evidence, with pause/session/gap/quality barriers.
 * The footprint of a stay and the dots of a journey are different domains.
 * A stationary GPS cloud must not turn into a fictional journey. */
fun buildMovementTrail(samples: List<LocationSampleEntity>, nowMs: Long): MovementTrail {
  val ordered = samples.sortedWith(compareBy<LocationSampleEntity> { it.timestampMs }.thenBy { it.id })
  val dots = linkedMapOf<Long, LocationSampleEntity>()
  val movingPairs = linkedMapOf<String,Pair<LocationSampleEntity,LocationSampleEntity>>()
  val window = ArrayDeque<LocationSampleEntity>()
  var previous: LocationSampleEntity? = null
  var latestState = GpsMovement.UNKNOWN
  var latestTime: Long? = null
  for (sample in ordered) {
    if (sample.timestampMs > nowMs) continue
    val accuracy = sample.accuracyMeters
    val valid = validCoordinates(sample.latitude, sample.longitude) && sample.timestampMs > 0 &&
      accuracy != null && accuracy.isFinite() && accuracy in 0f..MAX_ACCURACY_METERS &&
      sample.sessionStartedAtMs != null && sample.sessionStartedAtMs > 0 &&
      sample.timestampMs >= sample.sessionStartedAtMs
    latestTime = sample.timestampMs
    latestState = GpsMovement.UNKNOWN
    if (!valid) { window.clear(); previous = null; continue }
    val prior = previous
    val dt = prior?.let { sample.timestampMs - it.timestampMs } ?: 0L
    val broken = prior == null || prior.sessionStartedAtMs != sample.sessionStartedAtMs ||
      dt !in 1..MAX_FIX_GAP_MS ||
      // Implausible jumps break the trail; do not bridge them on the next observation either.
      distanceMeters(prior.latitude, prior.longitude, sample.latitude, sample.longitude) / (dt / 1000.0) > 80.0
    if (broken) window.clear()
    window.addLast(sample)
    while (sample.timestampMs - window.first().timestampMs > MOTION_WINDOW_MS) window.removeFirst()
    if (!broken) {
      latestState = GpsMovement.NO_CLEAR_DISPLACEMENT
      val anchor = window.firstOrNull { candidate ->
        candidate.timestampMs < sample.timestampMs &&
          distanceMeters(candidate.latitude, candidate.longitude, sample.latitude, sample.longitude) >
            maxOf(8.0, candidate.accuracyMeters!!.toDouble() + accuracy.toDouble() + 3.0)
      }
      if (anchor != null) {
        latestState = GpsMovement.MOVING
        window.filter { it.timestampMs >= anchor.timestampMs }.forEach { dots[it.id] = it }
        window.filter { it.timestampMs >= anchor.timestampMs }.zipWithNext().forEach { (a,b) ->
          movingPairs["${a.sessionStartedAtMs}:${a.timestampMs}:${b.timestampMs}"] = a to b
        }
      }
    }
    previous = sample
  }
  return MovementTrail(dots.values.toList(), latestState, latestTime, samples.size >= TRAIL_SAMPLE_LIMIT,movingPairs.values.toList())
}
