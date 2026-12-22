package com.example.yourheatmaps.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.AutoMigration
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [LocationVisitEntity::class, NamedPlaceEntity::class, LocationSampleEntity::class,
  SensorSessionEntity::class, MotionSummaryEntity::class, PositionEstimateEntity::class, SensorCalibrationEntity::class,
  RadioFingerprintEntity::class, PlaceStayEntity::class, MapPlaceEntity::class, PlaceCoverageEntity::class, JourneyLegEntity::class],
  version = 6, exportSchema = true,
  autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4), AutoMigration(from = 4, to = 5), AutoMigration(from = 5, to = 6)])
abstract class HeatmapDatabase : RoomDatabase() {

  abstract fun locationVisitDao(): LocationVisitDao
  abstract fun namedPlaceDao(): NamedPlaceDao
  abstract fun sensorDao(): SensorDao
  abstract fun radioDao(): RadioDao
  abstract fun placeStayDao(): PlaceStayDao
  abstract fun contextDao(): ContextDao

  companion object {
    fun build(context: Context): HeatmapDatabase =
      Room.databaseBuilder(context.applicationContext, HeatmapDatabase::class.java, "heatmap.db")
        .build()
  }
}
