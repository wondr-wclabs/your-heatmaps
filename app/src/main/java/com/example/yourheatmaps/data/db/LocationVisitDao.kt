package com.example.yourheatmaps.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface LocationVisitDao {

  @Insert
  suspend fun insert(visit: LocationVisitEntity): Long

  @Update
  suspend fun update(visit: LocationVisitEntity)

  @Insert
  suspend fun insertSample(sample: LocationSampleEntity)

  @Query("DELETE FROM location_samples WHERE timestampMs < :beforeMs")
  suspend fun pruneSamples(beforeMs: Long)

  /** Visit update and its raw fix commit together; no half-recorded measurements. */
  @Transaction
  suspend fun saveMeasurement(visit: LocationVisitEntity, sample: LocationSampleEntity, closeVisitId: Long? = null) {
    if (closeVisitId != null) extend(closeVisitId, sample.timestampMs)
    val id = if (visit.id == 0L) insert(visit) else {
      update(visit)
      visit.id
    }
    insertSample(sample.copy(visitId = id))
  }

  @Query("UPDATE location_visits SET endedAt = :timestampMs WHERE id = :id")
  suspend fun extend(id: Long, timestampMs: Long)

  @Query("SELECT * FROM location_visits ORDER BY endedAt DESC, id DESC LIMIT 1")
  suspend fun latestVisit(): LocationVisitEntity?

  @Query("SELECT * FROM location_visits ORDER BY endedAt DESC")
  fun observeAllVisits(): Flow<List<LocationVisitEntity>>

  @Query("SELECT * FROM location_samples WHERE timestampMs >= :sinceMs ORDER BY timestampMs DESC, id DESC LIMIT :limit")
  fun observeRecentSamples(sinceMs: Long, limit: Int): Flow<List<LocationSampleEntity>>

  @Query("SELECT * FROM location_samples WHERE timestampMs >= :start AND timestampMs < :end ORDER BY timestampMs DESC, id DESC LIMIT :limit")
  fun observeHistorySamples(start: Long, end: Long, limit: Int): Flow<List<LocationSampleEntity>>
  @Query("SELECT * FROM location_samples WHERE timestampMs >= :start AND timestampMs < :end ORDER BY timestampMs DESC, id DESC LIMIT :limit")
  suspend fun historySamples(start: Long, end: Long, limit: Int): List<LocationSampleEntity>
  @Query("SELECT * FROM location_visits WHERE endedAt >= :start AND startedAt < :end")
  suspend fun historyVisits(start: Long, end: Long): List<LocationVisitEntity>

  @Query("DELETE FROM location_visits")
  suspend fun clearAll()
}
