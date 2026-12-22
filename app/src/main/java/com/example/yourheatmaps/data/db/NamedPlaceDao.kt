package com.example.yourheatmaps.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface NamedPlaceDao {
  @Query("SELECT * FROM named_places ORDER BY name COLLATE NOCASE, id")
  fun observePlaces(): Flow<List<NamedPlaceEntity>>
  @Query("SELECT * FROM named_places ORDER BY id")
  suspend fun readPlaces(): List<NamedPlaceEntity>

  @Upsert
  suspend fun save(place: NamedPlaceEntity)

  @Query("DELETE FROM named_places WHERE id = :id")
  suspend fun delete(id: Long)

  @Query("DELETE FROM named_places")
  suspend fun clearAll()
}
