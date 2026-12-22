package com.example.yourheatmaps.positioning

import kotlinx.coroutines.flow.Flow

/** A real vendor adapter must provide surveyed local coordinates, not RSSI-to-distance guesses. */
interface IndoorPositionProvider {
  val configured: Boolean
  fun positions(): Flow<IndoorFix>
  suspend fun stop()
}
data class IndoorFix(val buildingId: String, val floorId: String, val calibrationId: String,
  val eastMeters: Double, val northMeters: Double, val uncertaintyMeters: Double, val elapsedNs: Long)
data class LocalPoint(val east: Double, val north: Double)
data class RoomBoundary(val name: String, val buildingId: String, val floorId: String,
  val calibrationId: String, val polygon: List<LocalPoint>)

/** The complete uncertainty circle must be in one surveyed polygon; ambiguity is always unknown. */
class RoomClassifier(private val rooms: List<RoomBoundary>) {
  private var candidate: String? = null
  private var sinceNs = 0L
  private var lastFixNs = Long.MIN_VALUE
  fun classify(fix: IndoorFix?, nowNs: Long): String? {
    if (fix == null || nowNs - fix.elapsedNs !in 0..2_000_000_000L ||
      !fix.eastMeters.isFinite() || !fix.northMeters.isFinite() ||
      !fix.uncertaintyMeters.isFinite() || fix.uncertaintyMeters <= 0) { candidate = null; lastFixNs = Long.MIN_VALUE; return null }
    if (fix.elapsedNs <= lastFixNs) return null // repeating one fix cannot manufacture sustained evidence
    if (lastFixNs != Long.MIN_VALUE && fix.elapsedNs-lastFixNs > 2_000_000_000L) candidate = null
    lastFixNs = fix.elapsedNs
    val match = rooms.filter { it.buildingId == fix.buildingId && it.floorId == fix.floorId &&
      it.calibrationId == fix.calibrationId && containsCircle(it.polygon, fix) }.singleOrNull()?.name
    if (match == null) { candidate = null; return null }
    if (candidate != match) { candidate = match; sinceNs = fix.elapsedNs; return null }
    return match.takeIf { fix.elapsedNs - sinceNs >= 2_000_000_000L }
  }
  private fun containsCircle(points: List<LocalPoint>, fix: IndoorFix): Boolean {
    if (points.size < 3 || points.any { !it.east.isFinite() || !it.north.isFinite() }) return false
    val x = fix.eastMeters; val y = fix.northMeters
    var inside = false
    points.indices.forEach { i ->
      val a = points[i]; val b = points[(i + 1) % points.size]
      if ((a.north > y) != (b.north > y) && x < (b.east-a.east)*(y-a.north)/(b.north-a.north)+a.east) inside = !inside
      val dx = b.east-a.east; val dy = b.north-a.north; val length = dx*dx+dy*dy
      if (length == 0.0) return false
      val t = (((x-a.east)*dx+(y-a.north)*dy)/length).coerceIn(0.0,1.0)
      if (kotlin.math.hypot(x-a.east-t*dx,y-a.north-t*dy) <= fix.uncertaintyMeters) return false
    }
    return inside
  }
}
