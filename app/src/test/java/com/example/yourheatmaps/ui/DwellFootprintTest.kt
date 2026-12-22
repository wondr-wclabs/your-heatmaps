package com.example.yourheatmaps.ui

import com.example.yourheatmaps.data.*
import org.junit.Assert.*
import org.junit.Test

class DwellFootprintTest {
  @Test fun oneVisitGetsManyDotsInsideItsCircumference() {
    val cell = HeatCell(GridCell(6.5, 3.4), 60_000)
    val dots = dwellFootprint(cell)
    assertEquals(49, dots.size)
    dots.forEach {
      assertTrue(distanceMeters(6.5, 3.4, it.latitude, it.longitude) <= DWELL_AREA_RADIUS_METERS + .001)
      assertTrue(it.radialFraction in 0.0..1.0)
    }
    assertEquals(60_000L, cell.durationMs) // render glyph cannot inflate history
  }
  @Test fun noVisitMeansNoSyntheticCluster() {
    assertTrue(dwellFootprint(HeatCell(GridCell(Double.NaN, 0.0), 60_000)).isEmpty())
  }
  @Test fun offsetsRemainValidAtDatelineAndHighLatitudes() {
    for (lat in listOf(0.0, 80.0, -80.0, 90.0)) {
      dwellFootprint(HeatCell(GridCell(lat, 180.0), 0)).forEach {
        assertTrue(validCoordinates(it.latitude, it.longitude))
      }
    }
  }
}
