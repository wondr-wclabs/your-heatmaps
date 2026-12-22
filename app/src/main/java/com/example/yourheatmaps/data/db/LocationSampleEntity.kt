package com.example.yourheatmaps.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** An actual provider measurement. Coordinate precision is not measurement accuracy. */
@Entity(tableName = "location_samples", indices = [Index("visitId"), Index("timestampMs")],
  foreignKeys = [ForeignKey(entity = LocationVisitEntity::class,
    parentColumns = ["id"], childColumns = ["visitId"], onDelete = ForeignKey.CASCADE)])
data class LocationSampleEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val visitId: Long,
  val latitude: Double,
  val longitude: Double,
  val accuracyMeters: Float?,
  val timestampMs: Long,
  // Nullable for legacy measurements: never guess continuity across historical pauses.
  val sessionStartedAtMs: Long? = null,
)
