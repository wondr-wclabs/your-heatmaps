package com.example.yourheatmaps.maps

import kotlin.math.cos

const val ONLINE_ATLAS_STYLE = "asset://heatmark/atlas.json"
const val OFFLINE_OVERVIEW_STYLE = "asset://heatmark/overview.json"
const val MAX_PACK_BYTES = 250L * 1024 * 1024
const val MAX_TOTAL_MAP_BYTES = 1024L * 1024 * 1024
const val MAX_MAP_PACKS = 10

fun offlineResourcesComplete(completed: Long, required: Long, precise: Boolean) =
  precise && required > 0 && completed >= required

data class OfflineBounds(val south: Double, val west: Double, val north: Double, val east: Double) {
  fun contains(latitude: Double, longitude: Double) = latitude.isFinite() && longitude.isFinite() &&
    latitude in south..north && longitude in west..east
}

/** Bounded local downloads, never silently truncate a requested area at the date line/poles. */
fun offlineBounds(latitude: Double, longitude: Double, radiusKm: Int): OfflineBounds {
  require(latitude.isFinite() && longitude.isFinite() && latitude in -85.0..85.0 && longitude in -180.0..180.0) {
    "Street-map downloads support locations between 85° south and north."
  }
  require(radiusKm in 1..10) { "Choose a radius between 1 and 10 km." }
  val latOffset = radiusKm * 1000 / 111_195.0
  val lngOffset = latOffset / cos(Math.toRadians(latitude))
  require(latitude - latOffset >= -85.05112878 && latitude + latOffset <= 85.05112878 &&
    longitude - lngOffset >= -180 && longitude + lngOffset <= 180) {
    "This area crosses the date line or map limit. Move the map center inward or choose a smaller radius."
  }
  return OfflineBounds(latitude - latOffset, longitude - lngOffset, latitude + latOffset, longitude + lngOffset)
}

data class OfflineMapPack(
  val id: Long, val name: String, val bounds: OfflineBounds, val styleUri: String,
  val maxZoom: Double = 16.0, val complete: Boolean = false, val downloading: Boolean = false,
  val bytes: Long = 0, val completedResources: Long = 0, val requiredResources: Long = 0,
  val preciseCount: Boolean = false, val problem: String? = null,
) {
  val progress: Double? get() = if (preciseCount && requiredResources > 0)
    (completedResources.toDouble() / requiredResources).coerceIn(0.0, 1.0) else null
  fun covers(latitude: Double, longitude: Double, zoom: Double) = complete &&
    // Pack styles cap their vector source at the downloaded level; higher
    // camera zoom magnifies those same cached parent tiles, not new detail.
    zoom.isFinite() && zoom in 0.0..25.0 && bounds.contains(latitude, longitude)
}

data class OfflineMapsState(
  val packs: List<OfflineMapPack> = emptyList(), val loading: Boolean = true,
  val creating: Boolean = false, val networkAvailable: Boolean = false,
  val offlineOnly: Boolean = false, val error: String? = null,
) {
  val mapIsOffline get() = offlineOnly || !networkAvailable
  fun covering(latitude: Double, longitude: Double, zoom: Double) =
    packs.firstOrNull { it.covers(latitude, longitude, zoom) }
  fun styleFor(latitude: Double, longitude: Double, zoom: Double) = if (!mapIsOffline)
    ONLINE_ATLAS_STYLE else covering(latitude, longitude, zoom)?.styleUri ?: OFFLINE_OVERVIEW_STYLE
}
