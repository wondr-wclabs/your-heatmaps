package com.example.yourheatmaps.data

import org.junit.Assert.*
import org.junit.Test

class LocationGeometryTest {
  private val fix = LiveLocation(6.500123456, 3.400987654, 5.25f, 1_700_000_000_000L)
  @Test fun accuracyDiskIsClosedAndMatchesTheReportedMeterRadius() {
    val ring = geographicAccuracyRing(fix)
    assertEquals(65, ring.size)
    assertEquals(ring.first(), ring.last())
    ring.forEach { (lng, lat) ->
      assertEquals(5.25, distanceMeters(fix.latitude, fix.longitude, lat, lng), .001)
    }
  }
  @Test fun unknownOrInvalidAccuracyDoesNotDrawAFakeCircle() {
    assertTrue(geographicAccuracyRing(fix.copy(accuracyMeters = Float.NaN)).isEmpty())
    assertTrue(geographicAccuracyRing(fix.copy(accuracyMeters = -1f)).isEmpty())
  }
  @Test fun humanReadableAccuracyDoesNotClaimMillimeterPrecision() {
    assertTrue(formatLocationAccuracy(fix).contains("estimate"))
    assertTrue(formatLocationAccuracy(fix.copy(accuracyMeters = Float.NaN)).contains("unavailable"))
  }
}
