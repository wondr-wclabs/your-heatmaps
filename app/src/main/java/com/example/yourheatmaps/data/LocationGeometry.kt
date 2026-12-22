package com.example.yourheatmaps.data

import kotlin.math.*

/** A geographic accuracy disk; the map renderer projects it when bearing/tilt/zoom changes. */
fun geographicAccuracyRing(location: LiveLocation, segments: Int = 64): List<Pair<Double, Double>> {
  if (!validCoordinates(location.latitude, location.longitude) || !location.accuracyMeters.isFinite() ||
    location.accuracyMeters <= 0 || segments < 8) return emptyList()
  val latitude = Math.toRadians(location.latitude)
  val longitude = Math.toRadians(location.longitude)
  val angularRadius = location.accuracyMeters.toDouble() / 6_371_000.0
  val ring = (0 until segments).map { index ->
    val bearing = 2 * PI * index / segments
    val lat = asin((sin(latitude) * cos(angularRadius) +
      cos(latitude) * sin(angularRadius) * cos(bearing)).coerceIn(-1.0, 1.0))
    val lng = longitude + atan2(sin(bearing) * sin(angularRadius) * cos(latitude),
      cos(angularRadius) - sin(latitude) * sin(lat))
    Math.toDegrees(lng) to Math.toDegrees(lat)
  }
  return ring + ring.first()
}
