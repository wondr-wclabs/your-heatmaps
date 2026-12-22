package com.example.yourheatmaps.data

import com.example.yourheatmaps.data.db.NamedPlaceDao
import com.example.yourheatmaps.data.db.NamedPlaceEntity
import kotlin.math.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class NamedPlaceRepository(private val dao: NamedPlaceDao, private val writeMutex: Mutex = Mutex(),
  private val canWrite: () -> Boolean = { true }, private val writeGeneration: () -> Long = { 0 }) {
  fun observePlaces() = dao.observePlaces()

  suspend fun save(place: NamedPlaceEntity) {
    check(canWrite()) { "History deletion is in progress." }
    val generation = writeGeneration()
    val clean = place.copy(name = place.name.trim())
    require(clean.name.isNotEmpty() && clean.name.length <= 60) { "Use a name of 1–60 characters." }
    require(validCoordinates(clean.latitude, clean.longitude)) { "This place has no valid location." }
    require(clean.placeType in setOf("place", "area")) { "Choose a building/place or a larger area." }
    require(clean.radiusMeters.isFinite() && clean.radiusMeters in 25.0..1000.0) {
      "Choose a place radius from 25 to 1000 meters. Rooms need indoor hardware."
    }
    writeMutex.withLock {
      check(canWrite() && generation == writeGeneration()) { "History was deleted. Reopen the place editor." }
      dao.save(clean)
    }
  }

  suspend fun delete(id: Long) = writeMutex.withLock { dao.delete(id) }
  suspend fun clearAll() = writeMutex.withLock { dao.clearAll() }
}

fun validCoordinates(latitude: Double, longitude: Double): Boolean =
  latitude.isFinite() && longitude.isFinite() && latitude in -90.0..90.0 && longitude in -180.0..180.0

fun distanceMeters(latA: Double, lngA: Double, latB: Double, lngB: Double): Double {
  val dLat = Math.toRadians(latB - latA)
  val dLng = Math.toRadians(lngB - lngA)
  val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(latA)) * cos(Math.toRadians(latB)) * sin(dLng / 2).pow(2)
  return 6_371_000.0 * 2 * atan2(sqrt(a.coerceIn(0.0, 1.0)), sqrt((1 - a).coerceIn(0.0, 1.0)))
}

/** Conservative estimate, NOT certainty: require the reported accuracy circle inside one boundary.
 * If another place intersects that circle, or accuracy is unknown, don't choose a place. */
fun matchNamedPlace(location: LiveLocation?, places: List<NamedPlaceEntity>): NamedPlaceEntity? {
  if (location == null || !validCoordinates(location.latitude, location.longitude) ||
    !location.accuracyMeters.isFinite() || location.accuracyMeters < 0) return null
  val accuracy = location.accuracyMeters.toDouble()
  val candidates = places.filter {
    validCoordinates(it.latitude, it.longitude) && it.radiusMeters.isFinite() && it.radiusMeters > 0 &&
      distanceMeters(location.latitude, location.longitude, it.latitude, it.longitude) <= it.radiusMeters + accuracy
  }
  val candidate = candidates.singleOrNull() ?: return null
  return candidate.takeIf {
    distanceMeters(location.latitude, location.longitude, it.latitude, it.longitude) + accuracy <= it.radiusMeters
  }
}
