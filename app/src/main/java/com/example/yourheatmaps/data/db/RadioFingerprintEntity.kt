package com.example.yourheatmaps.data.db

import androidx.room.*

@Entity(tableName = "radio_fingerprints", primaryKeys = ["contextName", "identifierHash"])
data class RadioFingerprintEntity(val contextName: String, val identifierHash: String,
  val rssi: Int, val surveyedAtMs: Long)

@Dao
interface RadioDao {
  @Query("SELECT * FROM radio_fingerprints") suspend fun fingerprints(): List<RadioFingerprintEntity>
  @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun save(rows: List<RadioFingerprintEntity>)
  @Query("DELETE FROM radio_fingerprints WHERE contextName = :name") suspend fun remove(name: String)
  @Query("DELETE FROM radio_fingerprints") suspend fun clear()
  @Transaction suspend fun replace(name: String, rows: List<RadioFingerprintEntity>) { remove(name); save(rows) }
}
