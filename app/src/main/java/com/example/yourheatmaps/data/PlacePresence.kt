package com.example.yourheatmaps.data

import com.example.yourheatmaps.data.db.NamedPlaceEntity

const val PLACE_CONFIRM_MS = 10_000L
const val PLACE_FIX_GAP_MS = 30_000L

data class PlacePresence(val place: NamedPlaceEntity? = null, val sinceMs: Long = 0,
  val newlyConfirmed: Boolean = false, val confirmedExit: Boolean = false, val ignored: Boolean = false)

/** Three distinct fixes over >=10 seconds; unknown/overlapping accuracy never establishes entry/exit. */
class PlacePresenceTracker {
  private var lastAt = 0L
  private var session: Long? = null
  private var candidate: NamedPlaceEntity? = null
  private var candidateAt = 0L
  private var count = 0
  private var confirmed = false
  private var outsideAt = 0L
  private var outsideCount = 0

  fun reset() { lastAt = 0; session = null; resetCandidate(); outsideAt = 0; outsideCount = 0 }
  private fun resetCandidate() { candidate = null; count = 0; confirmed = false; candidateAt = 0 }

  fun accept(fix: LiveLocation, sessionStartedAtMs: Long?, places: List<NamedPlaceEntity>): PlacePresence {
    if (fix.timestampMs <= 0 || fix.timestampMs <= lastAt || !validCoordinates(fix.latitude, fix.longitude))
      return PlacePresence(ignored = true)
    if (session != sessionStartedAtMs || fix.timestampMs - lastAt > PLACE_FIX_GAP_MS) {
      resetCandidate(); outsideAt = 0; outsideCount = 0
    }
    session = sessionStartedAtMs
    lastAt = fix.timestampMs
    // Older raw samples have no session evidence; never fabricate continuity through a pause.
    if (sessionStartedAtMs == null || sessionStartedAtMs > fix.timestampMs) {
      resetCandidate(); return PlacePresence()
    }
    val match = matchNamedPlace(fix, places)
    if (match != null) {
      outsideAt = 0; outsideCount = 0
      if (candidate != match) { resetCandidate(); candidate = match; candidateAt = fix.timestampMs }
      count++
      val wasConfirmed = confirmed
      confirmed = confirmed || (count >= 3 && fix.timestampMs - candidateAt >= PLACE_CONFIRM_MS)
      return if (confirmed) PlacePresence(match, candidateAt, !wasConfirmed) else PlacePresence()
    }
    resetCandidate()
    val clearlyOutside = fix.accuracyMeters.isFinite() && fix.accuracyMeters in 0f..50f && places.none {
      distanceMeters(fix.latitude, fix.longitude, it.latitude, it.longitude) <= it.radiusMeters + fix.accuracyMeters
    }
    if (!clearlyOutside) { outsideAt = 0; outsideCount = 0; return PlacePresence() }
    if (outsideCount == 0) outsideAt = fix.timestampMs
    outsideCount++
    return PlacePresence(confirmedExit = outsideCount >= 3 && fix.timestampMs - outsideAt >= PLACE_CONFIRM_MS)
  }
}
