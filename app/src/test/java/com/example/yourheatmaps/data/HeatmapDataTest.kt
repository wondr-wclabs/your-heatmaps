package com.example.yourheatmaps.data

import com.example.yourheatmaps.data.db.LocationVisitEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.TimeZone

class HeatmapDataTest {
  private val now = 1_728_043_200_000L
  private val utc = TimeZone.getTimeZone("UTC")
  private fun visit(a: Long, b: Long, lat: Double = 6.5) =
    LocationVisitEntity(cellLat = lat, cellLng = 3.4, startedAt = a, endedAt = b)

  @Test fun overlappingIntervalsDoNotDoubleCount() {
    val cells = aggregateHeatCells(listOf(visit(now - 120_000, now - 30_000),
      visit(now - 60_000, now)), null, false, now, HeatRange.ALL, utc)
    assertEquals(120_000L, cells.single().durationMs)
  }
  @Test fun staleGpsDoesNotAccumulateIndefinitely() {
    val location = LiveLocation(6.5, 3.4, 5f, now - 600_000)
    val cells = aggregateHeatCells(emptyList(), location, true, now, HeatRange.ALL, utc)
    assertEquals(300_000L, cells.single().durationMs)
  }
  @Test fun pausedHistoryRemainsVisible() {
    val cells = aggregateHeatCells(listOf(visit(now - 60_000, now)), null, false, now,
      HeatRange.ALL, utc)
    assertEquals(60_000L, cells.single().durationMs)
  }
  @Test fun todayExcludesEarlierVisits() {
    val midnight = localDayBounds(now, utc).first
    val cells = aggregateHeatCells(listOf(visit(midnight - 60_000, midnight + 60_000),
      visit(midnight - 120_000, midnight - 60_000, 7.0)), null, false,
      midnight + 120_000, HeatRange.TODAY, utc)
    assertEquals(1, cells.size)
    assertEquals(60_000L, cells.single().durationMs)
  }

  @Test fun legacyHistoryDoesNotInventPreciseMeasurements() {
    val cell = aggregateHeatCells(listOf(visit(now - 60_000, now)), null, false, now,
      HeatRange.ALL, utc).single()
    assertNull(cell.lastLocation)
  }

  @Test fun latestRealMeasurementKeepsFullCoordinatesAndAccuracy() {
    val older = visit(now - 120_000, now - 60_000).copy(lastLatitude = 6.500111111,
      lastLongitude = 3.400111111, lastAccuracyMeters = 12f, lastFixAt = now - 60_000)
    val newer = visit(now - 60_000, now).copy(lastLatitude = 6.500222222,
      lastLongitude = 3.400222222, lastAccuracyMeters = 5.25f, lastFixAt = now)
    val cell = aggregateHeatCells(listOf(newer, older), null, false, now,
      HeatRange.ALL, utc).single()
    val measurement = requireNotNull(cell.lastLocation)
    assertEquals(6.500222222, measurement.latitude, 0.0)
    assertEquals(5.25f, measurement.accuracyMeters, 0f)
    assertEquals(now, measurement.timestampMs)
  }
}
