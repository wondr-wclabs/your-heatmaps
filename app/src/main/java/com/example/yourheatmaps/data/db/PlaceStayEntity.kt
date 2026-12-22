package com.example.yourheatmaps.data.db

import androidx.room.*
import kotlinx.coroutines.flow.Flow

/** A GPS-supported interval, not a grid-center guess. Snapshots survive renaming/removal. */
@Entity(tableName = "place_stays", indices = [Index("endedAt"), Index("placeId")])
data class PlaceStayEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val placeId: Long,
  val placeName: String,
  val latitude: Double,
  val longitude: Double,
  val radiusMeters: Double,
  val startedAt: Long,
  val endedAt: Long,
  val sessionStartedAtMs: Long,
  val isOpen: Boolean,
  @ColumnInfo(defaultValue = "''") val contextPath: String = "",
  @ColumnInfo(defaultValue = "'saved'") val source: String = "saved",
  @ColumnInfo(defaultValue = "1") val isVenue: Boolean = true,
  val boundaryJson: String? = null,
)

@Dao
interface PlaceStayDao {
  @Insert suspend fun insert(stay: PlaceStayEntity): Long
  @Update suspend fun update(stay: PlaceStayEntity)
  @Query("SELECT * FROM place_stays WHERE isOpen = 1 ORDER BY endedAt DESC, id DESC LIMIT 1")
  suspend fun openStay(): PlaceStayEntity?
  @Query("UPDATE place_stays SET isOpen = 0 WHERE isOpen = 1") suspend fun closeOpen()
  @Query("SELECT * FROM place_stays WHERE endedAt >= :start AND startedAt < :end ORDER BY startedAt DESC, id DESC")
  fun observe(start: Long, end: Long): Flow<List<PlaceStayEntity>>
  @Query("SELECT * FROM place_stays WHERE endedAt >= :start AND startedAt < :end ORDER BY startedAt DESC, id DESC")
  suspend fun read(start: Long, end: Long): List<PlaceStayEntity>
  @Query("SELECT startedAt, endedAt FROM place_stays WHERE placeId = :placeId AND endedAt > :start AND startedAt < :end")
  suspend fun readTimeIntervals(placeId: Long, start: Long, end: Long): List<PlaceTimeInterval>
  @Query("DELETE FROM place_stays") suspend fun clearAll()
}

data class PlaceTimeInterval(val startedAt: Long,val endedAt: Long)
