package com.example.yourheatmaps.data.db

import androidx.room.*
import kotlinx.coroutines.flow.Flow

/** Public OSM geography, downloaded explicitly; never a fabricated user visit. */
@Entity(tableName = "map_places")
data class MapPlaceEntity(@PrimaryKey val id: Long, val name: String, val kind: String,
  val geometryJson: String, val downloadedAt: Long)

@Entity(tableName = "place_coverage")
data class PlaceCoverageEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0,
  val name: String, val south: Double, val west: Double, val north: Double, val east: Double,
  val downloadedAt: Long)

/** Each observed moving pair is unique; retroactive motion-window evidence cannot double count it. */
@Entity(tableName = "journey_legs", indices = [Index("endedAt")])
data class JourneyLegEntity(@PrimaryKey val key: String, val startedAt: Long, val endedAt: Long,
  val sessionStartedAtMs: Long, val roadName: String? = null)

@Dao interface ContextDao {
  @Transaction suspend fun installPlaces(places: List<MapPlaceEntity>, coverage: PlaceCoverageEntity) {
    savePlaces(places); addCoverage(coverage)
  }
  @Transaction suspend fun removeCatalog() { clearPlaces(); clearCoverage() }
  @Upsert suspend fun savePlaces(places: List<MapPlaceEntity>)
  @Insert suspend fun addCoverage(coverage: PlaceCoverageEntity)
  @Query("SELECT * FROM map_places") suspend fun readPlaces(): List<MapPlaceEntity>
  @Query("SELECT * FROM map_places") fun observePlaces(): Flow<List<MapPlaceEntity>>
  @Query("SELECT * FROM place_coverage ORDER BY downloadedAt DESC") fun observeCoverage(): Flow<List<PlaceCoverageEntity>>
  @Query("SELECT COUNT(*) FROM place_coverage") suspend fun coverageCount(): Int
  @Query("DELETE FROM map_places") suspend fun clearPlaces()
  @Query("DELETE FROM place_coverage") suspend fun clearCoverage()
  @Upsert suspend fun saveLegs(legs: List<JourneyLegEntity>)
  @Query("SELECT * FROM journey_legs WHERE endedAt > :start AND startedAt < :end ORDER BY startedAt")
  suspend fun readLegs(start: Long, end: Long): List<JourneyLegEntity>
  @Query("SELECT * FROM journey_legs WHERE endedAt > :start AND startedAt < :end ORDER BY startedAt")
  fun observeLegs(start: Long, end: Long): Flow<List<JourneyLegEntity>>
  @Query("DELETE FROM journey_legs") suspend fun clearLegs()
}
