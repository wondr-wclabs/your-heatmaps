package com.example.yourheatmaps.ui

import com.example.yourheatmaps.data.HeatCell
import com.example.yourheatmaps.data.validCoordinates
import kotlin.math.*

const val DWELL_AREA_RADIUS_METERS = 55.6
data class FootprintDot(val latitude: Double, val longitude: Double, val radialFraction: Double)

/** Halftone glyph clipped to an approximate 110m aggregation area.
 * Decorative samples of ONE cell's symbol, not observations at these coordinates.
 * No extra dwell time or cells are created; dot gradient is a visual falloff only. */
fun dwellFootprint(cell: HeatCell): List<FootprintDot> {
  if (!validCoordinates(cell.cell.lat, cell.cell.lng)) return emptyList()
  return buildList {
    for (row in -4..4) for (column in -4..4) {
      val radial = hypot(row.toDouble(), column.toDouble()) / 4.0
      if (radial <= 1.0) {
        val (longitude, latitude) = geographicOffset(cell.cell.lat, cell.cell.lng,
          column * DWELL_AREA_RADIUS_METERS / 4, row * DWELL_AREA_RADIUS_METERS / 4)
        add(FootprintDot(latitude, longitude, radial))
      }
    }
  }
}

fun geographicOffset(latitude: Double, longitude: Double, east: Double, north: Double): Pair<Double, Double> {
  val lat = Math.toRadians(latitude)
  val lng = Math.toRadians(longitude)
  val distance = hypot(east, north) / 6_371_000.0
  val bearing = atan2(east, north)
  val nextLat = asin((sin(lat) * cos(distance) + cos(lat) * sin(distance) * cos(bearing)).coerceIn(-1.0, 1.0))
  val nextLng = lng + atan2(sin(bearing) * sin(distance) * cos(lat), cos(distance) - sin(lat) * sin(nextLat))
  return ((Math.toDegrees(nextLng) + 540.0) % 360.0 - 180.0) to Math.toDegrees(nextLat)
}
