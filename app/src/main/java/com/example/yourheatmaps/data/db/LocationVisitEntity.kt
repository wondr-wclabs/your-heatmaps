package com.example.yourheatmaps.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** One continuous stay of the user inside a single grid cell. */
@Entity(
  tableName = "location_visits",
  indices = [Index(value = ["cellLat", "cellLng", "endedAt"])],
)
data class LocationVisitEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val cellLat: Double,
  val cellLng: Double,
  val startedAt: Long,
  val endedAt: Long,
  // Nullable for v1 history: its original unrounded measurements cannot be reconstructed.
  val lastLatitude: Double? = null,
  val lastLongitude: Double? = null,
  val lastAccuracyMeters: Float? = null,
  val lastFixAt: Long? = null,
)
