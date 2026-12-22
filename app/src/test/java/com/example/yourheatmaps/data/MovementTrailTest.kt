package com.example.yourheatmaps.data

import com.example.yourheatmaps.data.db.LocationSampleEntity
import org.junit.Assert.*
import org.junit.Test

class MovementTrailTest {
  private val start = 1_700_000_000_000L
  private fun fix(index: Int, east: Double, accuracy: Float? = 2f, session: Long? = start,
    time: Long = start + index * 5_000L): LocationSampleEntity =
    LocationSampleEntity(id = index.toLong() + 1, visitId = 1, latitude = 0.0,
      longitude = east / 111_194.9266, accuracyMeters = accuracy, timestampMs = time,
      sessionStartedAtMs = session)
  @Test fun realWalkingDotsIncludeOnlyActualMeasurements() {
    val fixes = (0..6).map { fix(it, it * 5.0) }
    val result = buildMovementTrail(fixes, start + 30_000)
    assertEquals(GpsMovement.MOVING, result.latestMovement)
    assertEquals(fixes, result.dots)
  }
  @Test fun stationaryJitterDoesNotCreateAPath() {
    val result = buildMovementTrail((0..10).map { fix(it, (it % 3) * 1.5) }, start + 50_000)
    assertTrue(result.dots.isEmpty())
    assertEquals(GpsMovement.NO_CLEAR_DISPLACEMENT, result.latestMovement)
  }
  @Test fun poorAndMissingAccuracyCannotAssertMovement() {
    for (accuracy in listOf(null, Float.NaN, -1f, 51f)) {
      val result = buildMovementTrail(listOf(fix(0, 0.0), fix(1, 40.0, accuracy)), start + 5_000)
      assertTrue(result.dots.isEmpty()); assertEquals(GpsMovement.UNKNOWN, result.latestMovement)
    }
  }
  @Test fun accuracyUncertaintySuppressesSmallDisplacements() {
    assertTrue(buildMovementTrail(listOf(fix(0, 0.0, 20f), fix(1, 30.0, 20f)), start + 5_000).dots.isEmpty())
  }
  @Test fun pausedOrRebootedSessionCannotConnect() {
    val result = buildMovementTrail(listOf(fix(0, 0.0), fix(1, 100.0, session = start + 1_000)), start + 5_000)
    assertTrue(result.dots.isEmpty()); assertEquals(GpsMovement.UNKNOWN, result.latestMovement)
  }
  @Test fun longGapBreaksMovementEvidence() {
    val result = buildMovementTrail(listOf(fix(0, 0.0), fix(1, 100.0, time = start + 31_000)), start + 31_000)
    assertTrue(result.dots.isEmpty())
  }
  @Test fun legacySamplesNeverInventSessionContinuity() {
    assertTrue(buildMovementTrail(listOf(fix(0, 0.0, session = null), fix(1, 100.0, session = null)), start + 5_000).dots.isEmpty())
  }
  @Test fun futureInvalidAndDuplicateTimesCannotAssertMovement() {
    val fixes = listOf(fix(0, 0.0), fix(1, 100.0, time = start),
      fix(2, 200.0).copy(latitude = Double.NaN), fix(3, 300.0, time = start + 100_000))
    assertTrue(buildMovementTrail(fixes, start + 20_000).dots.isEmpty())
  }
  @Test fun teleportIsNotAJourney() {
    assertTrue(buildMovementTrail(listOf(fix(0, 0.0), fix(1, 2000.0)), start + 5_000).dots.isEmpty())
  }
  @Test fun vehicleTravelRemainsRealGpsDots() {
    val fixes = (0..6).map { fix(it, it * 70.0) }
    assertEquals(fixes, buildMovementTrail(fixes, start + 30_000).dots)
  }
  @Test fun invalidFixSeparatesOtherwisePlausibleEndpoints() {
    assertTrue(buildMovementTrail(listOf(fix(0, 0.0), fix(1, 10.0, null), fix(2, 25.0)), start + 10_000).dots.isEmpty())
  }
}
