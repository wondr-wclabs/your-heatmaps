package com.example.yourheatmaps.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.ColumnInfo

/** A user-defined outdoor/place-scale boundary, never an inferred room. */
@Entity(tableName = "named_places")
data class NamedPlaceEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val name: String,
  val latitude: Double,
  val longitude: Double,
  val radiusMeters: Double,
  @ColumnInfo(defaultValue = "'place'") val placeType: String = "place",
  @ColumnInfo(defaultValue = "1") val useMappedBuilding: Boolean = true,
)
