package com.example.yourheatmaps.data

import com.example.yourheatmaps.data.db.LocationVisitDao
import com.example.yourheatmaps.data.db.LocationVisitEntity
import com.example.yourheatmaps.data.db.LocationSampleEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

interface LocationRepository {
  suspend fun recordLocation(latitude: Double, longitude: Double, timestampMs: Long,
    sessionStartedAtMs: Long? = null, accuracyMeters: Float? = null)

  suspend fun finishVisit(timestampMs: Long)

  fun observeAllVisits(): Flow<List<LocationVisitEntity>>
  fun observeRecentSamples(sinceMs: Long, limit: Int): Flow<List<LocationSampleEntity>>

  suspend fun clearHistory()
}

class DefaultLocationRepository(
  private val dao: LocationVisitDao,
  private val maxGapMs: Long = MAX_GAP_MS,
) : LocationRepository {

  private val recordMutex = Mutex()
  private var lastPrunedAt = 0L

  override suspend fun recordLocation(latitude: Double, longitude: Double, timestampMs: Long,
    sessionStartedAtMs: Long?, accuracyMeters: Float?) {
    require(validCoordinates(latitude, longitude) && timestampMs > 0) { "Invalid location measurement." }
    recordMutex.withLock {
      val cell = GridCell.from(latitude, longitude)
      val latest = dao.latestVisit()
      if (latest != null && timestampMs < latest.endedAt) return@withLock
      val measurement = LocationSampleEntity(visitId = 0, latitude = latitude, longitude = longitude,
        accuracyMeters = accuracyMeters?.takeIf { it.isFinite() && it >= 0 }, timestampMs = timestampMs,
        sessionStartedAtMs = sessionStartedAtMs)
      val visit = when {
        latest == null -> newVisit(cell, timestampMs)
        sessionStartedAtMs != null && latest.endedAt < sessionStartedAtMs -> newVisit(cell, timestampMs)
        timestampMs - latest.endedAt > maxGapMs -> newVisit(cell, timestampMs)
        latest.cellLat == cell.lat && latest.cellLng == cell.lng -> latest.copy(endedAt = timestampMs)
        else -> {
          newVisit(cell, timestampMs)
        }
      }
      dao.saveMeasurement(visit.copy(lastLatitude = latitude, lastLongitude = longitude,
        lastAccuracyMeters = measurement.accuracyMeters, lastFixAt = timestampMs), measurement,
        closeVisitId = latest?.id?.takeIf { visit.id == 0L && timestampMs - latest.endedAt <= maxGapMs &&
          (sessionStartedAtMs == null || latest.endedAt >= sessionStartedAtMs) })
      if (timestampMs - lastPrunedAt >= 86_400_000L) {
        dao.pruneSamples(timestampMs - RAW_SAMPLE_RETENTION_MS)
        lastPrunedAt = timestampMs
      }
    }
  }

  override suspend fun finishVisit(timestampMs: Long) {
    recordMutex.withLock {
      val latest = dao.latestVisit() ?: return@withLock
      // A dwell endpoint is NOT a new GPS fix. Keep the last actual measurement unchanged.
      val end = minOf(timestampMs, latest.endedAt + maxGapMs)
      if (end > latest.endedAt) dao.extend(latest.id, end)
    }
  }

  override fun observeAllVisits(): Flow<List<LocationVisitEntity>> = dao.observeAllVisits()

  override fun observeRecentSamples(sinceMs: Long, limit: Int): Flow<List<LocationSampleEntity>> =
    dao.observeRecentSamples(sinceMs, limit)

  override suspend fun clearHistory() {
    recordMutex.withLock { dao.clearAll() }
  }

  private fun newVisit(cell: GridCell, timestampMs: Long): LocationVisitEntity =
      LocationVisitEntity(
        cellLat = cell.lat,
        cellLng = cell.lng,
        startedAt = timestampMs,
        endedAt = timestampMs,
      )

  companion object {
    const val MAX_GAP_MS: Long = 5 * 60 * 1000
    const val RAW_SAMPLE_RETENTION_MS: Long = 30L * 24 * 60 * 60 * 1000
  }
}
